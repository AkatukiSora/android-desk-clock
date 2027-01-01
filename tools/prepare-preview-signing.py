#!/usr/bin/env python3
"""Select and validate an unsigned APK using GitHub's run and PR metadata."""

import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import zipfile


MAX_APK_BYTES = 16 * 1024 * 1024


def github_json(endpoint, *options):
    return json.loads(subprocess.check_output(["gh", "api", endpoint, *options]))


def main():
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    repository = event["repository"]
    run = event["workflow_run"]
    if (
        repository["full_name"] != os.environ["GITHUB_REPOSITORY"]
        or run["repository"]["id"] != repository["id"]
        or run["path"] != ".github/workflows/preview.yml"
        or run["event"] != "pull_request"
        or run["conclusion"] != "success"
    ):
        raise ValueError("A successful PR preview run in this repository is required")
    repo = f"repos/{repository['full_name']}"
    head_sha = run["head_sha"]
    head_branch = run["head_branch"]
    head_repository = run["head_repository"]
    version_code = run["run_number"]
    if not isinstance(head_sha, str) or not re.fullmatch(r"[0-9a-f]{40}", head_sha):
        raise ValueError("Invalid source commit")
    if type(version_code) is not int or not 1 <= version_code <= 2_100_000_000:
        raise ValueError("Invalid preview versionCode")

    owner = head_repository["owner"]["login"]
    # workflow_run.pull_requests can be empty for a fork. Resolve the open PR
    # from GitHub's source repository, branch and commit instead of the APK.
    pulls = github_json(
        f"{repo}/pulls", "--method", "GET", "--paginate", "--slurp",
        "-f", f"head={owner}:{head_branch}", "-f", "base=main", "-f", "state=open",
    )
    matches = [
        pull["number"]
        for page in pulls
        for pull in page
        if pull["base"]["repo"]["id"] == repository["id"]
        and pull["base"]["ref"] == "main"
        and pull["state"] == "open"
        and pull["head"]["repo"] is not None
        and pull["head"]["repo"]["id"] == head_repository["id"]
        and pull["head"]["ref"] == head_branch
        and pull["head"]["sha"] == head_sha
    ]
    if len(matches) != 1 or type(matches[0]) is not int or matches[0] <= 0:
        raise ValueError("The run must match exactly one current open PR into main")
    number = matches[0]

    artifact_name = f"unsigned-desk-clock-attempt-{run['run_attempt']}"
    artifacts = github_json(
        f"{repo}/actions/runs/{run['id']}/artifacts", "--method", "GET",
        "-f", f"name={artifact_name}",
    )
    if artifacts["total_count"] != 1:
        raise ValueError("Expected exactly one unsigned APK artifact for this run attempt")
    artifact, = artifacts["artifacts"]
    if (
        artifact["name"] != artifact_name
        or artifact["expired"]
        or not 0 < artifact["size_in_bytes"] <= MAX_APK_BYTES
    ):
        raise ValueError("The unsigned APK artifact is missing, expired or too large")
    archive = subprocess.check_output(["gh", "api", f"{repo}/actions/artifacts/{artifact['id']}/zip"])
    if (
        len(archive) != artifact["size_in_bytes"]
        or "sha256:" + hashlib.sha256(archive).hexdigest() != artifact["digest"]
    ):
        raise ValueError("Unsigned artifact size or digest does not match GitHub metadata")

    # Do not extract arbitrary paths or execute anything supplied by a PR.
    work = Path(os.environ["RUNNER_TEMP"]) / "desk-clock-preview"
    work.mkdir(mode=0o700)
    apk = work / "unsigned.apk"
    with zipfile.ZipFile(io.BytesIO(archive)) as zipped:
        entries = zipped.infolist()
        if (
            len(entries) != 1
            or entries[0].filename != "desk-clock-unsigned.apk"
            or not 0 < entries[0].file_size <= MAX_APK_BYTES
        ):
            raise ValueError("Artifact must contain just the expected unsigned APK")
        apk.write_bytes(zipped.read(entries[0]))

    aapt2 = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0/aapt2"
    badging = subprocess.check_output(
        [aapt2, "dump", "badging", apk], text=True, stderr=subprocess.DEVNULL,
    )
    package = f"dev.sora_lab.deskclock.pr{number}"
    version = f"pr.{number}+{head_sha[:12]}"
    expected = f"package: name='{package}' versionCode='{version_code}' versionName='{version}' "
    if not badging.startswith(expected):
        raise ValueError("APK ID, versionCode or versionName does not match the PR run")

    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as output:
        output.write(f"number={number}\n")
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as summary:
        summary.write(f"Preview for [PR #{number}](https://github.com/{repository['full_name']}/pull/{number})\n")


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, zipfile.BadZipFile, subprocess.CalledProcessError) as error:
        raise SystemExit(f"Preview signing stopped: {error}") from None
