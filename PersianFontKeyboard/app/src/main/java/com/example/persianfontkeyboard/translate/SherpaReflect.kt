package com.example.persianfontkeyboard.translate

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/**
 * کمک‌تابع‌های بازتاب (reflection) برای صدازدن sherpa-onnx بدون وابستگی زمان‌کامپایل به نسخه‌اش.
 *
 * چرا: پل قبلی مستقیم با سازنده‌های نام‌دار (OfflineModelConfig(tokens = ...)) کامپایل می‌شد؛ هر نسخهٔ جدید sherpa که
 * یک پارامتر را عوض یا اضافه می‌کرد، بیلد می‌شکست. اینجا همه‌چیز با نام کلاس و نام ویژگی (setter) صدا زده می‌شود:
 *  • ویژگی/کلاسِ اضافهٔ نسخهٔ جدید نادیده گرفته می‌شود و چیزی نمی‌شکند؛
 *  • اگر کلاس یا ویژگی‌ای که لازم داریم حذف/تغییرنام شده باشد، موقع اجرا خطای روشن می‌دهد (نه شکست بیلد).
 * همهٔ کلاس‌های پیکربندی Kotlin در sherpa پارامتر پیش‌فرض دارند، پس سازندهٔ بدون‌آرگومان دارند و ویژگی‌هایشان var است.
 */
internal object Sh {
    private const val PKG = "com.k2fsa.sherpa.onnx."

    fun cls(simple: String): Class<*> = try {
        Class.forName(PKG + simple)
    } catch (e: ClassNotFoundException) {
        throw IllegalStateException(
            "این نسخهٔ sherpa-onnx کلاس $simple را ندارد. / This sherpa-onnx version has no class $simple.", e
        )
    }

    private fun accepts(p: Class<*>, v: Any?): Boolean = when {
        v == null -> !p.isPrimitive
        p.isPrimitive -> when (p) {
            Int::class.javaPrimitiveType -> v is Int
            Long::class.javaPrimitiveType -> v is Long
            Float::class.javaPrimitiveType -> v is Float
            Double::class.javaPrimitiveType -> v is Double
            Boolean::class.javaPrimitiveType -> v is Boolean
            else -> false
        }
        else -> p.isInstance(v)
    }

    private fun invoke(m: Method, o: Any, vararg a: Any?): Any? = try {
        m.invoke(o, *a)
    } catch (e: InvocationTargetException) {
        throw e.targetException ?: e
    }

    /** ویژگی var را با setter مقدار می‌دهد؛ اگر در این نسخه نبود خطای روشن می‌دهد. */
    fun set(o: Any, prop: String, v: Any) {
        val name = "set" + prop.replaceFirstChar { it.uppercaseChar() }
        val m = o.javaClass.methods.firstOrNull {
            it.name == name && it.parameterTypes.size == 1 && accepts(it.parameterTypes[0], v)
        } ?: throw IllegalStateException(
            "API نسخهٔ sherpa-onnx عوض شده: ${o.javaClass.simpleName}.$prop / sherpa-onnx API changed: ${o.javaClass.simpleName}.$prop"
        )
        invoke(m, o, v)
    }

    /** مثل [set] ولی اگر ویژگی نبود بی‌صدا رد می‌شود (برای گزینه‌های اختیاری). */
    fun trySet(o: Any, prop: String, v: Any) {
        try {
            set(o, prop, v)
        } catch (_: IllegalStateException) {
        }
    }

    /** نمونه‌ای از کلاس پیکربندی با سازندهٔ بدون‌آرگومان می‌سازد و ویژگی‌ها را مقدار می‌دهد. */
    fun make(simple: String, vararg props: Pair<String, Any>): Any {
        val o = cls(simple).getDeclaredConstructor().newInstance()
        for ((k, v) in props) set(o, k, v)
        return o
    }

    /** سازندهٔ (config) یا (assetManager, config) را پیدا و صدا می‌زند. */
    fun construct(simple: String, cfg: Any): Any {
        val c = cls(simple)
        for (k in c.constructors) {
            val p = k.parameterTypes
            try {
                if (p.size == 1 && p[0].isInstance(cfg)) return k.newInstance(cfg)
                if (p.size == 2 && !p[0].isPrimitive && p[1].isInstance(cfg)) return k.newInstance(*arrayOf<Any?>(null, cfg))
            } catch (e: InvocationTargetException) {
                throw e.targetException ?: e
            }
        }
        throw IllegalStateException("سازندهٔ $simple در این نسخه فرق کرده. / Constructor of $simple changed.")
    }

    /**
     * متد را با نام صدا می‌زند. اگر متدی با همین تعداد آرگومان نبود، با آرگومان‌های کمتر امتحان می‌کند
     * (مثلاً createStream(hotwords) در یک نسخه و createStream() در نسخهٔ دیگر).
     */
    fun call(o: Any, name: String, vararg args: Any?): Any? {
        for (n in args.size downTo 0) {
            val m = o.javaClass.methods.firstOrNull { me ->
                me.name == name && me.parameterTypes.size == n &&
                    (0 until n).all { i -> accepts(me.parameterTypes[i], args[i]) }
            } ?: continue
            return invoke(m, o, *args.copyOf(n))
        }
        throw IllegalStateException("متد ${o.javaClass.simpleName}.$name پیدا نشد. / Method ${o.javaClass.simpleName}.$name not found.")
    }

    fun get(o: Any, prop: String): Any? {
        val name = "get" + prop.replaceFirstChar { it.uppercaseChar() }
        val m = o.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.isEmpty() }
            ?: throw IllegalStateException("ویژگی ${o.javaClass.simpleName}.$prop پیدا نشد. / Property ${o.javaClass.simpleName}.$prop not found.")
        return invoke(m, o)
    }
}
