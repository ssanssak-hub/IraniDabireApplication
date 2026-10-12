package com.example.persianfontkeyboard

import android.Manifest
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.*
import android.graphics.Color
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.*
import android.view.Gravity
import android.view.View
import android.view.animation.*
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class SubtitleBurnActivity : AppCompatActivity() {
    private val subtitleLines=mutableListOf<SubtitleLine>()
    private lateinit var adapter:SubtitleLineAdapter
    private lateinit var videoPreview:VideoView
    private lateinit var previewSubtitle:TextView
    private lateinit var timeline:SeekBar
    private var videoPath:String?=null
    private val videoPaths=mutableListOf<String>()
    private val videoNames=mutableListOf<String>()
    private val videoDurations=mutableListOf<Double>()
    private var previewColorAnim:android.animation.ValueAnimator?=null
    private var videoDurationSeconds=0.0
    private var selectedEffect=SubtitleEffect.NONE
    private var selectedQuality="اصل"
    private var removeOriginalAudio = false
    private var selectedVideoEffect = "بدون افکت"
    private var selectedFontFile:String?=null
    private var fontFamilyName="sans-serif"
    private var style=SubtitleStyle()
    private var lastCueIndex=-1
    private val handler=Handler(Looper.getMainLooper())
    private val pickVideo=registerForActivityResult(ActivityResultContracts.GetMultipleContents()){uris->if(uris.isNotEmpty())loadVideos(uris)}
    private val pickReceivedVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) loadVideos(listOf(uri))
    }
    private val pickSrt=registerForActivityResult(ActivityResultContracts.GetContent()){it?.let(::importSrt)}
    private val pickAuto=registerForActivityResult(ActivityResultContracts.StartActivityForResult()){r->if(r.resultCode==RESULT_OK){r.data?.getStringExtra(AutoSubtitleActivity.RESULT_SRT)?.let(::applyAutoSrt)}}
    private val permissionLauncher=registerForActivityResult(ActivityResultContracts.RequestPermission()){ }
    private val ticker=object:Runnable{override fun run(){if(videoPreview.isPlaying){timeline.progress=videoPreview.currentPosition;updatePreviewSubtitle(videoPreview.currentPosition/1000.0)};handler.postDelayed(this,100)}}
    private val receiver=object:BroadcastReceiver(){override fun onReceive(c:Context?,i:Intent?){when(i?.action){SubtitleProcessingService.ACTION_PROGRESS->{findViewById<ProgressBar>(R.id.burnProgressBar).progress=i.getIntExtra("percent",0);findViewById<TextView>(R.id.burnStatusText).text=(if(i.getIntExtra("total",1)>1)"فیلم ${PersianDigits.toPersian(i.getIntExtra("index",1).toString())} از ${PersianDigits.toPersian(i.getIntExtra("total",1).toString())} — " else "")+"در حال پردازش… ${PersianDigits.toPersian(i.getIntExtra("percent",0).toString())}٪"};SubtitleProcessingService.ACTION_FINISHED->{setProcessingUiState(false);val tot=i.getIntExtra("total",1);val ok=i.getIntExtra("okCount",if(i.getBooleanExtra("success",false))1 else 0);val faTot=PersianDigits.toPersian(tot.toString());val faOk=PersianDigits.toPersian(ok.toString());if(i.getBooleanExtra("success",false)){Toast.makeText(this@SubtitleBurnActivity,if(tot>1)"$faTot خروجی با موفقیت ساخته شد و در «فیلم‌های ساخته شده» ذخیره شد" else "خروجی با موفقیت ساخته شد و در کتابخانه ذخیره شد",Toast.LENGTH_LONG).show()}else if(i.getBooleanExtra("cancelled",false)){Toast.makeText(this@SubtitleBurnActivity,if(ok>0)"پردازش لغو شد ($faOk از $faTot خروجی ساخته‌شده ماند)" else "پردازش لغو شد",Toast.LENGTH_SHORT).show()}else Toast.makeText(this@SubtitleBurnActivity,if(ok>0)"$faOk از $faTot خروجی ساخته شد؛ بقیه ناموفق بود" else "پردازش ناموفق بود",Toast.LENGTH_LONG).show()}}}}

    override fun onCreate(savedInstanceState:Bundle?){ThemeManager.apply(this);super.onCreate(savedInstanceState);setContentView(R.layout.activity_subtitle_burn)
        videoPreview=findViewById(R.id.videoPreview);previewSubtitle=findViewById(R.id.previewSubtitle);timeline=findViewById(R.id.subtitleTimeline)
        ContextCompat.registerReceiver(this,receiver,IntentFilter().apply{addAction(SubtitleProcessingService.ACTION_PROGRESS);addAction(SubtitleProcessingService.ACTION_FINISHED)},ContextCompat.RECEIVER_NOT_EXPORTED)
        prepareSelectedFontForFfmpeg();configurePreview()
        findViewById<ImageButton>(R.id.btnBackSubtitle).setOnClickListener{finish()}
        findViewById<Button>(R.id.btnPickVideo).setOnClickListener{showMediaSourceDialog()}
        findViewById<Button>(R.id.btnPickVideo).text="انتخاب رسانه"
        findViewById<Button>(R.id.btnRemoveAudio).setOnClickListener {
            removeOriginalAudio = !removeOriginalAudio
            findViewById<Button>(R.id.btnRemoveAudio).text = if (removeOriginalAudio) "✓ صدای اصلی حذف می‌شود" else "حذف صدای فیلم: خاموش"
            Toast.makeText(this, if (removeOriginalAudio) "صدای فیلم در خروجی حذف خواهد شد" else "صدای اصلی حفظ می‌شود", Toast.LENGTH_SHORT).show()
        }
        findViewById<Button>(R.id.btnReceivedMusic).setOnClickListener { showReceivedFiles("my_music", "آهنگ‌های دریافتی من", "audio/*") }
        findViewById<Button>(R.id.btnReceivedPhotos).setOnClickListener { showReceivedFiles("received_images", "عکس‌های دریافتی من", "image/*") }
        findViewById<Button>(R.id.btnReorderMedia).setOnClickListener { showVideoListDialog() }
        findViewById<Button>(R.id.btnPickVideo).text="انتخاب فیلم (یک یا چند)"
        findViewById<TextView>(R.id.videoPathText).setOnClickListener{showVideoListDialog()}
        findViewById<Button>(R.id.btnImportSrt).setOnClickListener{pickSrt.launch("text/*")}
        findViewById<Button>(R.id.btnAutoSubtitle).setOnClickListener{val vp=videoPath;if(vp==null){Toast.makeText(this,"ابتدا یک فیلم انتخاب کنید",Toast.LENGTH_SHORT).show()}else{pickAuto.launch(Intent(this,AutoSubtitleActivity::class.java).putExtra(AutoSubtitleActivity.EXTRA_VIDEO,vp))}}
        findViewById<Button>(R.id.btnAddLine).setOnClickListener{showLineDialog(null)}
        findViewById<Button>(R.id.btnStartBurn).setOnClickListener{startBurning(false)}
        findViewById<Button>(R.id.btnBackgroundProcess).setOnClickListener{startBurning(true)}
        findViewById<Button>(R.id.btnCancelProcessing).setOnClickListener{startService(Intent(this,SubtitleProcessingService::class.java).setAction(SubtitleProcessingService.ACTION_CANCEL))}
        findViewById<Button>(R.id.btnLibrary).setOnClickListener{startActivity(Intent(this,SubtitleLibraryActivity::class.java))}
        findViewById<Button>(R.id.btnChooseFont).setOnClickListener{FontManager.showFontPickerDialog(this){selectedFontFile=it;prepareSelectedFontForFfmpeg();adapter.notifyDataSetChanged()}}
        findViewById<Button>(R.id.btnStyle).setOnClickListener{showStyleDialog()}
        adapter=SubtitleLineAdapter({currentAppTypeface()},{i->showLineDialog(i)},{i->subtitleLines.removeAt(i);adapter.submitList(subtitleLines.toList());updatePreviewSubtitle(videoPreview.currentPosition/1000.0)})
        findViewById<RecyclerView>(R.id.recyclerSubtitleLines).apply{layoutManager=LinearLayoutManager(this@SubtitleBurnActivity);adapter=this@SubtitleBurnActivity.adapter}
        setupSpinners();handler.post(ticker)
        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    private fun setupSpinners(){
        val effects=SubtitleEffect.values();findViewById<Spinner>(R.id.spinnerEffect).apply{adapter=ArrayAdapter(this@SubtitleBurnActivity,android.R.layout.simple_spinner_item,effects.map{it.displayName});(adapter as ArrayAdapter<*>).setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){selectedEffect=effects[pos];style.effect=selectedEffect;lastCueIndex=-1;updatePreviewSubtitle(videoPreview.currentPosition/1000.0)};override fun onNothingSelected(p:AdapterView<*>?) {}}}
        val videoEffects = listOf("بدون افکت","سیاه‌وسفید","سپیا","روشن","تیره","کنتراست بالا","اشباع رنگ بالا","رنگ ملایم","گرم","سرد","آینه افقی","چرخش ۹۰ درجه","شارپ","محو ملایم","وینیت","قدیمی","سینمایی","نورانی","رنگی","خاکستری","کاهش اشباع","افزایش روشنایی","افزایش کنتراست","تون آبی","تون سبز","تون قرمز","تون بنفش","نرم","نویز فیلم","کنتراست سینمایی")
        findViewById<Spinner>(R.id.spinnerVideoEffect).apply {
            adapter = ArrayAdapter(this@SubtitleBurnActivity, android.R.layout.simple_spinner_dropdown_item, videoEffects)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: AdapterView<*>?) {}
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { selectedVideoEffect = videoEffects[position] }
            }
        }
        val q=listOf("اصل","480p","720p","1080p");findViewById<Spinner>(R.id.spinnerQuality).apply{adapter=ArrayAdapter(this@SubtitleBurnActivity,android.R.layout.simple_spinner_item,q);(adapter as ArrayAdapter<*>).setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onItemSelected(p:AdapterView<*>?,v:View?,pos:Int,id:Long){selectedQuality=q[pos]};override fun onNothingSelected(p:AdapterView<*>?) {}}}
    }
    private fun showMediaSourceDialog() {
        val options = arrayOf("انتخاب یک یا چند فیلم از گالری", "انتخاب فیلم‌های ساخته‌شده", "مرتب‌سازی فیلم‌های انتخاب‌شده")
        AlertDialog.Builder(this).setTitle("انتخاب رسانه").setItems(options) { _, which ->
            when (which) {
                0 -> pickVideo.launch("video/*")
                1 -> startActivity(Intent(this, SubtitleLibraryActivity::class.java))
                2 -> showVideoListDialog()
            }
        }.setNegativeButton("بستن", null).show()
    }

    private fun showReceivedFiles(folderName: String, titleText: String, mime: String) {
        val roots = listOf(File(getExternalFilesDir(null) ?: filesDir, folderName), File(filesDir, folderName))
        val files = roots.flatMap { it.listFiles()?.filter { f -> f.isFile } ?: emptyList() }.distinctBy { it.absolutePath }
        if (files.isEmpty()) {
            AlertDialog.Builder(this).setTitle(titleText).setMessage("هنوز فایلی در این بخش دریافت نشده است. ابتدا از استودیوی مربوطه گزینه «ارسال به دریافتی‌ها» را بزنید.").setPositiveButton("متوجه شدم", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle(titleText).setItems(files.map { it.name }.toTypedArray()) { _, index ->
            val file = files[index]
            try {
                val contentUri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
                val share = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, contentUri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(Intent.createChooser(share, file.name))
            } catch (_: Exception) {
                Toast.makeText(this, file.absolutePath, Toast.LENGTH_LONG).show()
            }
        }.setNegativeButton("بستن", null).show()
    }

    private fun configurePreview(){
        videoPreview.setOnPreparedListener{mp->timeline.max=mp.duration.coerceAtLeast(1);updatePreviewTypeface()}
        videoPreview.setOnCompletionListener{timeline.progress=timeline.max;updatePreviewSubtitle(videoDurationSeconds)}
        timeline.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(s:SeekBar,p:Int,from:Boolean){if(from){videoPreview.seekTo(p);updatePreviewSubtitle(p/1000.0)}};override fun onStartTrackingTouch(s:SeekBar){};override fun onStopTrackingTouch(s:SeekBar){}})
        findViewById<Button>(R.id.btnPlayPause).setOnClickListener{if(videoPreview.isPlaying)videoPreview.pause()else videoPreview.start()}
        updatePreviewTypeface();applyPreviewPosition()
    }
    private fun updatePreviewTypeface(){previewSubtitle.typeface=currentAppTypeface()}
    private fun updatePreviewSubtitle(sec:Double){val idx=subtitleLines.indexOfFirst{sec>=it.startSeconds&&sec<=it.endSeconds};if(idx<0){previewSubtitle.text="";lastCueIndex=-1;return};val cue=subtitleLines[idx];previewSubtitle.text=withSecondLine(if(style.effect==SubtitleEffect.WORD_BY_WORD)AssSubtitleBuilder.wordsVisibleAt(cue,sec).joinToString(" ") else cue.text,cue.text);applyPreviewPosition();applyPreviewStyle();if(idx!=lastCueIndex){lastCueIndex=idx;playPreviewEffect()}}
    /** زیرنویس دوزبانه در پیش‌نمایش: خط دوم با فونت پایه (برای نشانه‌های دبیره‌ی باستانی) زیر خط اول می‌آید. */
    private fun withSecondLine(first:String,fullText:String):CharSequence{val sc=style.secondScript?:return first;val conv=try{ScriptConverter.convert(fullText,sc)}catch(_:Exception){""}.trim();if(conv.isEmpty())return first;return android.text.SpannableStringBuilder(first).append("\n").append(AncientGlyphs.style(this,conv){false})}
    /** فونت پایه را برای ffmpeg آماده می‌کند و نام خانواده‌اش را برمی‌گرداند؛ بدون خط دوم null. */
    private fun ancientFamilyIfNeeded():String?{if(style.secondScript==null)return null;return try{val b=assets.open("fonts/${AncientGlyphs.BASE_FONT}").use{it.readBytes()};File(filesDir,"ffmpeg_fonts").apply{mkdirs()};File(filesDir,"ffmpeg_fonts/${AncientGlyphs.BASE_FONT}").writeBytes(b);FontNameReader.readFamilyName(b)?:AncientGlyphs.BASE_FONT.substringBeforeLast('.')}catch(_:Exception){null}}
    private fun applyPreviewStyle(){previewSubtitle.textSize=style.fontSizeSp.toFloat();if(previewColorAnim?.isRunning!=true)previewSubtitle.setTextColor(style.textColor);previewSubtitle.setShadowLayer(3f,2f,2f,Color.BLACK)}
    private fun applyPreviewPosition(){val p=previewSubtitle.layoutParams as? FrameLayout.LayoutParams?:return;val pos=style.position;p.gravity=when(pos){SubtitlePosition.TOP_LEFT->Gravity.TOP or Gravity.START;SubtitlePosition.TOP_CENTER->Gravity.TOP or Gravity.CENTER_HORIZONTAL;SubtitlePosition.TOP_RIGHT->Gravity.TOP or Gravity.END;SubtitlePosition.MIDDLE_LEFT->Gravity.CENTER_VERTICAL or Gravity.START;SubtitlePosition.CENTER->Gravity.CENTER;SubtitlePosition.MIDDLE_RIGHT->Gravity.CENTER_VERTICAL or Gravity.END;SubtitlePosition.BOTTOM_LEFT->Gravity.BOTTOM or Gravity.START;SubtitlePosition.BOTTOM_CENTER->Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL;SubtitlePosition.BOTTOM_RIGHT->Gravity.BOTTOM or Gravity.END};p.leftMargin=18;p.rightMargin=18;p.topMargin=18;p.bottomMargin=18;previewSubtitle.layoutParams=p}
    private fun animSet(d:Long,vararg parts:Animation):Animation=AnimationSet(false).apply{parts.forEach{it.duration=d;addAnimation(it)};duration=d}
    private fun playPreviewEffect(){previewSubtitle.clearAnimation();previewColorAnim?.cancel();previewColorAnim=null;previewSubtitle.setTextColor(style.textColor)
        if(style.effect==SubtitleEffect.RAINBOW){previewColorAnim=android.animation.ValueAnimator.ofArgb(Color.YELLOW,Color.GREEN,Color.CYAN,Color.MAGENTA,style.textColor).apply{duration=1250;addUpdateListener{previewSubtitle.setTextColor(it.animatedValue as Int)};start()}}
        val a:Animation?=when(style.effect){SubtitleEffect.NONE->null;SubtitleEffect.FADE->AlphaAnimation(0f,1f).apply{duration=320};SubtitleEffect.ZOOM_IN,SubtitleEffect.POP->ScaleAnimation(.65f,.1f+1f,.65f,.1f+1f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f).apply{duration=300;interpolator=OvershootInterpolator()};SubtitleEffect.SLIDE_UP->TranslateAnimation(0f,0f,70f,0f).apply{duration=350;interpolator=DecelerateInterpolator()};SubtitleEffect.SLIDE_DOWN->TranslateAnimation(0f,0f,-70f,0f).apply{duration=350;interpolator=DecelerateInterpolator()};SubtitleEffect.SLIDE_LEFT->TranslateAnimation(100f,0f,0f,0f).apply{duration=350};SubtitleEffect.SLIDE_RIGHT->TranslateAnimation(-100f,0f,0f,0f).apply{duration=350};SubtitleEffect.BOUNCE->TranslateAnimation(0f,0f,-35f,0f).apply{duration=450;interpolator=BounceInterpolator()};SubtitleEffect.ROTATE->RotateAnimation(-12f,0f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f).apply{duration=350};SubtitleEffect.SHAKE->TranslateAnimation(-14f,14f,0f,0f).apply{duration=350;repeatCount=1;repeatMode=Animation.REVERSE;interpolator=CycleInterpolator(3f)};SubtitleEffect.FLASH->AlphaAnimation(.15f,1f).apply{duration=260;repeatCount=1;repeatMode=Animation.REVERSE};SubtitleEffect.BLUR_IN->AlphaAnimation(0f,1f).apply{duration=380;interpolator=DecelerateInterpolator()};SubtitleEffect.WAVE->RotateAnimation(-8f,8f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,0f).apply{duration=600;repeatCount=1;repeatMode=Animation.REVERSE};SubtitleEffect.ELASTIC->ScaleAnimation(1.3f,1f,1.3f,1f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f).apply{duration=340;interpolator=OvershootInterpolator(4f)};SubtitleEffect.NEON_GLOW->AlphaAnimation(.55f,1f).apply{duration=780;repeatCount=1;repeatMode=Animation.REVERSE};SubtitleEffect.TYPEWRITER->AlphaAnimation(0f,1f).apply{duration=600};SubtitleEffect.ZOOM_OUT->animSet(320,ScaleAnimation(2.2f,1f,2.2f,1f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f),AlphaAnimation(0f,1f));SubtitleEffect.SPIN_IN->animSet(450,RotateAnimation(-360f,0f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f),ScaleAnimation(.3f,1f,.3f,1f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f));SubtitleEffect.FLIP->ScaleAnimation(1f,1f,0f,1f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f).apply{duration=350;interpolator=DecelerateInterpolator()};SubtitleEffect.WIPE_RIGHT->ScaleAnimation(0f,1f,1f,1f,Animation.RELATIVE_TO_SELF,1f,Animation.RELATIVE_TO_SELF,.5f).apply{duration=420};SubtitleEffect.GLITCH->animSet(240,TranslateAnimation(-12f,12f,0f,0f).apply{interpolator=CycleInterpolator(4f)},AlphaAnimation(.3f,1f));SubtitleEffect.DROP_SHADOW->animSet(350,ScaleAnimation(1.15f,1f,1.15f,1f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f),AlphaAnimation(0f,1f));SubtitleEffect.HEARTBEAT->ScaleAnimation(1f,1.12f,1f,1.12f,Animation.RELATIVE_TO_SELF,.5f,Animation.RELATIVE_TO_SELF,.5f).apply{duration=200;repeatCount=3;repeatMode=Animation.REVERSE};SubtitleEffect.RAINBOW,SubtitleEffect.WORD_BY_WORD->null}
        a?.let{previewSubtitle.startAnimation(it)}
    }
    private fun currentAppTypeface():Typeface=try{FontManager.getSelectedDesignFontFile(this)?.let{FontManager.createTypeface(this,it)}?:Typeface.DEFAULT}catch(_:Exception){Typeface.DEFAULT}
    private fun prepareSelectedFontForFfmpeg(){try{val f=selectedFontFile?:FontManager.getSelectedDesignFontFile(this)?:return;selectedFontFile=f;val b=FontManager.readFontBytes(this,f);File(filesDir,"ffmpeg_fonts").apply{mkdirs()};File(filesDir,"ffmpeg_fonts/$f").writeBytes(b);fontFamilyName=FontNameReader.readFamilyName(b)?:f.substringBeforeLast('.');findViewById<TextView>(R.id.selectedFontText)?.text="فونت: ${FontManager.displayName(f)}";updatePreviewTypeface()}catch(e:Exception){Toast.makeText(this,"خطا در آماده‌سازی فونت: ${e.message}",Toast.LENGTH_LONG).show()}}
    // ---------- انتخاب یک یا چند فیلم ----------
    private fun displayNameOf(uri:Uri):String{
        try{contentResolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{c->if(c.moveToFirst()){val n=c.getString(0);if(!n.isNullOrBlank())return n}}}catch(_:Exception){}
        return uri.lastPathSegment?.substringAfterLast('/')?:"video"
    }
    private fun loadVideos(uris:List<Uri>){
        val pick=findViewById<Button>(R.id.btnPickVideo);pick.isEnabled=false
        Toast.makeText(this,"در حال آماده‌سازی ${PersianDigits.toPersian(uris.size.toString())} فیلم…",Toast.LENGTH_SHORT).show()
        Thread{
            val paths=mutableListOf<String>();val names=mutableListOf<String>();val durs=mutableListOf<Double>();var failed=0;var lastError=""
            try{File(cacheDir,"input_videos").listFiles()?.filter{System.currentTimeMillis()-it.lastModified()>6*3600*1000L}?.forEach{it.delete()}}catch(_:Exception){}
            uris.forEachIndexed{i,u->
                try{
                    val p=copyVideo(u,i)
                    val r=MediaMetadataRetriever()
                    val d=try{r.setDataSource(p);(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?:0)/1000.0}finally{r.release()}
                    paths.add(p);names.add(displayNameOf(u));durs.add(d)
                }catch(e:Exception){failed++;lastError=e.message?:""}
            }
            handler.post{
                if(isFinishing||isDestroyed)return@post
                pick.isEnabled=true
                if(paths.isEmpty()){
                    Toast.makeText(this,"بارگذاری فیلم ناموفق بود: $lastError",Toast.LENGTH_LONG).show()
                }else{
                    videoPaths.clear();videoPaths.addAll(paths);videoNames.clear();videoNames.addAll(names);videoDurations.clear();videoDurations.addAll(durs)
                    if(failed>0)Toast.makeText(this,"${PersianDigits.toPersian(failed.toString())} فیلم بارگذاری نشد",Toast.LENGTH_LONG).show()
                    previewVideo(0)
                }
            }
        }.start()
    }
    private fun previewVideo(index:Int){
        if(videoPaths.isEmpty())return
        val i=index.coerceIn(0,videoPaths.size-1)
        videoPath=videoPaths[i];videoDurationSeconds=videoDurations[i]
        findViewById<TextView>(R.id.videoPathText).text=if(videoPaths.size==1)"فیلم: ${videoNames[i]}" else "${PersianDigits.toPersian(videoPaths.size.toString())} فیلم انتخاب شد؛ پیش‌نمایش: ${videoNames[i]} (برای تغییر لمس کنید)"
        videoPreview.setVideoPath(videoPath);videoPreview.start()
    }
    private fun showVideoListDialog(){
        if(videoPaths.isEmpty()) {
            Toast.makeText(this, "ابتدا رسانه انتخاب کنید", Toast.LENGTH_SHORT).show()
            return
        }
        val labels = videoNames.mapIndexed { i, name -> "${i + 1}. $name" }.toTypedArray()
        AlertDialog.Builder(this).setTitle("ترتیب رسانه‌ها (برای جابه‌جایی، مورد را انتخاب کنید)")
            .setItems(labels) { _, which ->
                val actions = arrayOf("پیش‌نمایش", "انتقال به ابتدای صف", "انتقال یک خانه به بالا", "انتقال یک خانه به پایین", "انتقال به انتهای صف")
                AlertDialog.Builder(this).setTitle(videoNames[which]).setItems(actions) { _, action ->
                    when (action) {
                        0 -> previewVideo(which)
                        1 -> moveVideo(which, 0)
                        2 -> moveVideo(which, (which - 1).coerceAtLeast(0))
                        3 -> moveVideo(which, (which + 1).coerceAtMost(videoPaths.lastIndex))
                        4 -> moveVideo(which, videoPaths.lastIndex)
                    }
                }.setNegativeButton("انصراف", null).show()
            }.setPositiveButton("پایان", null).show()
    }

    private fun moveVideo(from: Int, to: Int) {
        if (from !in videoPaths.indices || to !in videoPaths.indices || from == to) return
        val path = videoPaths.removeAt(from)
        val name = videoNames.removeAt(from)
        val duration = videoDurations.removeAt(from)
        videoPaths.add(to, path); videoNames.add(to, name); videoDurations.add(to, duration)
        findViewById<TextView>(R.id.videoPathText).text = videoNames.joinToString(" ← ")
        Toast.makeText(this, "ترتیب صف رسانه‌ها به‌روزرسانی شد", Toast.LENGTH_SHORT).show()
        showVideoListDialog()
    }
    private fun copyVideo(uri:Uri,index:Int):String{val d=File(cacheDir,"input_videos").apply{mkdirs()};val f=File(d,"input_${System.currentTimeMillis()}_$index.mp4");contentResolver.openInputStream(uri)!!.use{ins->f.outputStream().use{out->ins.copyTo(out)}};return f.absolutePath}
    /** زیرنویس ساخته‌شده توسط «استخراج خودکار»: اگر خط‌هایی از قبل هست، می‌پرسد جایگزین شود یا اضافه. */
    private fun applyAutoSrt(path:String){
        val parsed=try{SrtSubtitleParser.parse(File(path).readText(Charsets.UTF_8))}catch(_:Exception){emptyList()}
        if(parsed.isEmpty()){Toast.makeText(this,"فایل زیرنویس خودکار خوانده نشد",Toast.LENGTH_LONG).show();return}
        fun apply(replace:Boolean){
            if(replace)subtitleLines.clear()
            subtitleLines.addAll(parsed);subtitleLines.sortBy{it.startSeconds}
            adapter.submitList(subtitleLines.toList());lastCueIndex=-1;updatePreviewSubtitle(videoPreview.currentPosition/1000.0)
            Toast.makeText(this,"${PersianDigits.toPersian(parsed.size.toString())} خط زیرنویس افزوده شد؛ می‌توانید ویرایششان کنید",Toast.LENGTH_LONG).show()
        }
        if(subtitleLines.isEmpty()){apply(true);return}
        AlertDialog.Builder(this).setTitle("زیرنویس خودکار آماده است").setMessage("از قبل ${PersianDigits.toPersian(subtitleLines.size.toString())} خط زیرنویس دارید. چه کنم؟")
            .setPositiveButton("جایگزین شود"){_,_->apply(true)}.setNeutralButton("به آن‌ها اضافه شود"){_,_->apply(false)}.setNegativeButton("انصراف",null).show()
    }
    private fun importSrt(uri:Uri){try{val c=contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use{it.readText()}?:"";val p=SrtSubtitleParser.parse(c);if(p.isEmpty()){Toast.makeText(this,"فایل SRT قابل خواندن نیست",Toast.LENGTH_LONG).show();return};subtitleLines.clear();subtitleLines.addAll(p);adapter.submitList(subtitleLines.toList());updatePreviewSubtitle(videoPreview.currentPosition/1000.0);Toast.makeText(this,"${PersianDigits.toPersian(p.size.toString())} خط وارد شد",Toast.LENGTH_SHORT).show()}catch(e:Exception){Toast.makeText(this,"خطا در ورود SRT: ${e.message}",Toast.LENGTH_LONG).show()}}
    private fun showLineDialog(editIndex:Int?){val v=layoutInflater.inflate(R.layout.dialog_subtitle_line,null);val e=v.findViewById<EditText>(R.id.editSubtitleText);val s=v.findViewById<EditText>(R.id.editStartTime);val end=v.findViewById<EditText>(R.id.editEndTime);val kb=v.findViewById<CustomKeyboardView>(R.id.subtitleKeyboard);e.showSoftInputOnFocus=false;e.typeface=currentAppTypeface();kb.setFontTypeface(currentAppTypeface());loadKeyboard(kb,e);if(editIndex!=null){val l=subtitleLines[editIndex];e.setText(l.text);s.setText(AssSubtitleBuilder.formatForDisplay(l.startSeconds));end.setText(AssSubtitleBuilder.formatForDisplay(l.endSeconds))};AlertDialog.Builder(this).setTitle(if(editIndex==null)"خط زیرنویس جدید" else "ویرایش خط زیرنویس").setView(v).setPositiveButton("ذخیره"){_,_->val text=e.text.toString().trim();val st=AssSubtitleBuilder.parseTimeInput(s.text.toString().replace('۰','0').replace('۱','1').replace('۲','2').replace('۳','3').replace('۴','4').replace('۵','5').replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9'));val en=AssSubtitleBuilder.parseTimeInput(end.text.toString().replace('۰','0').replace('۱','1').replace('۲','2').replace('۳','3').replace('۴','4').replace('۵','5').replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9'));if(text.isEmpty()||st==null||en==null||en<=st){Toast.makeText(this,"متن و زمان معتبر وارد کنید",Toast.LENGTH_SHORT).show();return@setPositiveButton};if(editIndex!=null)subtitleLines[editIndex]=SubtitleLine(text,st,en)else subtitleLines.add(SubtitleLine(text,st,en));subtitleLines.sortBy{it.startSeconds};adapter.submitList(subtitleLines.toList());updatePreviewSubtitle(videoPreview.currentPosition/1000.0)}.setNegativeButton("انصراف",null).show()}
    private fun loadKeyboard(kb:CustomKeyboardView,target:EditText){val f=FontManager.getSelectedDesignFontFile(this)?:return;Thread{val scripts=try{UnicodeScripts.buildScripts(FontUnicodeReader.getSupportedCodePoints(FontManager.readFontBytes(this,f)))}catch(_:Exception){emptyList()};handler.post{kb.setScripts(scripts);kb.listener=object:CustomKeyboardView.KeyboardListener{override fun onCharacter(t:String){val a=target.selectionStart.coerceAtLeast(0);val b=target.selectionEnd.coerceAtLeast(0);target.text.replace(minOf(a,b),maxOf(a,b),t);target.setSelection((minOf(a,b)+t.length).coerceAtMost(target.length()))};override fun onBackspace(){val a=target.selectionStart;val b=target.selectionEnd;if(a!=b)target.text.delete(minOf(a,b),maxOf(a,b))else if(a>0){val s=BookPahlavi.deleteStart(target.text,a);target.text.delete(if(s>=0)s else Character.offsetByCodePoints(target.text,a,-1),a)}};override fun onEnter(){target.text.insert(target.selectionStart.coerceAtLeast(0),"\n")};override fun onScriptChanged(n:String,i:Int,t:Int){}}}}.start()}
    private fun showStyleDialog(){val v=layoutInflater.inflate(R.layout.dialog_subtitle_style,null);val size=v.findViewById<SeekBar>(R.id.subtitleSizeSeek);val sizeLabel=v.findViewById<TextView>(R.id.subtitleSizeLabel);val pos=v.findViewById<Spinner>(R.id.subtitlePositionSpinner);val color=v.findViewById<Button>(R.id.subtitleColorButton);size.progress=(style.fontSizeSp-12).coerceIn(0,84);sizeLabel.text="اندازه: ${PersianDigits.toPersian(style.fontSizeSp.toString())}sp";size.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{override fun onProgressChanged(b:SeekBar,p:Int,f:Boolean){style.fontSizeSp=p+12;sizeLabel.text="اندازه: ${PersianDigits.toPersian(style.fontSizeSp.toString())}sp";applyPreviewStyle()};override fun onStartTrackingTouch(b:SeekBar){};override fun onStopTrackingTouch(b:SeekBar){}});val positions=SubtitlePosition.values();pos.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_item,positions.map{it.displayName});pos.setSelection(positions.indexOf(style.position));pos.setOnItemSelectedListener(object:AdapterView.OnItemSelectedListener{override fun onItemSelected(p:AdapterView<*>?,v:View?,i:Int,id:Long){style.position=positions[i];applyPreviewPosition()};override fun onNothingSelected(p:AdapterView<*>?) {}});color.setBackgroundColor(style.textColor);color.setOnClickListener{showColorDialog{style.textColor=it;color.setBackgroundColor(it);applyPreviewStyle()}};v.findViewById<Button>(R.id.subtitlePresetSave).setOnClickListener{promptSavePreset()};v.findViewById<Button>(R.id.subtitlePresetLoad).setOnClickListener{showPresetsDialog{p->style.fontSizeSp=p.fontSizeSp;style.textColor=p.textColor;style.position=p.position;style.effect=p.effect;selectedEffect=p.effect;size.progress=(p.fontSizeSp-12).coerceIn(0,84);pos.setSelection(positions.indexOf(p.position));color.setBackgroundColor(p.textColor);findViewById<Spinner>(R.id.spinnerEffect).setSelection(SubtitleEffect.values().indexOf(p.effect));applyPreviewStyle();applyPreviewPosition();lastCueIndex=-1;updatePreviewSubtitle(videoPreview.currentPosition/1000.0)}};val second=v.findViewById<Spinner>(R.id.subtitleSecondScriptSpinner);val secondScripts=AncientScript.values();second.adapter=ArrayAdapter(this,android.R.layout.simple_spinner_item,listOf("بدون خط دوم")+secondScripts.map{it.title});second.setSelection(if(style.secondScript==null)0 else secondScripts.indexOf(style.secondScript)+1);second.onItemSelectedListener=object:AdapterView.OnItemSelectedListener{override fun onItemSelected(p:AdapterView<*>?,vw:View?,i:Int,id:Long){style.secondScript=if(i==0)null else secondScripts[i-1];lastCueIndex=-1;updatePreviewSubtitle(videoPreview.currentPosition/1000.0)};override fun onNothingSelected(p:AdapterView<*>?){}};AlertDialog.Builder(this).setTitle("تنظیمات زیرنویس").setView(v).setPositiveButton("تأیید",null).setNegativeButton("انصراف",null).show()}
    private fun showColorDialog(onColor:(Int)->Unit){val names=listOf("سفید" to Color.WHITE,"زرد" to Color.YELLOW,"قرمز" to Color.RED,"سبز" to Color.GREEN,"آبی" to Color.CYAN,"نارنجی" to Color.rgb(255,165,0),"صورتی" to Color.MAGENTA);val input=EditText(this).apply{hint="#FFFFFF";setSingleLine(true);setText("#${Integer.toHexString(style.textColor and 0xFFFFFF).uppercase(Locale.US).padStart(6,'0')}")};val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(20,20,20,20)};box.addView(input);AlertDialog.Builder(this).setTitle("رنگ زیرنویس").setView(box).setItems(names.map{it.first}.toTypedArray()){_,which->onColor(names[which].second)}.setPositiveButton("اعمال کد رنگ"){_,_->try{onColor(Color.parseColor(input.text.toString().trim()))}catch(_:Exception){Toast.makeText(this,"کد رنگ معتبر نیست",Toast.LENGTH_SHORT).show()}}.setNegativeButton("انصراف",null).show()}
    private fun startBurning(background:Boolean){if(videoPaths.isEmpty()){Toast.makeText(this,"ابتدا فیلم انتخاب کنید",Toast.LENGTH_SHORT).show();return};if(subtitleLines.isEmpty()){Toast.makeText(this,"حداقل یک خط زیرنویس اضافه کنید",Toast.LENGTH_SHORT).show();return};try{prepareSelectedFontForFfmpeg();val ass=File(cacheDir,"subtitle_${System.currentTimeMillis()}.ass");AssSubtitleBuilder.writeToFile(AssSubtitleBuilder.build(subtitleLines,fontFamilyName,style,ancientFamilyIfNeeded()),ass);val outDir=(getExternalFilesDir("subtitled_videos")?:filesDir).apply{mkdirs()};val stamp=SimpleDateFormat("yyyyMMdd_HHmmss",Locale.US).format(Date());val outs=videoPaths.indices.map{k->File(outDir,"video_subtitled_$stamp"+(if(videoPaths.size>1)"_${k+1}" else "")+".mp4").absolutePath};val filter=buildFilter(ass);val i=Intent(this,SubtitleProcessingService::class.java).apply{action=SubtitleProcessingService.ACTION_START;putStringArrayListExtra(SubtitleProcessingService.EXTRA_INPUTS,ArrayList(videoPaths));putStringArrayListExtra(SubtitleProcessingService.EXTRA_OUTPUTS,ArrayList(outs));putExtra(SubtitleProcessingService.EXTRA_DURATIONS,videoDurations.toDoubleArray());putExtra(SubtitleProcessingService.EXTRA_ASS,ass.absolutePath);putExtra(SubtitleProcessingService.EXTRA_FILTER,filter);putExtra(SubtitleProcessingService.EXTRA_REMOVE_AUDIO,removeOriginalAudio)};ContextCompat.startForegroundService(this,i);setProcessingUiState(true);if(background){Toast.makeText(this,"پردازش در پس‌زمینه ادامه پیدا می‌کند",Toast.LENGTH_SHORT).show();moveTaskToBack(true)}}catch(e:Exception){Toast.makeText(this,"خطا: ${e.message}",Toast.LENGTH_LONG).show()}}
    private fun buildFilter(ass:File):String{
        val filters = mutableListOf<String>()
        val effect = when (selectedVideoEffect) {
            "سیاه‌وسفید", "خاکستری" -> "hue=s=0"
            "سپیا", "قدیمی" -> "colorchannelmixer=.393:.769:.189:0:.349:.686:.168:0:.272:.534:.131"
            "روشن", "افزایش روشنایی" -> "eq=brightness=0.08"
            "تیره" -> "eq=brightness=-0.08"
            "کنتراست بالا", "افزایش کنتراست", "کنتراست سینمایی" -> "eq=contrast=1.25:saturation=1.1"
            "اشباع رنگ بالا", "رنگی" -> "eq=saturation=1.5"
            "رنگ ملایم", "کاهش اشباع" -> "eq=saturation=0.65"
            "گرم", "تون قرمز" -> "colorbalance=rs=.12:gs=.02"
            "سرد", "تون آبی" -> "colorbalance=bs=.12:rs=-.04"
            "تون سبز" -> "colorbalance=gs=.12"
            "تون بنفش" -> "colorbalance=rs=.08:bs=.08"
            "آینه افقی" -> "hflip"
            "چرخش ۹۰ درجه" -> "transpose=1"
            "شارپ" -> "unsharp=5:5:0.8:3:3:0.4"
            "محو ملایم", "نرم" -> "gblur=sigma=1"
            "وینیت" -> "vignette"
            "نورانی" -> "eq=gamma=1.15:saturation=1.2"
            "نویز فیلم" -> "noise=alls=8:allf=t"
            "روشنایی سینمایی" -> "eq=contrast=1.15:brightness=0.02:saturation=0.9"
            else -> ""
        }
        if (effect.isNotBlank()) filters.add(effect)
        filters.add("ass=${escapePath(ass.absolutePath)}:fontsdir=${escapePath(File(filesDir,"ffmpeg_fonts").absolutePath)}")
        when(selectedQuality) {
            "480p" -> filters.add("scale=w=854:h=480:force_original_aspect_ratio=decrease,pad=854:480:(ow-iw)/2:(oh-ih)/2")
            "720p" -> filters.add("scale=w=1280:h=720:force_original_aspect_ratio=decrease,pad=1280:720:(ow-iw)/2:(oh-ih)/2")
            "1080p" -> filters.add("scale=w=1920:h=1080:force_original_aspect_ratio=decrease,pad=1920:1080:(ow-iw)/2:(oh-ih)/2")
        }
        return filters.joinToString(",")
    }
    private fun escapePath(p:String)=p.replace("\\","\\\\").replace(":","\\:")
    private fun setProcessingUiState(p:Boolean){findViewById<ProgressBar>(R.id.burnProgressBar).visibility=if(p)View.VISIBLE else View.GONE;findViewById<TextView>(R.id.burnStatusText).visibility=if(p)View.VISIBLE else View.GONE;findViewById<Button>(R.id.btnCancelProcessing).visibility=if(p)View.VISIBLE else View.GONE;findViewById<Button>(R.id.btnBackgroundProcess).isEnabled=!p;findViewById<Button>(R.id.btnStartBurn).isEnabled=!p}
    private fun promptSavePreset(){val e=EditText(this);e.hint="نام پریست";e.textDirection=View.TEXT_DIRECTION_RTL;AlertDialog.Builder(this).setTitle("ذخیره به‌عنوان پریست").setView(e).setPositiveButton("ذخیره"){_,_->val n=e.text.toString().trim().take(40);if(n.isEmpty()){Toast.makeText(this,"نام پریست را بنویسید",Toast.LENGTH_SHORT).show()}else{SubtitlePresetStore.save(this,SubtitlePreset(n,style.fontSizeSp,style.textColor,style.position,style.effect));Toast.makeText(this,"پریست «$n» ذخیره شد",Toast.LENGTH_SHORT).show()}}.setNegativeButton("انصراف",null).show()}
    private fun showPresetsDialog(onApply:(SubtitlePreset)->Unit){val list=SubtitlePresetStore.list(this);if(list.isEmpty()){Toast.makeText(this,"هنوز پریستی ذخیره نشده است",Toast.LENGTH_SHORT).show();return};val items=list.map{"${it.name} — ${it.effect.displayName}"}.toTypedArray();AlertDialog.Builder(this).setTitle("پریست‌های ذخیره‌شده").setItems(items){_,i->onApply(list[i])}.setNeutralButton("حذف پریست"){_,_->showDeletePresetDialog()}.setNegativeButton("بستن",null).show()}
    private fun showDeletePresetDialog(){val list=SubtitlePresetStore.list(this);if(list.isEmpty())return;AlertDialog.Builder(this).setTitle("حذف کدام پریست؟").setItems(list.map{it.name}.toTypedArray()){_,i->SubtitlePresetStore.delete(this,list[i].name);Toast.makeText(this,"پریست حذف شد",Toast.LENGTH_SHORT).show()}.setNegativeButton("انصراف",null).show()}
    override fun onDestroy(){handler.removeCallbacks(ticker);previewColorAnim?.cancel();try{unregisterReceiver(receiver)}catch(_:Exception){};super.onDestroy()}

    @Deprecated("Uses the platform document picker for compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == FontManager.REQUEST_ADD_FONT && resultCode == RESULT_OK) {
            val added = data?.data?.let { FontManager.importFontFromUri(this, it) } ?: return
            selectedFontFile = added
            prepareSelectedFontForFfmpeg()
            adapter.notifyDataSetChanged()
        }
    }
}
