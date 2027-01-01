def sub(f, o, n, c=1):
    s = open(f, encoding='utf-8').read()
    assert s.count(o) == c, (f, o, s.count(o))
    open(f, 'w', encoding='utf-8').write(s.replace(o, n))


K = 'PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/ChangelogHelper.kt'
sub(K, '        if (onDetails != null) {\n', '''        if (onDetails != null) {
            (context as? Activity)?.let { act ->
                val chef = actionButton(act, Action(ReadmeIntro.buttonLabel(act), true) { ReadmeIntro.show(act) })
                content.addView(chef, LinearLayout.LayoutParams(-1, dp(act, 46)).apply { bottomMargin = dp(act, 8) })
            }
''')
M = '        val searchLp = LinearLayout.LayoutParams(-1, -2)\n        searchLp.setMargins(dp(context, 14), dp(context, 12)'
sub(K, M, '''        (context as? Activity)?.let { act ->
            outer.addView(buildActionBar(act, listOf(Action(ReadmeIntro.buttonLabel(act), true) { ReadmeIntro.show(act) })))
        }

''' + M)
sub(K, '        return if (local.isNotEmpty()) local else readRemoteHistory()\n', '''        val history = if (local.isNotEmpty()) local else readRemoteHistory()
        // نسخهٔ جاری همیشه همان متن «تغییرات نسخه» است
        val current = readBundledNotes(context)?.let { toEntry(AppInfo.shortVersion, it) } ?: return history
        return (listOf(current) + history).distinctBy { it.version }
            .sortedWith { a, b -> compareVersions(b.version, a.version) }
''')
sub(K, 'val all = (remote + current).distinctBy', '''val installed = current.filter { it.version == AppInfo.shortVersion }
                val all = (installed + remote + current).distinctBy''')

G = 'PersianFontKeyboard/app/release-notes.gradle'
sub(G, "        include 'RELEASED_NOTES_*.md'\n    }\n", """        include 'RELEASED_NOTES_*.md'
    }
    from(releaseNotesDir.parentFile) {
        include 'README.md'
        rename { 'APP_README.md' }
    }
    from(releaseNotesDir.parentFile) {
        include 'README.en.md'
        rename { 'APP_README_EN.md' }
    }
""")

S = '.github/scripts/archive_release_notes.py'
sub(S, 'if line.strip().startswith("## "):\n', 'if line.strip().startswith("## 🇬🇧"):\n')
sub(S, 'def main():\n', '''def fill_info(version):
    """جاهای خالی جدول اطلاعات (تاریخ، حداقل اندروید، حجم APK) را از مخزن پر می‌کند."""
    text = SRC.read_text(encoding="utf-8")
    new = text
    m = re.search(r"minSdk\\s*=?\\s*(\\d+)", GRADLE.read_text(encoding="utf-8"))
    if m:
        sdk = int(m.group(1))
        android = {21: "5.0", 23: "6.0", 24: "7.0", 26: "8.0", 28: "9", 29: "10"}.get(sdk)
        if android:
            new = new.replace("Android X.X (API XX)", f"Android {android} (API {sdk})")
    try:
        url = "https://api.github.com/repos/ssanssak-hub/Ancient-Iranian-script-download-/releases/latest"
        with urllib.request.urlopen(url, timeout=15) as r:
            rel = json.load(r)
        if norm(rel["tag_name"].lstrip("v")) == version:
            new = new.replace("YYYY-MM-DD", rel["published_at"][:10])
            sizes = [a["size"] for a in rel["assets"] if a["name"].endswith(".apk")]
            if sizes:
                new = new.replace("XX مگابایت", f"{max(sizes) / 1048576:.0f} مگابایت")
    except Exception as e:
        print(f"release-notes: اطلاعات Release دریافت نشد: {e}")
    if new != text:
        SRC.write_text(new, encoding="utf-8")


def main():
''')
sub(S, '    write_details(version, lines)\n', '    if not details_only:\n        fill_info(version)\n        lines = clean(SRC.read_text(encoding="utf-8"))\n    write_details(version, lines)\n')
sub(S, 'import re\n', 'import json\nimport re\n')
sub(S, 'import sys\n', 'import sys\nimport urllib.request\n')
