# رابط: تغییر نمایش برچسب‌ها، تغییر نام و Undo
import sys
from _browser import studio

with studio() as (page, errors):
    page.evaluate("StudioDebug.go('glyphs')")
    page.fill('#gq', '0628'); page.wait_for_timeout(600)
    page.select_option('#gl', 'uni')
    uni = page.inner_text('.cell small')
    old = page.evaluate('StudioDebug.S.font.glyphs.find(g => g.unicodes.includes(0x628)).name')
    page.click('#gRen'); page.click('.cell'); page.fill('#rnN', 'my_beh'); page.click('#rnOk')
    page.select_option('#gl', 'name')
    new = page.inner_text('.cell small')
    page.click('#btnUndo'); page.wait_for_timeout(300)
    back = page.inner_text('.cell small')
    page.reload(); page.wait_for_function('window.StudioDebug')
    saved = page.evaluate("localStorage.getItem('fs.glyphLabel')")
    ok = uni == 'ARABIC LETTER BEH' and new == 'my_beh' and back == old and saved == 'name' and not errors
    print('OK' if ok else 'FAIL', uni, new, back, saved, errors[:3])
    sys.exit(0 if ok else 1)
