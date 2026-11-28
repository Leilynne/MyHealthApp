#!/usr/bin/env python3
"""Read the current shared queue identifiers from the existing serv script on stdin."""
import json
import re
import sys

source = sys.stdin.read()
patterns = {
    "CI_SHARED_LOCK_NAME": r"^CI_SHARED_LOCK_NAME=([a-zA-Z0-9_.-]+)$",
    "CI_SHARED_LABEL_PREFIX": r"^CI_SHARED_LABEL_PREFIX=([a-zA-Z0-9_.-]+)$",
    "CI_SHARED_TICKET_PREFIX": r"^CI_SHARED_TICKET_PREFIX=([a-zA-Z0-9_.-]+)$",
}
settings = {}
for key, pattern in patterns.items():
    match = re.search(pattern, source, re.MULTILINE)
    if not match:
        sys.exit(f"Cannot discover {key}; inspect the current serv queue protocol manually")
    settings[key] = match.group(1)
print(json.dumps(settings, indent=2))
