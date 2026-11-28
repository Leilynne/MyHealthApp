#!/usr/bin/env python3
"""Enable repository units or apply verified branch protection using Forgejo API."""

import argparse
import json
import os
from pathlib import Path
import sys
from urllib.error import HTTPError, URLError
from urllib.parse import quote, urlparse
from urllib.request import Request, urlopen


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["enable-actions", "configure-queue", "protect"])
    parser.add_argument("--server", default="https://forgejo.hellsingoff.org")
    parser.add_argument("--repo", default="Leilynne/MyHealthApp")
    parser.add_argument("--sha", help="Successful pull-request HEAD SHA; required for protect")
    parser.add_argument("--protocol-file", type=Path, help="Shared serv queue settings JSON")
    args = parser.parse_args()
    token = os.environ.get("FORGEJO_TOKEN")
    if not token:
        parser.error("Set FORGEJO_TOKEN in your environment (repository admin, write:repository)")
    if urlparse(args.server).scheme != "https":
        parser.error("--server must use HTTPS")
    if len(args.repo.split("/")) != 2:
        parser.error("--repo must be owner/repository")
    base = args.server.rstrip("/") + "/api/v1/repos/" + quote(args.repo, safe="/")

    def api(method, path="", payload=None):
        body = json.dumps(payload).encode() if payload is not None else None
        request = Request(base + path, data=body, method=method, headers={
            "Authorization": "token " + token,
            "Content-Type": "application/json",
        })
        with urlopen(request, timeout=30) as response:
            data = response.read()
            return json.loads(data) if data else None

    repo = api("GET")
    if not repo.get("permissions", {}).get("admin"):
        parser.error("The token must have admin permission on this repository")
    if repo["default_branch"] != "master":
        parser.error("Default branch is not master; update workflows and protection first")
    if args.action == "enable-actions":
        api("PATCH", payload={"has_actions": True, "has_packages": True, "has_pull_requests": True})
        actual = api("GET")
        if not all(actual.get(k) for k in ["has_actions", "has_packages", "has_pull_requests"]):
            raise RuntimeError("Repository units were not enabled")
        print("Actions, Packages and Pull Requests enabled")
        return

    if args.action == "configure-queue":
        if not args.protocol_file:
            parser.error("configure-queue requires --protocol-file")
        variables = json.loads(args.protocol_file.read_text())
        expected = {"CI_SHARED_LOCK_NAME", "CI_SHARED_LABEL_PREFIX", "CI_SHARED_TICKET_PREFIX"}
        if set(variables) != expected or not all(isinstance(v, str) and v for v in variables.values()):
            parser.error("Protocol file must contain exactly the three CI_SHARED_* settings")
        for name, value in variables.items():
            endpoint = "/actions/variables/" + name
            try:
                api("GET", endpoint)
            except HTTPError as error:
                if error.code != 404:
                    raise
                api("POST", endpoint, {"value": value})
            else:
                api("PUT", endpoint, {"value": value})
            if api("GET", endpoint).get("data") != value:
                raise RuntimeError(f"Variable verification failed: {name}")
        print("Shared queue variables configured and verified")
        return

    if not args.sha:
        parser.error("protect requires --sha with a successful pull-request HEAD SHA")
    policy_path = Path(__file__).resolve().parents[2] / ".forgejo/branch-protection.json"
    policy = json.loads(policy_path.read_text())
    status = api("GET", "/commits/" + quote(args.sha, safe="") + "/status")
    contexts = {s["context"]: s["status"] for s in status.get("statuses", [])}
    for context in policy["status_check_contexts"]:
        if contexts.get(context) != "success":
            parser.error(f"Required context {context!r} is not successful. Observed: {contexts}. "
                         "Check the PR run and adjust branch-protection.json if the server uses another name.")
    endpoint = "/branch_protections/master"
    try:
        current = api("GET", endpoint)
    except HTTPError as error:
        if error.code != 404:
            raise
        current = None
    if current is None:
        api("POST", "/branch_protections", policy)
    else:
        # Preserve an existing stricter approval requirement.
        policy["required_approvals"] = max(policy["required_approvals"], current.get("required_approvals", 0))
        policy["status_check_contexts"] = sorted(set(
            policy["status_check_contexts"] + (current.get("status_check_contexts") or [])
        ))
        update = {k: v for k, v in policy.items() if k != "rule_name"}
        api("PATCH", endpoint, update)
    actual = api("GET", endpoint)
    for key, expected in policy.items():
        if key != "rule_name" and actual.get(key) != expected:
            raise RuntimeError(f"Verification failed for {key}")
    print("master protected; direct pushes disabled; PR quality status required, including admins")


if __name__ == "__main__":
    try:
        main()
    except HTTPError as error:
        sys.exit(f"Forgejo API returned HTTP {error.code}; check token permissions and repository name")
    except (URLError, RuntimeError) as error:
        sys.exit(str(error))
