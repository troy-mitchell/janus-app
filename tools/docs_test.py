#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
# Copyright (c) 2026 Troy Mitchell <me@troy-y.org>
#
# Usage: tools/docs_test.py    sees tools/docs.py find each kind of fault in a small tree of its own

import pathlib
import tempfile
import unittest

import docs

# A tree without a fault
GOOD = {
    'settings.gradle.kts': 'include(":core:model", ":ui")\ninclude(":app")\n',
    'core/model/AGENTS.md': '# Model\n',
    'ui/AGENTS.md': '# UI\n',
    'app/AGENTS.md': '# App\n',
    'tools/AGENTS.md': '# Tools\n',
    'README.md': '# Janus\n\n![A picture](docs/images/a.png)\n',
    'docs/README.md': '# Documents\n\n[Home](../README.md), [one](one.md#a-heading-of-it) and [tools](../tools/)\n',
    'docs/one.md': '# One\n\n## A `heading` of it\n',
    'docs/images/a.png': '',
}


class DocsTest(unittest.TestCase):
    def wrong(self, rules=('tools',), without=(), **changed):
        """What is found in the good tree with some files changed. A name has `__` for a slash."""
        tree = GOOD | {name.replace('__', '/') + '.md': text for name, text in changed.items()}
        with tempfile.TemporaryDirectory() as root:
            for name, text in tree.items():
                if name not in without:
                    path = pathlib.Path(root, name)
                    path.parent.mkdir(parents=True, exist_ok=True)
                    path.write_text(text, encoding='utf-8')
            return docs.check(root, rules)

    def test_good(self):
        self.assertEqual([], self.wrong())

    def test_agents(self):
        self.assertEqual(['core/model: has no AGENTS.md'], self.wrong(without=['core/model/AGENTS.md']))
        self.assertEqual(['app: has no AGENTS.md'], self.wrong(without=['app/AGENTS.md']))
        self.assertEqual(['tools/e2e: has no AGENTS.md'], self.wrong(rules=['tools', 'tools/e2e']))

    def test_links(self):
        for text in ('[a](two.md)', '![a](images/b.png)', '[a]: two.md', '<img src="b.png" alt="">',
                     '[a](<two words.md>)', '[a](two.md "Title")', '[a](../../out.md)', '[a](/docs/one.md)',
                     '[a]()', '[![a](images/a.png)](two.md)', '| [a](two.md) |', '[a](build/made.md)'):
            with self.subTest(text):
                found = self.wrong(docs__one=f'# One\n\n## A heading of it\n\n{text}\n', docs__build__made='')
                self.assertEqual(1, len(found), found)
                self.assertRegex(found[0], r'^docs/one\.md:5: .* leads nowhere$')

    def test_no_links(self):
        text = '''# One

## A heading of it

[a](https://example.org/two.md) [b](mailto:a@example.org) `[c](two.md)`

```md
[d](two.md)
# Not a heading
```
'''
        self.assertEqual([], self.wrong(docs__one=text))

    def test_headings(self):
        there = '# One\n\n## A heading of it\n## Twice, and more\n## Twice, and more\n## [Linked](one.md) `x_y`\n'
        for anchor in ('one', 'twice-and-more', 'twice-and-more-1', 'linked-x_y'):
            self.assertEqual([], self.wrong(docs__one=f'{there}\n[a](#{anchor})\n'))
        for target in ('#two', '#twice-and-more-2', 'one.md#Twice', '../README.md#one', 'images/a.png#one'):
            with self.subTest(target):
                found = self.wrong(docs__one=f'{there}\n[a]({target})\n')
                self.assertEqual(1, len(found), found)
                self.assertIn(' has no heading #', found[0])

    def test_reach(self):
        self.assertEqual(['docs/two.md: cannot be reached from docs/README.md'], self.wrong(docs__two='# Two\n'))
        # What only an AGENTS.md leads to is not found by a reader of docs/
        agents = '# Tools\n\n[Two](../docs/two.md)\n'
        self.assertEqual(1, len(self.wrong(docs__two='# Two\n', tools__AGENTS=agents)))
        # Two that lead to each other are not reached either
        self.assertEqual(2, len(self.wrong(docs__two='[a](three.md)', docs__three='[a](two.md)')))
        self.assertEqual([], self.wrong(docs__two='# Two\n', docs__one='# One\n## A heading of it\n[a](two.md)\n'))
        self.assertIn('docs/README.md: is missing', self.wrong(without=['docs/README.md']))

    def test_copied(self):
        """A copy from JanusOS has links that lead somewhere only there, but it has headings to lead to."""
        with tempfile.TemporaryDirectory() as root:
            for name, text in (GOOD | {
                'spec/SHA256SUMS': f'# JanusOS\n{"0" * 64}  protocol.md\n',
                'spec/protocol.md': '# Protocol\n\n## Time\n\n[a](overview.md)\n',
                'spec/AGENTS.md': '[a](protocol.md#time) [b](overview.md)\n',
            }).items():
                path = pathlib.Path(root, name)
                path.parent.mkdir(parents=True, exist_ok=True)
                path.write_text(text, encoding='utf-8')
            self.assertEqual(['spec/AGENTS.md:1: overview.md leads nowhere'], docs.check(root, ['spec']))


if __name__ == '__main__':
    unittest.main()
