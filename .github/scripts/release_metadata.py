#!/usr/bin/env python3
"""
Builds release metadata for a tagged HabitzTrackz release.

Outputs:
  update-manifest.json  — consumed by the in-app update checker (GitHub Release asset)
  releases.json         — consumed by the website (download + release-notes pages)
  release-body.md       — GitHub Release description

Usage:
  release_metadata.py --version 1.0.1 --version-code 1000001 --apk path.apk --repo owner/name \
      --cert-sha256 <hex> --notes android/release-notes/1.0.1.json \
      [--previous-manifest prev.json] --out-dir dist
"""

import argparse
import datetime as dt
import hashlib
import json
import pathlib
import re
import sys

APP_ID = "com.habitztrackz.app"
MIN_SDK = 28
HEX64 = re.compile(r"^[0-9a-f]{64}$")


def sha256(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def load_notes(path: pathlib.Path) -> dict:
    data = json.loads(path.read_text(encoding="utf-8"))
    notes = {
        "summary": str(data.get("summary", "")).strip(),
        "whats_new": [str(x).strip() for x in data.get("whats_new", []) if str(x).strip()],
        "bug_fixes": [str(x).strip() for x in data.get("bug_fixes", []) if str(x).strip()],
        "security": [str(x).strip() for x in data.get("security", []) if str(x).strip()],
    }
    if not notes["summary"] and not any(notes[k] for k in ("whats_new", "bug_fixes", "security")):
        sys.exit(f"Release notes {path} are empty.")
    return {"notes": notes, "mandatory": bool(data.get("mandatory", False)),
            "min_supported_version_code": int(data.get("min_supported_version_code", 0))}


def main() -> None:
    p = argparse.ArgumentParser()
    p.add_argument("--version", required=True)
    p.add_argument("--version-code", required=True, type=int)
    p.add_argument("--apk", required=True, type=pathlib.Path)
    p.add_argument("--repo", required=True)
    p.add_argument("--cert-sha256", required=True)
    p.add_argument("--notes", required=True, type=pathlib.Path)
    p.add_argument("--previous-manifest", type=pathlib.Path)
    p.add_argument("--out-dir", required=True, type=pathlib.Path)
    p.add_argument("--date", default=dt.datetime.now(dt.UTC).date().isoformat())
    a = p.parse_args()

    cert = a.cert_sha256.replace(":", "").strip().lower()
    if not HEX64.match(cert):
        sys.exit("Invalid certificate fingerprint.")
    if not re.fullmatch(r"\d+\.\d+\.\d+", a.version):
        sys.exit("Version must be MAJOR.MINOR.PATCH.")
    if not re.fullmatch(r"[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+", a.repo):
        sys.exit("Invalid repository name.")

    meta = load_notes(a.notes)
    apk_name = f"HabitzTrackz-v{a.version}.apk"
    release = {
        "version_name": a.version,
        "version_code": a.version_code,
        "release_date": a.date,
        "apk_url": f"https://github.com/{a.repo}/releases/download/v{a.version}/{apk_name}",
        "apk_size_bytes": a.apk.stat().st_size,
        "sha256": sha256(a.apk),
        "signing_cert_sha256": cert,
        "min_sdk": MIN_SDK,
        "mandatory": meta["mandatory"],
        "notes": meta["notes"],
    }

    history: list[dict] = []
    min_supported = meta["min_supported_version_code"]
    if a.previous_manifest and a.previous_manifest.exists():
        prev = json.loads(a.previous_manifest.read_text(encoding="utf-8"))
        if prev.get("application_id") != APP_ID:
            sys.exit("Previous manifest has a different application id.")
        prev_latest = prev.get("latest", {})
        if int(prev_latest.get("version_code", 0)) >= a.version_code:
            sys.exit(f"versionCode {a.version_code} must be greater than the published {prev_latest.get('version_code')}.")
        if prev_latest.get("signing_cert_sha256") not in (None, cert):
            sys.exit("Signing certificate changed since the previous release — installed apps could not update.")
        history = [r for r in prev.get("releases", []) if int(r.get("version_code", 0)) < a.version_code]
        min_supported = max(min_supported, int(prev.get("min_supported_version_code", 0)))

    releases = sorted([release, *history], key=lambda r: -int(r["version_code"]))[:50]
    manifest = {
        "schema_version": 1,
        "application_id": APP_ID,
        "min_supported_version_code": min_supported,
        "latest": release,
        "releases": releases,
    }

    out = a.out_dir
    out.mkdir(parents=True, exist_ok=True)
    (out / "update-manifest.json").write_text(json.dumps(manifest, indent=2) + "\n", encoding="utf-8")
    (out / "releases.json").write_text(
        json.dumps({"repository": a.repo, "latest": release, "releases": releases}, indent=2) + "\n", encoding="utf-8"
    )
    (out / f"{apk_name}.sha256").write_text(f"{release['sha256']}  {apk_name}\n", encoding="utf-8")

    n = meta["notes"]
    body = [f"## HabitzTrackz v{a.version}", "", n["summary"], ""]
    for title, key in (("What's new", "whats_new"), ("Bug fixes", "bug_fixes"), ("Security improvements", "security")):
        if n[key]:
            body += [f"### {title}", *[f"- {x}" for x in n[key]], ""]
    fp = ":".join(cert[i:i + 2] for i in range(0, 64, 2)).upper()
    body += [
        "### Install",
        f"Download **{apk_name}** below (Android 9 / API {MIN_SDK} or newer). Already installed? "
        "Open HabitzTrackz › Settings › About & updates.",
        "",
        "### Verify",
        f"- SHA-256: `{release['sha256']}`",
        f"- Signing certificate SHA-256: `{fp}`",
        f"- Size: {release['apk_size_bytes']:,} bytes · versionCode {a.version_code}",
    ]
    (out / "release-body.md").write_text("\n".join(body) + "\n", encoding="utf-8")
    print(json.dumps({"apk_name": apk_name, "sha256": release["sha256"], "size": release["apk_size_bytes"]}))


if __name__ == "__main__":
    main()
