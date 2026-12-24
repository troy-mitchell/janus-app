#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-only
"""Draws the icon anew, as icon.png: the whole canvas of 108 dp.

A browser does the work on the graphics chip: one built on Chromium, found in the PATH or named by $BROWSER.
Without one, let the processor do it: render.py -- --use-angle=swiftshader --enable-unsafe-swiftshader
"""
import argparse
import os
import shutil
import subprocess
import tempfile
import threading
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

HERE = Path(__file__).resolve().parent


class Handler(SimpleHTTPRequestHandler):
    """Gives the page its files and takes the picture from it."""

    def __init__(self, *args, answer, **kwargs):
        self.answer = answer
        super().__init__(*args, directory=str(HERE), **kwargs)

    def log_message(self, *args):
        pass

    def do_POST(self):
        self.answer["path"] = self.path
        self.answer["body"] = self.rfile.read(int(self.headers["Content-Length"]))
        self.send_response(204)
        self.end_headers()
        self.answer["ready"].set()


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--size", type=int, default=1080, help="in pixels")
    parser.add_argument("--frames", type=int, default=260, help="how many rays each pixel gets")
    parser.add_argument("--seconds", type=int, default=600, help="how long to wait")
    parser.add_argument("--output", type=Path, default=HERE / "icon.png")
    parser.add_argument("flags", nargs="*", help="more flags for the browser, after --")
    args = parser.parse_args()

    names = ["google-chrome-stable", "google-chrome", "chromium", "chromium-browser", "chrome-headless-shell"]
    browser = os.environ.get("BROWSER") or next(filter(None, map(shutil.which, names)), None)
    if not browser:
        raise SystemExit("no browser found, set BROWSER")

    answer = {"ready": threading.Event()}
    server = ThreadingHTTPServer(("127.0.0.1", 0), partial(Handler, answer=answer))
    threading.Thread(target=server.serve_forever, daemon=True).start()
    page = f"http://127.0.0.1:{server.server_port}/page.html?size={args.size}&frames={args.frames}"
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        flags = ["--headless", f"--user-data-dir={profile}", "--ignore-gpu-blocklist", "--no-first-run", *args.flags]
        process = subprocess.Popen([browser, *flags, page], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            ready = answer["ready"].wait(args.seconds)
        finally:
            process.terminate()
            process.wait()
    if not ready:
        raise SystemExit("the browser sent no picture")
    if answer["path"] != "/done":
        raise SystemExit(answer["body"].decode())
    args.output.write_bytes(answer["body"])


if __name__ == "__main__":
    main()
