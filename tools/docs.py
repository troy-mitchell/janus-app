#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: tools/docs.py    checks the documents of this repository
#
# - Every module, and every directory in RULES, has an AGENTS.md.
# - Every relative link and picture in a Markdown file leads to a file, a directory or a heading.
# - Every file in docs/ can be reached from docs/README.md.
#
# It needs no git, so that it also works on a copy of the tree. tools/docs_test.py sees it fail.

import collections
import os
import pathlib
import re
import sys
import urllib.parse

ROOT = pathlib.Path(__file__).resolve().parent.parent
GLASS = 'ui/glass/src/main/kotlin/io/github/troymitchell/janus/glass'
# Directories with rules of their own that are not modules. The modules are in settings.gradle.kts
RULES = [
    '.github',
    'spec',
    'tools',
    'tools/e2e',
    f'{GLASS}/control',
    f'{GLASS}/figure',
    f'{GLASS}/material',
    f'{GLASS}/theme',
]
INDEX = 'docs/README.md'
# A reader of docs/ finds what these lead to. What only an AGENTS.md leads to is not found
READ = re.compile(r'docs/.*\.md|README\.md')

CODE = re.compile(r'(`+)(?!`).+?(?<!`)\1(?!`)', re.DOTALL)
TARGET = r'(?:<([^<>\n]*)>|([^\s<>()]*(?:\([^\s()]*\)[^\s<>()]*)*))'
INLINE = re.compile(r'\]\(\s*' + TARGET + r'''(?:\s+(?:"[^"]*"|'[^']*'))?\s*\)''')
DEFINED = re.compile(r'^ {0,3}\[[^\]\n]+\]:\s*' + TARGET, re.MULTILINE)
TAG = re.compile(r'''<(?:img|a)\s[^>]*?(?:src|href)=["']([^"']+)["']''')
HEADING = re.compile(r'^ {0,3}#{1,6}\s+(.*?)(?:\s+#+)?\s*$', re.MULTILINE)
ANCHOR = re.compile(r'''<a\s[^>]*?(?:id|name)=["']([^"']+)["']''')


def files(root):
    """All files of the tree as paths from its root, without what is built and what is hidden."""
    found = set()
    for place, inner, names in os.walk(root):
        inner[:] = [x for x in inner
                    if x == '.github' or not (x.startswith('.') or x in ('build', 'out', '__pycache__'))]
        place = pathlib.Path(place).relative_to(root)
        found.update((place / name).as_posix() for name in names)
    return found


def without_blocks(text):
    """The text with empty lines instead of its blocks of code, so that the lines keep their numbers."""
    fence, lines = None, []
    for line in text.splitlines():
        mark = re.match(r'\s*(`{3,}|~{3,})(.*)', line)
        if fence is None and mark:
            fence = mark[1]
        elif fence is None:
            lines.append(line)
            continue
        elif mark and mark[1].startswith(fence) and not mark[2].strip():
            fence = None
        lines.append('')
    return '\n'.join(lines)


def links(text):
    """Where the text leads to, each with its line."""
    text = CODE.sub(lambda x: re.sub(r'[^\n]', ' ', x[0]), without_blocks(text))
    for pattern in (INLINE, DEFINED, TAG):
        for match in pattern.finditer(text):
            target = next((x for x in match.groups() if x is not None), '')
            yield text.count('\n', 0, match.start()) + 1, target


def anchors(text):
    """The names of the headings, as GitHub makes them."""
    text, seen, names = without_blocks(text), collections.Counter(), set(ANCHOR.findall(text))
    for heading in HEADING.findall(text):
        words = re.sub(r'!?\[([^\]]*)\]\([^)]*\)', r'\1', heading)
        name = re.sub(r'[^\w\- ]', '', words.lower()).replace(' ', '-')
        names.add(f'{name}-{seen[name]}' if seen[name] else name)
        seen[name] += 1
    return names


def copied(root):
    """The files of spec/ that belong to JanusOS. Their links are right there, and not ours to change."""
    sums = root / 'spec/SHA256SUMS'
    lines = sums.read_text(encoding='utf-8').splitlines() if sums.exists() else []
    return {f'spec/{line[66:]}' for line in lines if not line.startswith('#')}


def modules(root):
    """The directories of all modules."""
    text = (root / 'settings.gradle.kts').read_text(encoding='utf-8')
    return [name.strip(':').replace(':', '/')
            for call in re.findall(r'^include\(([^)]*)\)', text, re.MULTILINE)
            for name in re.findall(r'"([^"]+)"', call)]


def check(root=ROOT, rules=None):
    """What is wrong, one line for each."""
    root = pathlib.Path(root)
    have, wrong = files(root), []
    for place in sorted({*modules(root), *(RULES if rules is None else rules)}):
        if f'{place}/AGENTS.md' not in have:
            wrong.append(f'{place}: has no AGENTS.md')
    directories = {parent.as_posix() for name in have for parent in pathlib.PurePosixPath(name).parents}
    texts = {name: (root / name).read_text(encoding='utf-8') for name in sorted(have) if name.endswith('.md')}
    names = {name: anchors(text) for name, text in texts.items()}
    leads, foreign = collections.defaultdict(set), copied(root)
    for name, text in texts.items():
        if name in foreign:
            continue
        for line, target in links(text):
            if re.match(r'[a-z][a-z0-9+.-]*:', target, re.IGNORECASE):
                continue
            path, _, anchor = urllib.parse.unquote(target).partition('#')
            to = os.path.normpath(os.path.join(os.path.dirname(name), path)) if path else name
            if path.startswith('/') or not path and not anchor or to not in have | directories:
                wrong.append(f'{name}:{line}: {target or "an empty link"} leads nowhere')
            elif anchor and anchor not in names.get(to, ()):
                wrong.append(f'{name}:{line}: {to} has no heading #{anchor}')
            else:
                leads[name].add(to)
    if INDEX not in have:
        return [*wrong, f'{INDEX}: is missing']
    reached, way = {INDEX}, [INDEX]
    while way:
        for to in leads[way.pop()] - reached:
            reached.add(to)
            if READ.fullmatch(to):
                way.append(to)
    wrong += [f'{name}: cannot be reached from {INDEX}'
              for name in sorted(have) if name.startswith('docs/') and name not in reached]
    return wrong


if __name__ == '__main__':
    if len(sys.argv) > 1:
        sys.exit('usage: tools/docs.py')
    found = check()
    print('\n'.join(found), end='\n' if found else '')
    sys.exit(1 if found else 0)
