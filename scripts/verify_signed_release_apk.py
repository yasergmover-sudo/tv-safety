#!/usr/bin/env python3
"""Verify the latest stable signed x86_64 release APK before emulator install."""
from __future__ import annotations

import hashlib
import json
import os
import pathlib
import re
import subprocess
import sys

apk = pathlib.Path(os.environ["APK_PATH"])
sums_path = pathlib.Path(os.environ["SHA256SUMS_PATH"])
signer_path = pathlib.Path(os.environ["SIGNER_PATH"])
artifacts = pathlib.Path(os.environ.get("ARTIFACT_DIR", "artifacts"))
artifacts.mkdir(parents=True, exist_ok=True)
release_tag = os.environ["RELEASE_TAG"]
match_tag = re.fullmatch(r"v(\d+\.\d+\.\d+)", release_tag)
if not match_tag:
    raise SystemExit(f"unsupported release tag format: {release_tag!r}")
version = match_tag.group(1)
expected_name = f"SmartTVSafety-{version}-x86_64.apk"
if apk.name != expected_name or not apk.is_file():
    raise SystemExit(f"expected signed release asset {expected_name}; found {apk}")

wanted = []
for line in sums_path.read_text(encoding="utf-8").splitlines():
    parts = line.split()
    if len(parts) >= 2 and parts[-1].lstrip("*") == expected_name:
        wanted.append(parts[0].lower())
if len(wanted) != 1 or not re.fullmatch(r"[0-9a-f]{64}", wanted[0]):
    raise SystemExit("release SHA256SUMS has no unique valid digest for the x86_64 APK")
digest = hashlib.sha256(apk.read_bytes()).hexdigest()
if digest != wanted[0]:
    raise SystemExit("signed APK SHA-256 does not match the release SHA256SUMS.txt")

expected_signer = signer_path.read_text(encoding="ascii").strip().lower()
if not re.fullmatch(r"[0-9a-f]{64}", expected_signer):
    raise SystemExit("release SIGNER-SHA256.txt is malformed")
android_home = pathlib.Path(os.environ["ANDROID_HOME"])
apksigner = android_home / "build-tools/34.0.0/apksigner"
aapt2 = android_home / "build-tools/34.0.0/aapt2"
verify = subprocess.run([str(apksigner), "verify", "--verbose", "--print-certs", str(apk)],
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, check=False)
if verify.returncode != 0:
    raise SystemExit(f"apksigner verification failed: {verify.stdout[-2000:]}")
match = re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-fA-F]{64})", verify.stdout)
if not match or match.group(1).lower() != expected_signer:
    raise SystemExit("APK signer certificate does not match the release signer manifest")
badging = subprocess.run([str(aapt2), "dump", "badging", str(apk)],
                         stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, check=False)
first = badging.stdout.splitlines()[0] if badging.stdout else ""
if badging.returncode != 0 or "package: name='com.yasser.tvdim'" not in first or f"versionName='{version}'" not in first:
    raise SystemExit(f"APK package/version mismatch: {first}")

report = {
    "release_tag": release_tag,
    "asset": expected_name,
    "sha256": digest,
    "signer_sha256": expected_signer,
    "package": "com.yasser.tvdim",
    "version": version,
    "verified": True,
}
(artifacts / "release-apk-verification.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report, indent=2))
