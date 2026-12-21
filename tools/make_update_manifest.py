#!/usr/bin/env python3
"""Writes the update manifest (update.json) that the app reads for one release.

    python3 tools/make_update_manifest.py APK --apk-url URL [--changelog app/src/main/assets/changelog.json]
                                          [--gradle app/build.gradle] [--out update.json] [--notes-out release-notes.md]
                                          [--package cz.mintos.settings] [--app-name "MintOS Settings"]

The MintOS apps (.github/workflows/release-mintos.yml) also pass --package, so the Updater can check that a release
belongs to the app it updates, and --app-name for the release notes.

The version code and name come from app/build.gradle. The notes and date come from the changelog entry
with the same versionCode, so a release cannot ship without a changelog entry. The SHA-256 is computed from
the APK itself; the app refuses any download that does not match it.
"""
import argparse
import hashlib
import json
import pathlib
import re
import sys


def main() -> None:
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("apk", help="the signed release APK that will be published")
    ap.add_argument("--apk-url", required=True, help="public https URL the APK will be served from")
    ap.add_argument("--changelog", default="app/src/main/assets/changelog.json")
    ap.add_argument("--gradle", default="app/build.gradle")
    ap.add_argument("--out", default="update.json")
    ap.add_argument("--notes-out", help="optional: also write the notes as Markdown for the release page")
    ap.add_argument("--package", help="optional: the app's package name, written to the manifest")
    ap.add_argument("--app-name", default="mintUI", help="the app's name in the release notes")
    args = ap.parse_args()

    if not args.apk_url.startswith("https://"):
        sys.exit("apk-url must start with https://")

    gradle = pathlib.Path(args.gradle).read_text(encoding="utf-8")
    code_m = re.search(r"versionCode\s+(\d+)", gradle)
    name_m = re.search(r"versionName\s+'([^']+)'", gradle)
    if not code_m or not name_m:
        sys.exit(f"could not read versionCode/versionName from {args.gradle}")
    code, name = int(code_m.group(1)), name_m.group(1)

    entries = json.loads(pathlib.Path(args.changelog).read_text(encoding="utf-8"))
    entry = next((e for e in entries if e["versionCode"] == code), None)
    if entry is None:
        sys.exit(f"{args.changelog} has no entry for versionCode {code}; add one before releasing")
    if entry["versionName"] != name:
        sys.exit(f"changelog says {entry['versionName']} for versionCode {code}, but the app is {name}")

    apk = pathlib.Path(args.apk)
    sha256 = hashlib.sha256(apk.read_bytes()).hexdigest()

    manifest = {
        "versionCode": code,
        "versionName": name,
        "date": entry.get("date", ""),
        "notes": entry["notes"],
        "apkUrl": args.apk_url,
        "sha256": sha256,
    }
    if args.package:
        manifest["package"] = args.package
    pathlib.Path(args.out).write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {args.out}: versionCode {code} ({name}), sha256 {sha256}")

    if args.notes_out:
        lines = [f"{args.app_name} {name}", ""] + [f"- {note}" for note in entry["notes"]]
        pathlib.Path(args.notes_out).write_text("\n".join(lines) + "\n", encoding="utf-8")
        print(f"wrote {args.notes_out}")


if __name__ == "__main__":
    main()
