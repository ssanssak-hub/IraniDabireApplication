#!/usr/bin/env python3
"""
Applies the small source edits that add the "Avestan letters" icon to Free Design
and hardens the ancient pens. The files involved (FreeDesignActivity.kt is ~190 KB) are too
large to resend in full without risking corruption, so the edits are done with exact-string
anchors. The script is idempotent (already-applied edits are skipped) and writes nothing
unless every anchor was found.
"""
import os
import sys

ROOT = os.environ.get("REPO_ROOT", os.getcwd())
PKG = "PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/"
ONLY = os.environ.get("ONLY", "")

LAYER_OLD = "canvas.saveLayer(x0 - pad, y0 - pad, x1 + pad, y1 + pad, lp)"
LAYER_NEW = ("(if (lp.alpha >= 255) canvas.save() "
             "else canvas.saveLayer(x0 - pad, y0 - pad, x1 + pad, y1 + pad, lp))")

AVESTAN_ICON_BRANCH = """Icon.AVESTAN_PEN -> {
                    // ★ حروف اوستایی: حرف اوستایی از فونت برنامه (اگر آماده نبود، یک قلم ساده)
                    if (!FreeDesignPensAvestan.drawGlyphIcon(c, 0x10B00, 12f, 12f, 19f, solid())) {
                        val p = line(1.9f)
                        c.save()
                        c.rotate(-38f, 12f, 12f)
                        c.drawRoundRect(RectF(5f, 3.5f, 15f, 19f), 2.2f, 2.2f, p)
                        c.drawLine(5f, 8f, 15f, 8f, p)
                        poly(c, solid(0.9f), true, 15f, 3.5f, 20f, 8.5f, 15f, 13.5f)
                        c.restore()
                    }
                }
                """

AVESTAN_TILE = """if (FreeDesignPensAvestan.owns(pen.id)) {
            FreeDesignPensAvestan.drawTile(c, pen, s, colorStyle.firstColor())
            return bmp
        }

        """

# file -> (path, [(anchor, replacement, already-applied marker, replace_all)])
EDITS = {
    "activity": (PKG + "FreeDesignActivity.kt", [
        ("private enum class PenStripFilter { NONE, FIXED, ANIMATED, PEN3D, PEN3D_STATIC }",
         "private enum class PenStripFilter { NONE, FIXED, ANIMATED, PEN3D, PEN3D_STATIC, AVESTAN }",
         "PEN3D_STATIC, AVESTAN", False),
        ('it.kind != PenKind.ERASER && !it.id.startsWith("anim_") && !FreeDesignPens3DStatic.has(it.id)',
         'it.kind != PenKind.ERASER && !it.id.startsWith("anim_") && !FreeDesignPens3DStatic.has(it.id) &&\n            !FreeDesignPensAvestan.owns(it.id)',
         "!FreeDesignPensAvestan.owns(it.id)", False),
        ("PenStripFilter.NONE -> emptyList()",
         "PenStripFilter.AVESTAN -> FreeDesignPensAvestan.pens\n        PenStripFilter.NONE -> emptyList()",
         "PenStripFilter.AVESTAN -> FreeDesignPensAvestan.pens", False),
        ("PenStripFilter.NONE -> return",
         'PenStripFilter.AVESTAN -> AppLang.t("حروف اوستایی", "Avestan letters")\n            PenStripFilter.NONE -> return',
         "PenStripFilter.AVESTAN -> AppLang.t(", False),
        (") { togglePenStrip(PenStripFilter.PEN3D_STATIC) }",
         ") { togglePenStrip(PenStripFilter.PEN3D_STATIC) }\n\n"
         "        // ★ دکمهٔ حروف اوستایی: هر حرف یک قلم هوشمند است و شکلش از فونت برنامه می‌آید\n"
         "        iconBtn(\n"
         "            FreeDesignIcons.Icon.AVESTAN_PEN,\n"
         '            AppLang.t("حروف اوستایی", "Avestan letters"),\n'
         "            active = penStripFilter == PenStripFilter.AVESTAN\n"
         "        ) { togglePenStrip(PenStripFilter.AVESTAN) }",
         "FreeDesignIcons.Icon.AVESTAN_PEN", False),
    ]),
    "icons": (PKG + "FreeDesignIcons.kt", [
        ("enum class Icon {\n        UNDO,",
         "enum class Icon {\n        AVESTAN_PEN, UNDO,",
         "AVESTAN_PEN, UNDO,", False),
        ("Icon.UNDO -> drawUndo(c)",
         AVESTAN_ICON_BRANCH + "Icon.UNDO -> drawUndo(c)",
         "Icon.AVESTAN_PEN ->", False),
        ("        val cx = s * 0.5f\n        val cy = s * 0.38f",
         "        " + AVESTAN_TILE + "val cx = s * 0.5f\n        val cy = s * 0.38f",
         "FreeDesignPensAvestan.drawTile", False),
    ]),
    "ancient": (PKG + "FreeDesignPensAncient.kt", [
        (LAYER_OLD, LAYER_NEW, "if (lp.alpha >= 255) canvas.save()", True),
    ]),
    "ancientplus": (PKG + "FreeDesignPensAncientPlus.kt", [
        (LAYER_OLD, LAYER_NEW, "if (lp.alpha >= 255) canvas.save()", True),
    ]),
}


def main() -> int:
    plan = []
    for key, (rel, edits) in EDITS.items():
        if ONLY and key not in ONLY.split(","):
            continue
        path = os.path.join(ROOT, rel)
        if not os.path.isfile(path):
            print(f"ERROR: missing file {rel}")
            return 1
        with open(path, encoding="utf-8") as f:
            text = f.read()
        changed = False
        for anchor, repl, marker, replace_all in edits:
            if marker in text:
                print(f"skip (already applied): {key}: {anchor[:50]!r}")
                continue
            n = text.count(anchor)
            if n == 0 or (n > 1 and not replace_all):
                print(f"ERROR: anchor found {n} time(s) in {rel}: {anchor[:70]!r}")
                return 1
            text = text.replace(anchor, repl)
            changed = True
            print(f"ok: {key}: {anchor[:50]!r} x{n}")
        if changed:
            plan.append((path, text))
    for path, text in plan:
        with open(path, "w", encoding="utf-8", newline="") as f:
            f.write(text)
    print(f"done, {len(plan)} file(s) changed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
