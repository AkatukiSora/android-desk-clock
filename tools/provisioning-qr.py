#!/usr/bin/env python3
"""Generate Android Device Owner enrollment files for an exact signed APK."""

import argparse
import base64
import hashlib
import json
from pathlib import Path
import subprocess
from urllib.parse import urlsplit


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path, help="signed APK that will be served at the download URL")
    parser.add_argument("url", help="version-specific, public HTTPS download URL for that APK")
    parser.add_argument("--out-dir", type=Path, default=Path("build"))
    args = parser.parse_args()

    try:
        url = urlsplit(args.url)
        if (url.scheme != "https" or not url.hostname or url.username is not None
                or url.fragment or not url.path.endswith(".apk")):
            parser.error("use a direct HTTPS APK download URL without credentials or a fragment")
    except ValueError as error:
        parser.error(str(error))

    try:
        digest = hashlib.sha256(args.apk.read_bytes()).digest()
        checksum = base64.urlsafe_b64encode(digest).decode("ascii").rstrip("=")
        config = {
            "android.app.extra.PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME":
                "dev.sora_lab.deskclock/local.deskclock.ClockAdmin",
            "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_DOWNLOAD_LOCATION": args.url,
            "android.app.extra.PROVISIONING_DEVICE_ADMIN_PACKAGE_CHECKSUM": checksum,
            "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED": True,
        }
        payload = json.dumps(config, separators=(",", ":")).encode("utf-8")
        image = subprocess.run(
            ["qrencode", "-t", "PNG", "-l", "M", "-s", "8", "-m", "4", "-o", "-"],
            input=payload, stdout=subprocess.PIPE, check=True,
        ).stdout
        args.out_dir.mkdir(parents=True, exist_ok=True)
        (args.out_dir / "desk-clock-provisioning.json").write_bytes(payload + b"\n")
        (args.out_dir / "desk-clock-provisioning.png").write_bytes(image)
    except FileNotFoundError as error:
        parser.exit(1, f"Missing input or command: {error.filename}\n")
    except (OSError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"Could not generate the provisioning QR code: {error}\n")


if __name__ == "__main__":
    main()
