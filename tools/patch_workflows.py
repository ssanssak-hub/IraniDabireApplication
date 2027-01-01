#!/usr/bin/env python3
"""Patch build.yml, upload-to-all-stores.yml and tvradio-module.yml.

Run from the repository root:  python3 tools/patch_workflows.py
All-or-nothing: if any anchor is missing or ambiguous, no file is written.
"""
import sys
import textwrap
from pathlib import Path

WF = Path(".github/workflows")
BUILD, UPLOAD, TVR = "build.yml", "upload-to-all-stores.yml", "tvradio-module.yml"
files = {n: (WF / n).read_text(encoding="utf-8") for n in (BUILD, UPLOAD, TVR)}
errors = []

if "Delete release keystore" in files[BUILD]:
    sys.exit("Already applied.")


def edit(name, anchors, new, mode="replace"):
    """Find consecutive lines (compared stripped); new text takes the first line's indent."""
    lines = files[name].split("\n")
    n = len(anchors)
    hits = [i for i in range(len(lines) - n + 1)
            if [x.strip() for x in lines[i:i + n]] == anchors]
    if len(hits) != 1:
        errors.append(f"{name}: {len(hits)} matches for {anchors[0]!r}")
        return
    i = hits[0]
    pad = lines[i][: len(lines[i]) - len(lines[i].lstrip())]
    block = [pad + x if x else "" for x in textwrap.dedent(new).strip("\n").split("\n")]
    if mode == "before":
        lines[i:i] = block
    elif mode == "after":
        lines[i + n:i + n] = block
    else:
        lines[i:i + n] = block
    files[name] = "\n".join(lines)


def sub(name, old, new):
    count = files[name].count(old)
    if count != 1:
        errors.append(f"{name}: {count} matches for {old!r}")
        return
    files[name] = files[name].replace(old, new)


LATEST_APP_TAG = ("gh release list --repo \"$GITHUB_REPOSITORY\" --exclude-drafts --limit 100 "
                  "--json tagName --jq '.[].tagName' | grep -E '^v[0-9]+([.][0-9]+)+$' "
                  "| sort -V | tail -n1")

# ───────────── build.yml ─────────────
edit(BUILD, ["- name: Decode release keystore", "run: |",
             'echo "${{ secrets.RELEASE_KEYSTORE_BASE64 }}" | base64 -d > release.keystore'], r"""
- name: Decode release keystore
  env:
    KEYSTORE_B64: ${{ secrets.RELEASE_KEYSTORE_BASE64 }}
  run: |
    printf '%s' "$KEYSTORE_B64" | base64 -d > release.keystore
""")

edit(BUILD, ["- name: TV and radio module stays outside the APK"], r"""
- name: Verify APK signature and write checksums
  run: |
    set -euo pipefail
    APKSIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -n1)
    "$APKSIGNER" verify --print-certs renamed/dabire_irani_iranian_script.apk
    (cd renamed && sha256sum *.apk > SHA256SUMS.txt)
    cat renamed/SHA256SUMS.txt

""", "before")

edit(BUILD, ['PREV=$(gh api "repos/${GITHUB_REPOSITORY}/releases/latest" \\',
             "--jq '.assets[] | select(.name==\"dabire_irani_iranian_script.apk\") | .size' 2>/dev/null | head -n1 || true)"],
     "PREV_TAG=$(" + LATEST_APP_TAG + " || true)\n" + r"""PREV=""
if [ -n "$PREV_TAG" ]; then
  PREV=$(gh release view "$PREV_TAG" --repo "$GITHUB_REPOSITORY" --json assets --jq '.assets[] | select(.name=="dabire_irani_iranian_script.apk") | .size' 2>/dev/null || true)
fi
""")

edit(BUILD, ['NOTES="$RUNNER_TEMP/release_body.md"'], 'TITLE="$TITLE (پیش‌نمایش)"', "after")
# The banner goes after '---', so it never reaches the store changelogs
edit(BUILD, ['} > "$NOTES"'],
     r"""printf '\n> ⚠️ نسخهٔ پیش‌نمایش. نسخهٔ پایدار در مخزن دانلود منتشر می‌شود.\n'""", "before")
sub(BUILD, "ssanssak-hub/Persian-font-keyboard-/issues", "ssanssak-hub/IraniDabireApplication/issues")
sub(BUILD, '--draft --target "$GITHUB_SHA"', '--draft --prerelease --target "$GITHUB_SHA"')
sub(BUILD, "--draft=false --latest", "--draft=false --prerelease --latest=false")
edit(BUILD, ["PersianFontKeyboard/renamed/dabire_irani_iranian_script.apk"], r"""
PersianFontKeyboard/renamed/dabire_irani_iranian_script.apk \
PersianFontKeyboard/renamed/SHA256SUMS.txt
""")
edit(BUILD, ["- name: Force kill orphan Java processes"], r"""
- name: Delete release keystore
  if: always()
  run: rm -f release.keystore

""", "before")

# ───────────── upload-to-all-stores.yml ─────────────
edit(UPLOAD, ['TAG=$(gh release view --repo "$GITHUB_REPOSITORY" --json tagName --jq .tagName)'],
     "# Source releases are pre-releases, so 'latest' cannot be used\n"
     "TAG=$(" + LATEST_APP_TAG + " || true)")

edit(UPLOAD, ["SHA_MAIN=$(sha256sum dist/dabire_irani_iranian_script.apk | cut -d' ' -f1)"], r"""
if gh release download "$TAG" --repo "$GITHUB_REPOSITORY" --pattern SHA256SUMS.txt --clobber --dir dist; then
  (cd dist && sha256sum --check --ignore-missing SHA256SUMS.txt)
else
  echo "⚠️ این Release فایل SHA256SUMS ندارد (ساخت قدیمی)"
fi
APKSIGNER=$(ls "$ANDROID_HOME"/build-tools/*/apksigner | sort -V | tail -n1)
"$APKSIGNER" verify dist/dabire_irani_iranian_script.apk
(cd dist && sha256sum *.apk > SHA256SUMS.txt)
""", "before")

edit(UPLOAD, ["dist/${{ env.VERSIONED_APK }}"], r"""
dist/${{ env.VERSIONED_APK }}
dist/SHA256SUMS.txt
""")
sub(UPLOAD, "releases/latest/download/${{ env.VERSIONED_APK }}",
    "releases/download/${{ env.RELEASE_TAG }}/${{ env.VERSIONED_APK }}")

edit(UPLOAD, ['- name: "5c) Delete previous releases (only after a successful new one)"'], r"""
- name: "5b-3) Confirm the release is stable and latest"
  if: steps.github_release.outcome == 'success'
  env:
    GH_TOKEN: ${{ secrets.DESTINATION_REPO_TOKEN }}
  run: |
    set -euo pipefail
    gh release edit "$RELEASE_TAG" --repo "$DEST_REPO" --prerelease=false --latest
    test "$(gh api "repos/$DEST_REPO/releases/latest" --jq .tag_name)" = "$RELEASE_TAG"

""", "before")

# New input: dry run for every destination
edit(UPLOAD, ["bazaar_dry_run:"], r"""
dry_run:
  description: 'آزمایشی: هیچ مقصدی چیزی دریافت نمی‌کند'
  required: false
  type: boolean
  default: false
""", "before")
edit(UPLOAD, ["FORCE: ${{ inputs.force }}"], "DRY_ALL: ${{ inputs.dry_run }}", "after")
edit(UPLOAD, ['if ! selected "$group"; then'], r"""
if [ "${DRY_ALL:-false}" = "true" ]; then
  reason=dry; text="🧪 dry-run"
elif ! selected "$group"; then
""")
edit(UPLOAD, ['case "$reason" in'], '  dry)        label="🧪 dry-run" ;;', "after")

# ───────────── tvradio-module.yml ─────────────
edit(TVR, ['APK_TAG=$(gh release view --repo "$GITHUB_REPOSITORY" --json tagName --jq .tagName) \\'],
     "APK_TAG=$(" + LATEST_APP_TAG + ") \\")

if errors:
    sys.exit("Nothing written:\n" + "\n".join(errors))
for name, text in files.items():
    (WF / name).write_text(text, encoding="utf-8")
    print("patched", name)
