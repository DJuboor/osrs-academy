#!/usr/bin/env python3
"""`near.py <word> <choice>...`: " (did you mean <nearest>?)" when a choice is close to the word, else nothing. The
recipes' and scripts' usage lines add it after an unknown name (stdlib only: the host's python3 too)."""
import difflib
import sys

if len(sys.argv) > 2 and (m := difflib.get_close_matches(sys.argv[1], sys.argv[2:], 1, 0.5)):
    print(f" (did you mean {m[0]}?)", end="")
