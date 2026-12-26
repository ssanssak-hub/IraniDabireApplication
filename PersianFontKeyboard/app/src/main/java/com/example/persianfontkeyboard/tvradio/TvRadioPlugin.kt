package com.example.persianfontkeyboard.tvradio

import android.content.Context

/** تنها راه صدا زدن ماژول از داخل برنامه؛ پیاده‌سازی: TvrEntry در tvradio-module. */
interface TvRadioPlugin {
    /** با هر اجرای برنامه و بلافاصله پس از نصب: زمان‌بندی‌ها و ویجت. */
    fun onStart(context: Context)
    /** پیش از حذف ماژول: توقف سرویس و لغو کارهای زمان‌بندی‌شده. */
    fun onRemove(context: Context)
    /** به‌روزرسانی روزانهٔ لینک کانال‌ها. */
    fun runLinkUpdate(context: Context, isStopped: () -> Boolean)
    /** یادآور برنامهٔ تلویزیون/رادیو. */
    fun runReminder(context: Context, id: String)
}
