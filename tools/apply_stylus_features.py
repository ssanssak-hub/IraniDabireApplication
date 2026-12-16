#!/usr/bin/env python3
"""
Second batch of small source edits (anchors, idempotent, all-or-nothing):
  * StrokePoint gets tilt/orientation; the canvas records them; projects save pressure + tilt
    (before this, pressure was NOT saved at all and every reloaded stroke got pressure 1.0)
  * historical touch samples keep their own pressure (they all used the latest one)
  * stylus settings icon in the Free Design toolbar
  * hold-to-snap shapes and "next colour" air action hooks in FreeDesignStylus
  * the smart reed pen reads the tilt stored on the stroke
"""
import os
import sys

ROOT = os.environ.get("REPO_ROOT", os.getcwd())
PKG = "PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard/"
ONLY = os.environ.get("ONLY", "")

STYLUS_ICON_BRANCH = """Icon.STYLUS -> {
                    // ★ قلم نوری: بدنهٔ قلم، نوک و یک نقطهٔ فشار
                    val p = line(1.9f)
                    c.drawLine(6f, 18f, 17f, 7f, p)
                    c.drawLine(17f, 7f, 20f, 4f, p)
                    poly(c, solid(0.9f), true, 4.5f, 20f, 5.4f, 16.4f, 7.8f, 18.8f)
                    c.drawCircle(19f, 19f, 1.7f, solid(0.75f))
                }
                """

SAVE_PRESSURE = """o.put("p", p)
            // ★ فشار و شیب قلم هم ذخیره می‌شود (قبلاً فشار ذخیره نمی‌شد و بعد از بازکردن طرح همه ۱ بود)
            if (s.points.any { it.pressure != 1f || it.tilt >= 0f }) {
                val pa = JSONArray()
                val ta = JSONArray()
                for (pt in s.points) {
                    pa.put((pt.pressure * 100f).roundToInt() / 100.0)
                    ta.put(if (pt.tilt < 0f) -1.0 else (pt.tilt * 100f).roundToInt() / 100.0)
                    ta.put(if (pt.orient.isNaN()) 9.0 else (pt.orient * 100f).roundToInt() / 100.0)
                }
                o.put("pr", pa)
                o.put("tl", ta)
            }"""

LOAD_PRESSURE = """val pra = o.optJSONArray("pr")
                    if (pra != null && pra.length() == pts.size) {
                        val tla = o.optJSONArray("tl")
                        val hasTl = tla != null && tla.length() == pts.size * 2
                        for (q in pts.indices) {
                            val p0 = pts[q]
                            val tl0 = if (hasTl) tla!!.optDouble(q * 2, -1.0).toFloat() else -1f
                            val or0 = if (hasTl) tla!!.optDouble(q * 2 + 1, 9.0).toFloat() else 9f
                            pts[q] = StrokePoint(p0.x, p0.y, p0.t, pra.optDouble(q, 1.0).toFloat(), tl0, if (or0 > 5f) Float.NaN else or0)
                        }
                    }
                    if (pts.isEmpty()) continue"""

# file -> (path, [(anchor, replacement, already-applied marker, replace_all)])
EDITS = {
    "pens": (PKG + "FreeDesignPens.kt", [
        ("    val t: Long,\n    val pressure: Float = 1f\n)",
         "    val t: Long,\n    val pressure: Float = 1f,\n    /** شیب قلم نوری (۰ تا π/2)؛ -۱ یعنی داده‌ای نیست (انگشت). */\n    val tilt: Float = -1f,\n    /** جهت قلم نوری روی صفحه (رادیان)؛ NaN یعنی داده‌ای نیست. */\n    val orient: Float = Float.NaN\n)",
         "val orient: Float = Float.NaN", False),
    ]),
    "canvas": (PKG + "FreeDesignCanvasView.kt", [
        ("mapY(y, f.second), now, event.getPressure(index))",
         "mapY(y, f.second), now, event.getPressure(index), FreeDesignStylusExtras.tiltOf(event, index), FreeDesignStylusExtras.orientOf(event, index))",
         "FreeDesignStylusExtras.tiltOf(event, index)", False),
        ("StrokePoint(mapX(hx, f.first), mapY(hy, f.second), ht, pr)",
         "StrokePoint(mapX(hx, f.first), mapY(hy, f.second), ht, event.getHistoricalPressure(pi, h), FreeDesignStylusExtras.tiltOfH(event, pi, h), FreeDesignStylusExtras.orientOfH(event, pi, h))",
         "FreeDesignStylusExtras.tiltOfH(event, pi, h)", False),
        ("StrokePoint(mapX(x, f.first), mapY(y, f.second), event.eventTime, pr)",
         "StrokePoint(mapX(x, f.first), mapY(y, f.second), event.eventTime, pr, FreeDesignStylusExtras.tiltOf(event, pi), FreeDesignStylusExtras.orientOf(event, pi))",
         "FreeDesignStylusExtras.tiltOf(event, pi)", False),
        ("a.t + ((b.t - a.t) * u).toLong(), a.pressure)",
         "a.t + ((b.t - a.t) * u).toLong(), a.pressure, a.tilt, a.orient)",
         "a.pressure, a.tilt, a.orient)", False),
        ("StrokePoint(it.x * sx, it.y * sy, it.t, it.pressure)",
         "StrokePoint(it.x * sx, it.y * sy, it.t, it.pressure, it.tilt, it.orient)",
         "it.pressure, it.tilt, it.orient)", False),
        ("StrokePoint(p0.x + 0.4f, p0.y, p0.t + 16, p0.pressure)",
         "StrokePoint(p0.x + 0.4f, p0.y, p0.t + 16, p0.pressure, p0.tilt, p0.orient)",
         "p0.pressure, p0.tilt, p0.orient)", False),
    ]),
    "project": (PKG + "FreeDesignProject.kt", [
        ('o.put("p", p)', SAVE_PRESSURE, 'o.put("pr", pa)', False),
        ("if (pts.isEmpty()) continue", LOAD_PRESSURE, 'o.optJSONArray("pr")', False),
    ]),
    "ancientplus": (PKG + "FreeDesignPensAncientPlus.kt", [
        ("val o = FreeDesignStylus.orientationAt(pts[i].t)",
         "val o = if (!pts[i].orient.isNaN()) pts[i].orient else FreeDesignStylus.orientationAt(pts[i].t)",
         "if (!pts[i].orient.isNaN())", False),
        ("val tilt = FreeDesignStylus.tiltAt(pts[i].t)",
         "val tilt = if (pts[i].tilt >= 0f) pts[i].tilt else FreeDesignStylus.tiltAt(pts[i].t)",
         "if (pts[i].tilt >= 0f)", False),
    ]),
    "stylus": (PKG + "FreeDesignStylus.kt", [
        ("                lastStylusMs = now\n                recordTilt(e)\n            }",
         "                lastStylusMs = now\n                recordTilt(e)\n                FreeDesignStylusExtras.trackHold(e, now)\n            }",
         "FreeDesignStylusExtras.trackHold", False),
        ("        private fun finishGesture(v: View) {\n            stylusDown = false",
         "        private fun finishGesture(v: View) {\n            FreeDesignStylusExtras.maybeSnap(v, canvas, settings, savedPen == null)\n            stylusDown = false",
         "FreeDesignStylusExtras.maybeSnap", False),
        ("AirAction.NEXT_COLOR, AirAction.NONE -> Unit",
         "AirAction.NEXT_COLOR -> FreeDesignStylusExtras.nextColor(canvas)\n                AirAction.NONE -> Unit",
         "FreeDesignStylusExtras.nextColor", False),
    ]),
    "icons": (PKG + "FreeDesignIcons.kt", [
        ("AVESTAN_PEN, UNDO,", "AVESTAN_PEN, STYLUS, UNDO,", "AVESTAN_PEN, STYLUS, UNDO,", False),
        ("Icon.UNDO -> drawUndo(c)", STYLUS_ICON_BRANCH + "Icon.UNDO -> drawUndo(c)", "Icon.STYLUS ->", False),
    ]),
    "activity": (PKG + "FreeDesignActivity.kt", [
        (") { togglePenStrip(PenStripFilter.AVESTAN) }",
         ") { togglePenStrip(PenStripFilter.AVESTAN) }\n\n"
         "        // ★ تنظیمات قلم نوری در طراحی آزاد\n"
         "        iconBtn(\n"
         "            FreeDesignIcons.Icon.STYLUS,\n"
         '            AppLang.t("قلم نوری", "Stylus"),\n'
         "            active = false\n"
         "        ) { FreeDesignStylusExtras.showSettings(this@FreeDesignActivity) }",
         "FreeDesignIcons.Icon.STYLUS", False),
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
