# SPDX-License-Identifier: MIT (research/rl/league/bench/LICENSE)
"""The graardor teacher: zilyana's (league/bench/zilyana/teacher.py), whose weighed overhead reads the general's other
style from the view (General Graardor's ranged where Commander Zilyana has magic) and whose pack yak carries the trip
twice the supplies."""
import importlib.util
import pathlib

_spec = importlib.util.spec_from_file_location("zilyana_teacher", pathlib.Path(__file__).resolve().parent.parent / "zilyana" / "teacher.py")
_mod = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(_mod)
Bot = _mod.Bot
