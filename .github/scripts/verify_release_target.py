"""Reject an existing tag or draft targeting a different checkout before upload."""
import argparse
import re
import sys


def verify_target(tag, checkout, draft, draft_target, remote_refs):
    if not re.fullmatch(r"[0-9a-f]{40,64}", checkout):
        raise ValueError("Invalid checkout SHA")
    refs = {}
    for line in remote_refs.splitlines():
        if line.strip():
            sha, ref = line.split()
            if ref in refs or ref not in (f"refs/tags/{tag}", f"refs/tags/{tag}^{{}}"):
                raise ValueError("Unexpected or ambiguous remote tag")
            refs[ref] = sha
    direct = refs.get(f"refs/tags/{tag}")
    peeled = refs.get(f"refs/tags/{tag}^{{}}")
    if peeled and not direct:
        raise ValueError("Annotated tag lacks direct reference")
    remote_commit = peeled or direct
    if remote_commit and remote_commit != checkout:
        raise ValueError("Existing remote tag targets a different commit")
    if draft == "true" and draft_target != checkout:
        raise ValueError("Existing draft is not pinned to this exact checkout commit")
    if draft == "false" and not remote_commit:
        raise ValueError("Published release has no verified remote tag")
    if draft not in ("", "true", "false"):
        raise ValueError("Unrecognized release state")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--tag", required=True)
    parser.add_argument("--checkout", required=True)
    parser.add_argument("--draft", required=True)
    parser.add_argument("--draft-target", required=True)
    args = parser.parse_args()
    try:
        verify_target(args.tag, args.checkout, args.draft, args.draft_target, sys.stdin.read())
    except ValueError as error:
        raise SystemExit(f"Release target verification failed: {error}") from error


if __name__ == "__main__":
    main()
