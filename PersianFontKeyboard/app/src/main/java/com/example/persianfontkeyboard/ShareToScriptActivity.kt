package com.example.persianfontkeyboard

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/** «تبدیل به خط باستانی» در منوی متنِ برنامه‌های دیگر؛ فقط متن را به مبدل می‌دهد. */
class ShareToScriptActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = (intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT))?.toString()
        if (!text.isNullOrBlank()) startActivity(Intent(this, ScriptConverterActivity::class.java)
            .putExtra(ScriptConverterActivity.EXTRA_INITIAL_TEXT, text.take(5000)))
        finish()
    }
}
