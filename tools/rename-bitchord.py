#!/usr/bin/env python3
"""Puts BitChord's code under SomiMusic's names.

SomiMusic began as BitChord, whose code calls itself com.music.bitchord. Run in a
checkout of BitChord, this renames its packages, files and identifiers, so that
Git can compare a newer version with SomiMusic; merge-bitchord.sh does the rest.
What says who wrote the code, and the names that other programs know, stay.
"""
import os
import re
import subprocess

NAMES = [
    ("com.dev.bitchord", "com.mahmoud.somimusic.dev"),
    ("com.music.bitchord", "com.mahmoud.somimusic"),
    ("com/music/bitchord", "com/mahmoud/somimusic"),
    ("com_music_bitchord", "com_mahmoud_somimusic"),
    ("BITCHORD", "SOMIMUSIC"),
    ("BitChord", "SomiMusic"),
    ("bitchord", "somimusic"),
    ("بیت‌کورد", "سومی موزیک"),
]

KEEP = re.compile(
    r"""
      /\*(?:(?!\*/).)*?Copyright.*?\*/          # a licence header
    | (?:^[ \t]*//[^\n]*\n)*?^[ \t]*//[^\n]*Copyright[^\n]*\n(?:^[ \t]*//[^\n]*\n)*
    | kushagrasinghx/BitChord | TeamBitChord/BitChord-PC
    | BitChord\ by\ Kushagra\ Singh
    | bitchordAuth | WWW-Authenticate[^\n]*   # what addons and their servers expect
    """,
    re.VERBOSE | re.DOTALL | re.MULTILINE,
)

# SomiMusic's own pages, which say what comes from where, and the licences.
LEAVE = re.compile(r"^(?:[^/]+\.md|LICENSE|licenses/.*|tools/(?:rename|merge)-bitchord\..*)$")


def rename(text):
    for old, new in NAMES:
        text = text.replace(old, new)
    return text


def rename_code(text):
    parts, end = [], 0
    for kept in KEEP.finditer(text):
        parts += [rename(text[end:kept.start()]), kept[0]]
        end = kept.end()
    return "".join(parts) + rename(text[end:])


def main():
    listed = subprocess.run(["git", "ls-files", "-z"], check=True, capture_output=True).stdout
    for path in filter(None, listed.decode().split("\0")):
        if LEAVE.match(path) or not os.path.isfile(path) or os.path.islink(path):
            continue
        with open(path, "rb") as file:
            data = file.read()
        if b"\0" not in data:
            try:
                renamed = rename_code(data.decode()).encode()
            except UnicodeDecodeError:
                renamed = data
            if renamed != data:
                with open(path, "wb") as file:
                    file.write(renamed)
        if rename(path) != path:
            os.makedirs(os.path.dirname(rename(path)), exist_ok=True)
            os.rename(path, rename(path))
            try:
                os.removedirs(os.path.dirname(path))
            except OSError:
                pass  # not empty yet


if __name__ == "__main__":
    main()
