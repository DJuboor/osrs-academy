"""A world's client config (stdin, as deploy/config.py client or friends prints it) in the form the
phone takes: no update check (the phone's app is installed whole, it stages no jar)."""
import json
import sys

c = json.load(sys.stdin)
c.pop("update_check", None)
json.dump(c, sys.stdout, indent=2)
