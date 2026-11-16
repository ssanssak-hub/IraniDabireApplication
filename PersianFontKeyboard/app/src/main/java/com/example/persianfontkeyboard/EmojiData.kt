package com.example.persianfontkeyboard

import java.util.Locale

/**
 * فهرست ایموجی‌های انتخاب‌گر (دسته‌بندی‌شده) و کلیدواژه‌های جستجو (فارسی و انگلیسی).
 * ایموجی‌هایی که فونت انتخاب‌شده (یا سیستم) برایشان گلیف ندارد، در انتخاب‌گر نشان داده نمی‌شوند.
 */
object EmojiData {

    class Category(val icon: String, val faName: String, val enName: String, val emojis: List<String>) {
        val title: String get() = AppLang.t(faName, enName)
    }

    private fun list(s: String): List<String> = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    val categories: List<Category> by lazy {
        listOf(
            Category("😀", "چهره‌ها", "Faces", list(
                "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 ☺️ 😚 😙 🥲 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 🤥 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🤧 🥵 🥶 🥴 😵 🤯 🤠 🥳 🥸 😎 🤓 🧐 😕 😟 🙁 ☹️ 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 ☠️ 💩 🤡 👹 👺 👻 👽 👾 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾 🙈 🙉 🙊"
            )),
            Category("👍", "دست و بدن", "Hands & body", list(
                "👋 🤚 🖐️ ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 🖕 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 🦾 🦵 🦶 👂 👃 🧠 🫀 🫁 🦷 👀 👁️ 👅 👄 💋 🧑 👶 🧒 👦 👧 👨 👩 🧓 👴 👵 🙍 🙎 🙅 🙆 💁 🙋 🙇 🤦 🤷 👮 💂 👷 🤴 👸 👳 🧕 🤵 👰 🤰 🤱 👼 🎅 🤶 🧙 🧚 🧛 🧜 🧝 🧞 🧟 💆 💇 🚶 🏃 💃 🕺 🧘 👨‍👩‍👧 👨‍👩‍👧‍👦 👩‍❤️‍👨 👪"
            )),
            Category("🐶", "حیوانات و طبیعت", "Animals & nature", list(
                "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦅 🦉 🦇 🐺 🐗 🐴 🦄 🐝 🐛 🦋 🐌 🐞 🐜 🦟 🕷️ 🦂 🐢 🐍 🦎 🐙 🦑 🦐 🦀 🐡 🐠 🐟 🐬 🐳 🐋 🦈 🐊 🐅 🐆 🦓 🦍 🐘 🦛 🦏 🐪 🐫 🦒 🦘 🐃 🐂 🐄 🐎 🐖 🐏 🐑 🐐 🦌 🐕 🐩 🐈 🐓 🦃 🦚 🦜 🦢 🕊️ 🐇 🦝 🦨 🦡 🐁 🐀 🐿️ 🌵 🎄 🌲 🌳 🌴 🌱 🌿 ☘️ 🍀 🎍 🍃 🍂 🍁 🍄 🌾 💐 🌷 🌹 🥀 🌺 🌸 🌼 🌻 🌞 🌝 🌛 🌜 🌚 🌕 🌖 🌗 🌘 🌑 🌙 ⭐ 🌟 ✨ ⚡ 🔥 💥 ☄️ ☀️ 🌤️ ⛅ ☁️ 🌧️ ⛈️ ❄️ ☃️ ⛄ 🌈 💧 💦 🌊"
            )),
            Category("🍎", "خوراک", "Food & drink", list(
                "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍈 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🍆 🥑 🥦 🥬 🥒 🌶️ 🌽 🥕 🧄 🧅 🥔 🍠 🥐 🥯 🍞 🥖 🧀 🥚 🍳 🥞 🧇 🥓 🥩 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🥗 🥘 🍝 🍜 🍲 🍛 🍣 🍱 🥟 🍤 🍙 🍚 🍘 🍥 🥠 🍢 🍡 🍧 🍨 🍦 🥧 🧁 🍰 🎂 🍮 🍭 🍬 🍫 🍿 🍩 🍪 🌰 🥜 🍯 🥛 🍼 ☕ 🍵 🧃 🥤 🍶 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🍾 🧊 🥄 🍴 🍽️"
            )),
            Category("⚽", "فعالیت‌ها", "Activities", list(
                "⚽ 🏀 🏈 ⚾ 🥎 🎾 🏐 🏉 🥏 🎱 🏓 🏸 🏒 🥅 ⛳ 🏹 🎣 🥊 🥋 🎽 ⛸️ 🥌 🛷 🎿 ⛷️ 🏂 🏋️ 🤼 🤸 ⛹️ 🤺 🏇 🧘 🏄 🏊 🚣 🚴 🏆 🥇 🥈 🥉 🏅 🎖️ 🎗️ 🎫 🎟️ 🎪 🎭 🎨 🎬 🎤 🎧 🎼 🎹 🥁 🎷 🎺 🎸 🎻 🎲 ♟️ 🎯 🎳 🎮 🎰 🧩"
            )),
            Category("🚗", "سفر و مکان‌ها", "Travel & places", list(
                "🚗 🚕 🚙 🚌 🚎 🏎️ 🚓 🚑 🚒 🚐 🚚 🚛 🚜 🛵 🏍️ 🚲 🛴 🚨 🚔 🚍 🚘 🚖 🚡 🚠 🚟 🚃 🚋 🚞 🚝 🚄 🚅 🚈 🚂 🚆 🚇 🚊 🚉 ✈️ 🛫 🛬 🛩️ 🚁 🛶 ⛵ 🚤 🛥️ 🛳️ ⛴️ 🚢 ⚓ ⛽ 🚧 🚦 🚥 🗺️ 🗿 🗽 🗼 🏰 🏯 🏟️ 🎡 🎢 🎠 ⛲ ⛱️ 🏖️ 🏝️ 🏜️ 🌋 ⛰️ 🏔️ 🗻 🏕️ ⛺ 🏠 🏡 🏘️ 🏢 🏣 🏥 🏦 🏨 🏪 🏫 🏬 🏭 🕌 🕍 ⛪ 🛕 🌅 🌄 🌠 🎇 🎆 🌇 🌆 🏙️ 🌃 🌌 🌉 🌁"
            )),
            Category("💡", "اشیا", "Objects", list(
                "⌚ 📱 📲 💻 ⌨️ 🖥️ 🖨️ 🖱️ 💽 💾 💿 📀 📷 📸 📹 🎥 📞 ☎️ 📟 📠 📺 📻 🎙️ ⏰ ⏳ ⌛ 📡 🔋 🔌 💡 🔦 🕯️ 🧯 💸 💵 💴 💶 💷 💰 💳 💎 ⚖️ 🔧 🔨 ⚒️ 🛠️ ⛏️ 🔩 ⚙️ 🧰 🧲 🔫 💣 🔪 🗡️ ⚔️ 🛡️ 🚬 ⚰️ 🔮 📿 💈 ⚗️ 🔭 🔬 💊 💉 🌡️ 🧹 🧺 🧻 🚽 🚿 🛁 🧼 🧽 🔑 🗝️ 🚪 🛋️ 🛏️ 🖼️ 🛍️ 🛒 🎁 🎈 🎏 🎀 🎊 🎉 🎎 🏮 ✉️ 📩 📨 📧 📦 📜 📃 📄 📊 📈 📉 📆 📅 📇 📋 📁 📂 📰 📓 📔 📒 📕 📗 📘 📙 📚 📖 🔖 🔗 📎 📐 📏 📌 📍 ✂️ 🖊️ 🖋️ ✒️ 🖌️ 🖍️ 📝 ✏️ 🔍 🔎 🔒 🔓"
            )),
            Category("❤️", "نمادها", "Symbols", list(
                "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 ☮️ ✝️ ☪️ 🕉️ ☸️ ✡️ 🔯 🕎 ☯️ ☦️ ♈ ♉ ♊ ♋ ♌ ♍ ♎ ♏ ♐ ♑ ♒ ♓ ⛎ 🔀 🔁 🔂 ▶️ ⏩ ⏭️ ⏯️ ◀️ ⏪ ⏮️ 🔼 ⏫ 🔽 ⏬ ⏸️ ⏹️ ⏺️ 🎦 🔅 🔆 📶 📳 📴 ♀️ ♂️ ⚧️ ✖️ ➕ ➖ ➗ ♾️ ‼️ ⁉️ ❓ ❔ ❕ ❗ 〰️ ™️ ©️ ®️ ✔️ ☑️ ✅ ❌ ❎ ➰ ➿ 〽️ ✳️ ✴️ ❇️ ⚠️ 🚸 🔱 ⚜️ 🔰 ♻️ 💯 🔞 📵 🚫 ⛔ 🆗 🆒 🆕 🆓 🆙 🆘 ℹ️ 🅰️ 🅱️ 🆎 🅾️ 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪ 🟤 🔺 🔻 🔸 🔹 🔶 🔷 ⬛ ⬜ 🟥 🟧 🟨 🟩 🟦 🟪 🟫 #️⃣ *️⃣ 0️⃣ 1️⃣ 2️⃣ 3️⃣ 4️⃣ 5️⃣ 6️⃣ 7️⃣ 8️⃣ 9️⃣ 🔟 💤 💢 💬 💭 🗯️ ♠️ ♣️ ♥️ ♦️ 🃏 🎴 🀄"
            )),
            Category("🏁", "پرچم‌ها", "Flags", list(
                "🇮🇷 🏁 🚩 🎌 🏴 🏳️ 🏳️‍🌈 🏴‍☠️ 🇦🇫 🇦🇿 🇦🇲 🇹🇯 🇹🇷 🇮🇶 🇸🇦 🇦🇪 🇶🇦 🇰🇼 🇴🇲 🇧🇭 🇯🇴 🇱🇧 🇸🇾 🇪🇬 🇵🇰 🇮🇳 🇧🇩 🇨🇳 🇯🇵 🇰🇷 🇷🇺 🇺🇦 🇧🇾 🇰🇿 🇺🇿 🇹🇲 🇬🇪 🇬🇧 🇮🇪 🇫🇷 🇩🇪 🇮🇹 🇪🇸 🇵🇹 🇳🇱 🇧🇪 🇨🇭 🇦🇹 🇸🇪 🇳🇴 🇩🇰 🇫🇮 🇮🇸 🇵🇱 🇨🇿 🇬🇷 🇺🇸 🇨🇦 🇲🇽 🇧🇷 🇦🇷 🇨🇱 🇨🇴 🇦🇺 🇳🇿 🇿🇦 🇳🇬 🇰🇪 🇲🇦 🇩🇿 🇹🇳 🇱🇾 🇸🇳 🇪🇹 🇹🇭 🇻🇳 🇮🇩 🇲🇾 🇸🇬 🇵🇭 🇺🇳 🇪🇺"
            ))
        )
    }

    /** کلیدواژه‌ها (فارسی و انگلیسی) برای جستجو. کلید: ایموجیِ بدون رنگ پوست. */
    private val keywords: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        fun k(e: String, words: String) { m[e] = words.lowercase(Locale.ROOT) }
        k("😀", "خنده لبخند شاد smile happy grin"); k("😂", "خنده اشک شادی لول joy laugh lol tears")
        k("🤣", "غش خنده rofl laughing"); k("😍", "عاشق قلب چشم love heart eyes")
        k("🥰", "دوست‌داشتن عشق love adore"); k("😘", "بوسه ماچ kiss"); k("😊", "لبخند خجالت blush smile")
        k("😎", "باحال عینک cool sunglasses"); k("🤔", "فکر تفکر think thinking"); k("😢", "گریه اشک غم cry sad")
        k("😭", "گریه زار sob cry"); k("😡", "عصبانی خشم angry mad"); k("😱", "ترس وحشت scream fear")
        k("😴", "خواب خسته sleep tired"); k("🤗", "بغل آغوش hug"); k("😇", "فرشته angel innocent")
        k("😉", "چشمک wink"); k("🙄", "چشم غره eyeroll"); k("🥳", "جشن تولد party celebrate")
        k("🤩", "شگفت‌زده ستاره wow star"); k("🥺", "خواهش التماس plead puppy"); k("😅", "عرق خجالت sweat nervous")
        k("🤯", "منفجر شوک mindblown shock"); k("💀", "جمجمه مرگ skull dead"); k("👻", "روح ghost")
        k("💩", "پوپ مدفوع poop"); k("🤖", "ربات robot"); k("🙈", "میمون چشم‌بسته monkey")
        k("👍", "لایک موافق عالی like thumbs up good"); k("👎", "دیسلایک مخالف dislike thumbs down")
        k("👏", "تشویق دست کف clap applause"); k("🙏", "دعا خواهش ممنون سپاس pray thanks please")
        k("🙌", "هورا دست بالا raised hands hooray"); k("🤝", "دست دادن توافق handshake deal")
        k("👋", "سلام خداحافظ wave hello bye"); k("✌️", "پیروزی صلح victory peace"); k("👌", "اوکی عالی ok perfect")
        k("💪", "قدرت عضله strong muscle power"); k("🤞", "انگشت‌ضربدر شانس luck fingers crossed")
        k("👀", "چشم نگاه eyes look"); k("🧠", "مغز brain"); k("💋", "لب بوسه lips kiss")
        k("❤️", "قلب عشق دل heart love red"); k("💔", "قلب‌شکسته broken heart"); k("💕", "قلب‌ها عشق hearts love")
        k("💯", "صد کامل hundred perfect"); k("🔥", "آتش داغ fire hot"); k("✨", "درخشش جرقه sparkles shine")
        k("⭐", "ستاره star"); k("🌟", "ستاره‌درخشان glowing star"); k("⚡", "برق صاعقه lightning bolt")
        k("🎉", "جشن تبریک party tada congrats"); k("🎂", "کیک تولد cake birthday"); k("🎁", "هدیه کادو gift present")
        k("🎈", "بادکنک balloon"); k("🏆", "جام قهرمان کاپ trophy winner"); k("🥇", "مدال طلا اول gold medal")
        k("🌹", "گل رز rose flower"); k("🌸", "شکوفه گل blossom flower"); k("🌻", "آفتابگردان sunflower")
        k("🌈", "رنگین‌کمان rainbow"); k("☀️", "آفتاب خورشید sun"); k("🌙", "ماه moon"); k("❄️", "برف سرما snow cold")
        k("🌊", "موج دریا wave sea"); k("🌍", "زمین جهان earth world"); k("🐶", "سگ dog puppy"); k("🐱", "گربه cat kitten")
        k("🦁", "شیر lion"); k("🐯", "ببر tiger"); k("🐴", "اسب horse"); k("🦄", "اسب‌تک‌شاخ unicorn"); k("🦅", "عقاب eagle")
        k("🐘", "فیل elephant"); k("🐢", "لاک‌پشت turtle"); k("🦋", "پروانه butterfly"); k("🐝", "زنبور bee")
        k("🍎", "سیب apple"); k("🍉", "هندوانه watermelon"); k("🍇", "انگور grape"); k("🍓", "توت‌فرنگی strawberry")
        k("🍕", "پیتزا pizza"); k("🍔", "همبرگر burger"); k("🍟", "سیب‌زمینی fries"); k("🍚", "برنج پلو rice")
        k("☕", "قهوه چای coffee tea"); k("🍵", "چای tea"); k("🍰", "کیک cake"); k("🍫", "شکلات chocolate")
        k("🍦", "بستنی ice cream"); k("⚽", "فوتبال football soccer"); k("🏀", "بسکتبال basketball"); k("🎮", "بازی game")
        k("🎵", "موسیقی music"); k("🎧", "هدفون headphones"); k("🎬", "فیلم movie"); k("📷", "عکس دوربین camera photo")
        k("🚗", "ماشین car"); k("✈️", "هواپیما plane flight"); k("🚀", "موشک rocket"); k("🏠", "خانه home house")
        k("🕌", "مسجد mosque"); k("🏰", "قلعه castle"); k("🗿", "مجسمه statue"); k("📱", "موبایل گوشی phone mobile")
        k("💻", "لپ‌تاپ کامپیوتر laptop computer"); k("💡", "ایده لامپ idea bulb"); k("🔑", "کلید key")
        k("🔒", "قفل lock"); k("📚", "کتاب books"); k("📖", "کتاب‌باز book open"); k("✏️", "مداد pencil"); k("📝", "یادداشت note memo")
        k("📌", "پین pin"); k("⏰", "ساعت زنگ clock alarm"); k("💰", "پول money"); k("💎", "الماس diamond")
        k("✅", "تیک درست check done"); k("❌", "ضربدر غلط cross wrong"); k("⚠️", "هشدار warning"); k("❓", "سوال question")
        k("❗", "تعجب exclamation"); k("🚫", "ممنوع prohibited"); k("🆗", "اوکی ok"); k("🆕", "جدید new")
        k("🇮🇷", "ایران پرچم iran flag"); k("🏁", "پرچم پایان finish flag"); k("🏳️‍🌈", "رنگین‌کمان‌پرچم pride rainbow flag")
        m
    }

    private val categoryByEmoji: Map<String, Category> by lazy {
        val m = HashMap<String, Category>()
        for (c in categories) for (e in c.emojis) m.putIfAbsent(e, c)
        m
    }

    /** جستجو در کلیدواژه‌ها، خودِ ایموجی و نام دسته. */
    fun search(query: String): List<String> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return emptyList()
        val out = LinkedHashSet<String>()
        for (c in categories) {
            for (e in c.emojis) {
                if (e.contains(q)) { out.add(e); continue }
                if ((keywords[e] ?: "").contains(q)) out.add(e)
            }
        }
        // نام دسته (مثلاً «پرچم»)
        for (c in categories) {
            if (c.faName.contains(q) || c.enName.lowercase(Locale.ROOT).contains(q)) out.addAll(c.emojis)
        }
        return out.toList()
    }

    fun categoryOf(emoji: String): Category? = categoryByEmoji[emoji]
}
