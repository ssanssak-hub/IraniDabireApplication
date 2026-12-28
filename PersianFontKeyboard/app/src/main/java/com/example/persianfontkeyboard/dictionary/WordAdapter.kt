package com.example.persianfontkeyboard.dictionary

import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.example.persianfontkeyboard.R
import com.example.persianfontkeyboard.TextColorManager
import com.example.persianfontkeyboard.ThemeManager
import com.example.persianfontkeyboard.handwriting.HandwritingSettings
import com.example.persianfontkeyboard.handwriting.HandwritingShape
import com.example.persianfontkeyboard.handwriting.HandwritingView
import com.example.persianfontkeyboard.glyphrender.AutoRenderView
import com.example.persianfontkeyboard.glyphrender.GlyphRenderEngine
import com.example.persianfontkeyboard.glyphrender.RenderScript
import com.example.persianfontkeyboard.AppLang

/** سه حالت نمایش: 0 = کارتی، 1 = لیستی (فشرده)، 2 = جدولی. */
class WordAdapter(
    private val glyph: Typeface,
    private val onClick: (WordEntity) -> Unit
) : RecyclerView.Adapter<WordAdapter.VH>() {

    companion object {
        const val MODE_CARD = 0
        const val MODE_LIST = 1
        const val MODE_TABLE = 2
    }

    private var items: List<WordEntity> = emptyList()
    var showEnglish = true
    var showPhonetic = true

    /** نمایش نگارش دبیرهٔ ایرانی (کلی)؛ هر واژه هم گزینهٔ خودش را دارد. */
    var showIranian = true

    /** نمایش دست‌خط واژه کنار آیکون بلندگو (کلی)؛ هر واژه هم گزینهٔ خودش (showHandwriting) را دارد. */
    var showHandwriting = true

    /** شناسهٔ واژه ← دست‌خط اسکن‌شده (برداری)؛ واژه‌های بی‌دست‌خط در نقشه نیستند. */
    private var shapes: Map<String, HandwritingShape> = emptyMap()

    /** تا دست‌خط‌ها خوانده نشده‌اند «+» نشان داده نمی‌شود. */
    private var shapesLoaded = false

    private var all: List<WordEntity> = emptyList()

    /** فقط واژه‌هایی که دست‌خط ندارند. */
    var onlyMissing = false
        set(value) {
            field = value
            applyFilter()
        }

    private fun applyFilter() {
        items = if (onlyMissing && shapesLoaded) all.filter { shapes[it.id] == null } else all
        notifyDataSetChanged()
    }

    fun setShapes(m: Map<String, HandwritingShape>) {
        shapes = m
        shapesLoaded = true
        applyFilter()
    }

    /** نماد بلندگو: 🔊 = صدای واقعی (ضبط/لینک)، 🔈 = تلفظ ماشینی (موتور گفتار). */
    var showSpeaker = true
    var audio: AudioHelper? = null
    var onAudioError: (String) -> Unit = {}

    /** آیکون 💬 «ارسال نظر» کنار هر واژه؛ null = پنهان. */
    var onComment: ((WordEntity) -> Unit)? = null
    var mode = MODE_CARD

    /** شناسهٔ دیکشنری ← کلید فونت پیش‌فرض آن (از ویزارد ساخت دیکشنری). */
    var dictFonts: Map<String, String> = emptyMap()

    fun submit(list: List<WordEntity>) {
        all = list
        applyFilter()
    }

    class VH(
        val card: LinearLayout,
        val term: TextView,
        val farsi: TextView,
        val extra: TextView,
        val meta: TextView,
        val iranian: TextView,
        val speaker: TextView,
        val hw: HandwritingView,
        val comment: TextView
    ) : RecyclerView.ViewHolder(card) {
        /** رندر خودکار حروف (کنار دست‌خط)؛ فقط وقتی در تنظیمات دست‌خط روشن باشد دیده می‌شود. */
        var auto: AutoRenderView? = null
        /** «+» به‌جای دست‌خطِ نداشته؛ با اولین نیاز ساخته می‌شود. */
        var plus: TextView? = null
    }

    override fun getItemViewType(position: Int): Int = mode

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val ctx = parent.context
        com.example.persianfontkeyboard.wordgame.data.WordMarks.preload(ctx)
        val density = ctx.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val text = TextColorManager.getColor(ctx)
        val secondary = ThemeManager.themeColor(ctx, R.attr.appSecondaryText)
        val surface = ThemeManager.themeColor(ctx, R.attr.appSurface)

        fun tv(size: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(Typeface.DEFAULT_BOLD)
            textDirection = com.example.persianfontkeyboard.AppLang.textDirection
        }

        /** نگارش دبیرهٔ ایرانی: همیشه با فونت پیش‌فرض برنامه. */
        fun iranianView(size: Float) = TextView(ctx).apply {
            textSize = size
            setTextColor(text)
            typeface = glyph
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG_LTR
            visibility = View.GONE
        }

        /** دست‌خط واژه؛ کوچک و کنار آیکون بلندگو. با لمس، کادر واژه باز می‌شود (خودش لمس را نمی‌گیرد). */
        fun hwView() = HandwritingView(ctx).apply {
            useOriginalColors = HandwritingSettings.originalColors(ctx)
            visibility = View.GONE
            isClickable = false
        }

        fun autoView() = AutoRenderView(ctx).apply {
            visibility = View.GONE
            isClickable = false
        }

        fun speakerView() = TextView(ctx).apply {
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(4), dp(6), dp(4))
            visibility = View.GONE
            contentDescription = AppLang.t("پخش تلفظ", "Play pronunciation")
        }

        /** آیکون ارسال نظر برای واژه. */
        fun commentView() = TextView(ctx).apply {
            this.text = "💬"   // «this» لازم است؛ وگرنه به متغیر محلی text (رنگ، Int) اشاره می‌کند
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(dp(6), dp(4), dp(6), dp(4))
            contentDescription = AppLang.t("ارسال نظر برای این واژه", "Send a comment for this word")
        }

        val lp = RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )

        when (viewType) {
            MODE_LIST -> {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(8).toFloat() }
                    setPadding(dp(12), dp(6), dp(12), dp(6))
                    layoutParams = lp.apply { setMargins(0, dp(2), 0, dp(2)) }
                }
                val termCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val term = tv(20f, text).apply { typeface = glyph }
                val iranian = iranianView(14f)
                termCol.addView(term, LinearLayout.LayoutParams(-2, -2))
                termCol.addView(iranian, LinearLayout.LayoutParams(-2, -2))
                val farsi = tv(14f, text, true)
                val extra = tv(11.5f, secondary).apply { maxWidth = dp(120) }   // متن انگلیسی بلند ستون معنی را له نکند
                val meta = tv(10f, secondary)
                val speaker = speakerView()
                val hw = hwView()
                row.addView(termCol, LinearLayout.LayoutParams(dp(96), -2))
                row.addView(farsi, LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(extra, LinearLayout.LayoutParams(-2, -2))
                row.addView(hw, LinearLayout.LayoutParams(dp(56), dp(32)))
                val auto = autoView()
                row.addView(auto, LinearLayout.LayoutParams(dp(56), dp(32)))
                row.addView(speaker, LinearLayout.LayoutParams(-2, -2))
                val cm = commentView()
                row.addView(cm, LinearLayout.LayoutParams(-2, -2))
                return VH(row, term, farsi, extra, meta, iranian, speaker, hw, cm).also { it.auto = auto }
            }
            MODE_TABLE -> {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = lp
                }
                val speaker = speakerView().apply {
                    background = GradientDrawable().apply { setStroke(dp(1), secondary); setColor(surface) }
                }
                row.addView(speaker, LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.MATCH_PARENT))
                fun cell(t: View, weight: Float) {
                    t.setPadding(dp(4), dp(8), dp(4), dp(8))
                    t.background = GradientDrawable().apply { setStroke(dp(1), secondary); setColor(surface) }
                    row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight))
                }
                val term = tv(18f, text).apply { typeface = glyph; gravity = Gravity.CENTER }
                val iranian = iranianView(14f).apply { gravity = Gravity.CENTER }
                val hw = hwView()
                val tableAuto = autoView()
                val termCell = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    addView(term, LinearLayout.LayoutParams(-2, -2))
                    addView(iranian, LinearLayout.LayoutParams(-2, -2))
                    addView(hw, LinearLayout.LayoutParams(dp(64), dp(30)))
                    addView(tableAuto, LinearLayout.LayoutParams(dp(64), dp(30)))
                }
                val extra = tv(12f, text).apply { gravity = Gravity.CENTER }       // آوانگاری
                val farsi = tv(13f, text, true).apply { gravity = Gravity.CENTER }
                val meta = tv(12f, text).apply { gravity = Gravity.CENTER }        // انگلیسی
                cell(termCell, 1.2f); cell(extra, 1f); cell(farsi, 1.6f); cell(meta, 1.2f)
                val cm = commentView().apply {
                    background = GradientDrawable().apply { setStroke(dp(1), secondary); setColor(surface) }
                }
                row.addView(cm, LinearLayout.LayoutParams(dp(36), ViewGroup.LayoutParams.MATCH_PARENT))
                return VH(row, term, farsi, extra, meta, iranian, speaker, hw, cm).also { it.auto = tableAuto }
            }
            else -> {
                val card = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable().apply { setColor(surface); cornerRadius = dp(12).toFloat() }
                    setPadding(dp(14), dp(10), dp(14), dp(10))
                    layoutParams = lp.apply { setMargins(0, dp(4), 0, dp(4)) }
                }
                val termRow = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                val term = tv(26f, text).apply { typeface = glyph; gravity = Gravity.START }
                val speaker = speakerView().apply { textSize = 24f }
                val hw = hwView()
                termRow.addView(term, LinearLayout.LayoutParams(0, -2, 1f))
                // دست‌خط درست کنار آیکون بلندگو
                termRow.addView(hw, LinearLayout.LayoutParams(dp(96), dp(46)))
                val auto = autoView()
                termRow.addView(auto, LinearLayout.LayoutParams(dp(96), dp(46)))
                termRow.addView(speaker, LinearLayout.LayoutParams(-2, -2))
                val cm = commentView().apply { textSize = 22f }
                termRow.addView(cm, LinearLayout.LayoutParams(-2, -2))
                val iranian = iranianView(20f)
                val farsi = tv(15f, text, true)
                val extra = tv(12.5f, secondary)
                val meta = tv(11f, secondary)
                card.addView(termRow, LinearLayout.LayoutParams(-1, -2))
                card.addView(iranian, LinearLayout.LayoutParams(-1, -2))
                card.addView(farsi, LinearLayout.LayoutParams(-1, -2))
                card.addView(extra, LinearLayout.LayoutParams(-1, -2))
                card.addView(meta, LinearLayout.LayoutParams(-1, -2))
                return VH(card, term, farsi, extra, meta, iranian, speaker, hw, cm).also { it.auto = auto }
            }
        }
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val w = items[position]
        val dir = if (WordFormat.isRtl(w)) View.TEXT_DIRECTION_RTL else View.TEXT_DIRECTION_LTR
        holder.term.text = if (w.collabLocked) w.term + " 🔒" else w.term
        holder.term.textDirection = dir
        holder.term.typeface = FontResolver.forWord(holder.itemView.context, w, dictFonts[w.dictionaryId], glyph)
        holder.farsi.text = com.example.persianfontkeyboard.wordgame.ui.MarkWidgets.decorate(
            holder.itemView.context, com.example.persianfontkeyboard.wordgame.data.WordMarkSettings.SRC_DICT,
            com.example.persianfontkeyboard.wordgame.domain.WordMarkKey.of(w.script, w.term), w.farsi
        )

        val showIr = showIranian && w.showIranian && w.iranianWriting.isNotBlank()
        holder.iranian.visibility = if (showIr) View.VISIBLE else View.GONE
        if (showIr) {
            holder.iranian.text = w.iranianWriting
            holder.iranian.typeface = glyph
        }

        // دست‌خط کنار بلندگو: هم تنظیم کلی و هم گزینهٔ خودِ واژه باید روشن باشد
        val shape = shapes[w.id]
        val ctx = holder.itemView.context
        if (showHandwriting && w.showHandwriting && shape != null &&
            HandwritingSettings.enabled(ctx, HandwritingSettings.Place.LIST)
        ) {
            holder.hw.visibility = View.VISIBLE
            holder.hw.setShape(shape)
        } else {
            holder.hw.visibility = View.GONE
        }

        val needsPlus = shapesLoaded && shape == null && showHandwriting && w.showHandwriting &&
            HandwritingSettings.enabled(ctx, HandwritingSettings.Place.LIST)
        if (needsPlus) {
            val plus = holder.plus ?: TextView(ctx).apply {
                text = "+"
                textSize = 22f
                gravity = Gravity.CENTER
                setTextColor(ThemeManager.themeColor(ctx, R.attr.appAccent))
                contentDescription = AppLang.t("افزودن دست‌خط شخصی", "Add personal handwriting")
                val box = holder.hw.parent as ViewGroup
                val size = holder.hw.layoutParams
                box.addView(this, box.indexOfChild(holder.hw), LinearLayout.LayoutParams(size.width, size.height))
                holder.plus = this
            }
            plus.visibility = View.VISIBLE
            plus.setOnClickListener {
                // در حالت «بدون دست‌خط»، بعد از ذخیره واژه‌های بعدیِ همین فهرست باز می‌شوند
                val next = if (!onlyMissing) emptyList() else
                    items.dropWhile { it.id != w.id }.drop(1).take(200).map { it.id }
                ctx.startActivity(
                    Intent(ctx, AddEditWordActivity::class.java)
                        .putExtra(AddEditWordActivity.EXTRA_WORD_ID, w.id)
                        .putExtra(AddEditWordActivity.EXTRA_FOCUS_HANDWRITING, true)
                        .putStringArrayListExtra(AddEditWordActivity.EXTRA_NEXT_IDS, ArrayList(next))
                )
            }
        } else {
            holder.plus?.visibility = View.GONE
        }

        // رندر خودکار حروف (پیش‌فرض خاموش؛ تنظیمش در «تنظیمات واژه با دست‌خط»): برای همهٔ واژه‌ها، حتی بدون دست‌خط
        val av = holder.auto
        if (av != null) {
            var shown = false
            if (HandwritingSettings.autoRenderShownFor(ctx, HandwritingSettings.Place.LIST)) {
                val sc = RenderScript.forTerm(w.term, w.script)
                // همیشه با فونت پیش‌فرض اپلیکیشن (typeface = null)، برای همهٔ خط‌ها
                val rw = sc?.let { GlyphRenderEngine.render(ctx, w.term, it, null) }
                if (rw != null) {
                    av.set(rw, false)
                    shown = true
                }
            }
            av.visibility = if (shown) View.VISIBLE else View.GONE
        }

        // بلندگو: 🔊 صدای واقعی، 🔈 تلفظ ماشینی (موتور گفتار)
        val helper = audio
        val real = w.audioPath.isNotBlank() || w.audioUrl.startsWith("https://")
        val machine = w.phonetic.isNotBlank() || w.farsi.isNotBlank()
        if (helper != null && showSpeaker && (real || machine)) {
            holder.speaker.visibility = View.VISIBLE
            holder.speaker.text = if (real) "🔊" else "🔈"
            holder.speaker.alpha = if (real) 1f else 0.6f
            holder.speaker.contentDescription = if (real) AppLang.t("پخش صدای واژه", "Play the word's audio") else AppLang.t("تلفظ تقریبی با موتور گفتار", "Approximate pronunciation with the speech engine")
            holder.speaker.setOnClickListener { helper.playWord(w, onAudioError) }
        } else {
            // در حالت جدولی ستون بلندگو ثابت می‌ماند تا ستون‌ها با سرستون هم‌تراز بمانند
            holder.speaker.visibility = if (holder.itemViewType == MODE_TABLE) View.INVISIBLE else View.GONE
            holder.speaker.setOnClickListener(null)
        }

        when (holder.itemViewType) {
            MODE_LIST -> {
                holder.extra.text = if (showPhonetic) soundLine(w) else ""
            }
            MODE_TABLE -> {
                holder.extra.text = if (showPhonetic) soundLine(w) else ""
                holder.meta.text = if (showEnglish) w.english else ""
            }
            else -> {
                holder.farsi.visibility = if (w.farsi.isBlank()) View.GONE else View.VISIBLE
                val parts = ArrayList<String>()
                // آوانگاری و در کنارش واج‌نویسی (هر دو لاتین، با فونت گوشی)
                if (showPhonetic) soundLine(w).takeIf { it.isNotBlank() }?.let { parts.add(it) }
                if (showEnglish && w.english.isNotBlank()) parts.add(w.english)
                holder.extra.text = parts.joinToString("  ·  ")
                holder.extra.visibility = if (parts.isEmpty()) View.GONE else View.VISIBLE
                val meta = listOf(
                    LanguageCatalog.displayName(w.language),
                    com.example.persianfontkeyboard.ScriptNames.label(w.script),
                    PartsOfSpeech.label(w.partOfSpeech)
                )
                    .filter { it.isNotBlank() }.joinToString("  ·  ")
                holder.meta.text = meta
                holder.meta.visibility = if (meta.isEmpty()) View.GONE else View.VISIBLE
            }
        }
        val cb = onComment
        if (cb != null) {
            holder.comment.visibility = View.VISIBLE
            holder.comment.setOnClickListener { cb(w) }
        } else {
            holder.comment.visibility = if (holder.itemViewType == MODE_TABLE) View.INVISIBLE else View.GONE
            holder.comment.setOnClickListener(null)
        }
        holder.card.setOnClickListener { onClick(w) }
    }

    /** «آوانگاری · واج‌نویسی» (هرکدام که پر باشد). */
    private fun soundLine(w: WordEntity): String =
        listOf(w.phonetic, w.phonemic).filter { it.isNotBlank() }.joinToString("  ·  ")

    override fun getItemCount(): Int = items.size
}
