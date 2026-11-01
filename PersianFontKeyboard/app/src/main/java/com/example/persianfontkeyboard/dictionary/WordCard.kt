package com.example.persianfontkeyboard.dictionary

import android.content.Context
import android.graphics.Bitmap

/**
 * کارت تصویری یک واژه برای اشتراک در شبکه‌های اجتماعی.
 * چیدمان و انتخاب فیلدها در [WordSheet] / [WordShare] است؛ این شیء فقط میانبر با تنظیمات ذخیره‌شدهٔ کاربر است.
 */
object WordCard {

    /** کارت را با آخرین انتخاب‌های کاربر (فیلدها و اندازه‌ها) می‌سازد. */
    suspend fun render(ctx: Context, w: WordEntity): Bitmap {
        val content = ShareContent.fromWord(ctx, w)
        return WordSheet.renderCard(ctx, content, ShareOptionsStore.load(ctx, ShareOptionsStore.KIND_CARD))
    }

    /** کارت را می‌سازد و پنجرهٔ اشتراک را باز می‌کند (با آخرین انتخاب‌های کاربر). */
    suspend fun share(ctx: Context, w: WordEntity) {
        val content = ShareContent.fromWord(ctx, w)
        WordShare.shareCard(ctx, content, ShareOptionsStore.load(ctx, ShareOptionsStore.KIND_CARD))
    }
}
