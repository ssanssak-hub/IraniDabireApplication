import re, sys, os, pathlib
os.chdir('PersianFontKeyboard/app/src/main/java/com/example/persianfontkeyboard')
E = []   # (file, line, old, new)
def e(f,l,o,n): E.append((f,l,o,n))

# --- UNNECESSARY_SAFE_CALL
e("AppIconActivity.kt",515,"load?.invoke()","load.invoke()")
e("AutoSubtitleActivity.kt",490,"fit?.level","fit.level")
e("FreeDesignBackgroundFxTicker.kt",32,"canvas?.invalidate()","canvas.invalidate()")
e("IconInstaller.kt",115,"remote?.members","remote.members")
e("dictionary/NeuralTts.kt",289,"r.body?.string()","r.body.string()")
e("dictionary/NeuralTts.kt",321,"r.body?.string()","r.body.string()")
e("print/PrintExtras.kt",307,'r.body?.string() ?: ""',"r.body.string()")
e("onboarding/TourCard.kt",307,"onNever?.invoke()","onNever.invoke()")
for l,(a,b) in {122:("intent?.getStringArrayListExtra","intent.getStringArrayListExtra"),
                123:("intent?.getStringExtra","intent.getStringExtra"),
                124:("intent?.getLongExtra","intent.getLongExtra"),
                125:("intent?.getBooleanExtra","intent.getBooleanExtra"),
                126:("intent?.getBooleanExtra","intent.getBooleanExtra")}.items():
    e("dictionary/WordPlaylistService.kt",l,a,b)
e("dictionary/MySubmissionsActivity.kt",128,"st?.second","st.second")   # both occurrences handled by replace-all flag below
# --- UNNECESSARY_NOT_NULL_ASSERTION
e("FontDownloadActivity.kt",370,"installedName!!","installedName")
e("IconInstaller.kt",134,"remote!!.id","remote.id")
e("IconInstaller.kt",134,"remote!!.sig","remote.sig")
e("MainMenuApply.kt",1239,"cfg.fontFile!!","cfg.fontFile")
e("dictionary/DictionaryRepository.kt",533,"o!!.audioPath","o.audioPath")
e("dictionary/OfflineTalarMedia.kt",546,"best!!.time","best.time")
e("dictionary/OfflineTalarMedia.kt",558,"best!!.time","best.time")
e("dictionary/OfflineTalarStore.kt",316,"compact!!.size","compact.size")
e("dictionary/OfflineTalarStore.kt",361,"compact!!.size","compact.size")
e("handwriting/HandwritingData.kt",228,"encode(result!!)","encode(result)")
e("translate/LiveTranslateController.kt",756,"it.translated!!.trim()","it.translated.trim()")
e("translate/TranslateFileActivity.kt",348,"pdf!!.pageCount","pdf.pageCount")
e("translate/TranslateFileActivity.kt",371,"pdf!!.text(","pdf.text(")
e("translate/TranslateFileActivity.kt",392,"raw!!,","raw,")
# --- REDUNDANT_CALL_OF_CONVERSION_METHOD
e("FreeDesignBackgroundPresets.kt",437,"(x+h*.08f).toFloat()","(x+h*.08f)")
e("FreeDesignBackgroundPresets.kt",438,"(y+w*.04f).toFloat()","(y+w*.04f)")
e("FreeDesignCanvasView.kt",3341,"a = near.toFloat()","a = near")
e("FreeDesignPensExtra.kt",966,"* 0.035f).toFloat()","* 0.035f)")
e("FreeDesignPensExtra.kt",1003,"i * 2.1f).toFloat()","i * 2.1f)")
e("FreeDesignPensExtra.kt",1034,"* .01f).toFloat()","* .01f)")
e("FreeDesignPensExtra.kt",1060,"t * 1.5f + idx).toFloat()","t * 1.5f + idx)")
e("MovieDownloadManager.kt",739,"st.size.toLong()","st.size")
e("MovieDownloadManager.kt",884,"st.time.toDouble()","st.time")
e("dictionary/SpeechEngineActivity.kt",902,"it.label?.toString() ?: it.name","it.label ?: it.name")
for v in ("nx","ny","nz"):
    e("print/PrintExtras.kt",225,f"Math.round({v} / len * 8).toLong()",f"Math.round({v} / len * 8)")
# --- USELESS_ELVIS / USELESS_CAST (provably safe ones)
e("CustomKeyboardView.kt",676,"fontTypeface ?: charPaint.typeface","fontTypeface")
e("EmojiFontActivity.kt",55,"uris ?: emptyList()","uris")
e("FreeDesignCanvasView.kt",1868,"cutoff ?: 0L","cutoff")
e("dictionary/NeuralTts.kt",354,'(res.error ?: "")',"res.error")
e("BrushTextEditor.kt",435,"e as Spannable","e")
# --- SENSELESS_COMPARISON (provably safe ones)
e("CustomKeyboardView.kt",694,"look.bold && keyFace != null","look.bold")
e("IraniDabireh.kt",725,"(pv != null && isVowelLetter(pv)","(isVowelLetter(pv)")
e("dictionary/OfflineTalarAttachViews.kt",736,"checked && st != null && st.by","checked && st.by")
e("translate/LiveTranslateController.kt",506,"ahead && uri != null","ahead")
e("translate/LookAheadAudioFeeder.kt",230,"real && out != null","real")
e("wordgame/puzzle/PicturePuzzleDialog.kt",747,"restored && saved != null","restored")
e("dictionary/PublishedFiles.kt",242,"state is FileCheck.Mine && state.status","state.status")
# --- UNNECESSARY_LATEINIT
e("dictionary/AppKeyboardAttach.kt",66,"private lateinit var","private var")
for l in (444,445,446,458,459,465,467,468,469,470,471):
    e("wordgame/ui/GameScreens.kt",l,"private lateinit var","private var")
# --- PARAMETER_NAME_CHANGED_ON_OVERRIDE (SubtitleBurnActivity)
RANGE = {"SubtitleBurnActivity.kt":[(1362,1366,{"t":"text"}),(1378,1382,{"n":"scriptName","i":"scriptIndex","t":"totalScripts"})]}

base = pathlib.Path('.')
files = {}
def load(f):
    if f not in files: files[f] = open(f,encoding='utf-8',newline='').read().split('\n')
    return files[f]
fail=0; applied=0
for f,l,o,n in E:
    src = load(f); line = src[l-1]
    cnt = line.count(o)
    if cnt == 0:
        print("MISS", f, l, o); fail+=1; continue
    if cnt > 1 and not (f.endswith("MySubmissionsActivity.kt")):
        print("MULTI", f, l, o, cnt); fail+=1; continue
    src[l-1] = line.replace(o, n); applied+=1
for f, rs in RANGE.items():
    src = load(f)
    for a,b,mp in rs:
        for ln in range(a,b+1):
            s = src[ln-1]
            for k,v in mp.items():
                s = re.sub(r'(?<![\w.\\])'+k+r'(?!\w)', v, s)
            src[ln-1]=s
        applied+=1
if fail: print("FAILED", fail); sys.exit(1)
for f,src in files.items(): open(f,'w',encoding='utf-8',newline='').write('\n'.join(src))
print("applied", applied, "files", len(files))
