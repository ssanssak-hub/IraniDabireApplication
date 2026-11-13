package com.example.persianfontkeyboard.dictionary

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.example.persianfontkeyboard.AppLang

/**
 * دریافت اعلان‌های FCM (همگانی از تاپیک all_users یا هدفمند با توکن، هر دو از کنسول Firebase).
 *
 * توجه: وقتی برنامه در پس‌زمینه است و پیام از نوع «notification» باشد، خودِ سیستم اعلان را نشان می‌دهد
 * و onMessageReceived صدا زده نمی‌شود؛ این تابع برای پیام‌های پیش‌زمینه یا پیام‌های «data» است.
 * اگر در کنسول کلید data با نام title و body بفرستید، همیشه از این مسیر و با کانال فرهنگ واژگان نمایش داده می‌شود.
 */
class PersianMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        if (AuthRepository.pushEnabled(this)) AuthRepository.subscribeToAllUsersTopic()
        if (AuthRepository.isSignedIn()) {
            // کاربر وارد نیست → توکن بعد از ورود (registerForPush) ذخیره می‌شود
            AuthRepository.registerForPushInBackground(this, force = true)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        if (!AuthRepository.pushEnabled(this)) return
        val title = message.notification?.title ?: message.data["title"] ?: AppLang.t("فرهنگ واژگان", "Dictionary")
        val body = message.notification?.body ?: message.data["body"] ?: return
        val id = message.messageId?.hashCode() ?: System.currentTimeMillis().toInt()
        DictionaryNotifications.notify(this, id, title, body)
    }
}
