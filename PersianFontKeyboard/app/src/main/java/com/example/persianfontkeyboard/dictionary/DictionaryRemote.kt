package com.example.persianfontkeyboard.dictionary

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.example.persianfontkeyboard.R
import com.google.android.gms.common.api.ApiException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.withContext
import com.example.persianfontkeyboard.AppLang

/** اجرای امن: خطا را در Result برمی‌گرداند ولی لغو coroutine را قورت نمی‌دهد. */
suspend fun <T> runSafely(block: suspend () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }

/** پیام فارسی قابل‌فهم برای خطاهای Firebase. */
fun friendlyError(e: Throwable): String = when {
    e is FirebaseNetworkException -> AppLang.t("اتصال اینترنت برقرار نیست.", "There is no internet connection.")
    e is FirebaseAuthException -> when (e.errorCode) {
        "ERROR_INVALID_EMAIL" -> AppLang.t("قالب ایمیل درست نیست.", "The email format isn't correct.")
        "ERROR_WRONG_PASSWORD", "ERROR_INVALID_CREDENTIAL" -> AppLang.t("ایمیل یا گذرواژه درست نیست.", "The email or password isn't correct.")
        "ERROR_USER_NOT_FOUND" -> AppLang.t("حسابی با این ایمیل پیدا نشد.", "No account was found with this email.")
        "ERROR_EMAIL_ALREADY_IN_USE" -> AppLang.t("این ایمیل قبلاً ثبت‌نام کرده است.", "This email has already been registered.")
        "ERROR_WEAK_PASSWORD" -> AppLang.t("گذرواژه باید دست‌کم ۶ نویسه باشد.", "The password must be at least 6 characters.")
        "ERROR_USER_MISMATCH" -> AppLang.t("حساب انتخاب‌شده با حساب فعلی یکی نیست.", "The selected account doesn't match the current one.")
        "ERROR_USER_DISABLED" -> AppLang.t("این حساب غیرفعال شده است.", "This account has been disabled.")
        "ERROR_TOO_MANY_REQUESTS" -> AppLang.t("تلاش‌های زیاد؛ کمی بعد دوباره امتحان کنید.", "Too many attempts; try again a little later.")
        "ERROR_REQUIRES_RECENT_LOGIN" -> AppLang.t("برای این کار باید دوباره وارد شوید.", "You need to sign in again for this.")
        "ERROR_ACCOUNT_EXISTS_WITH_DIFFERENT_CREDENTIAL" ->
            AppLang.t("با این ایمیل قبلاً به روش دیگری ثبت‌نام شده؛ با ایمیل و گذرواژه وارد شوید.", "This email was registered another way before; sign in with email and password.")
        else -> AppLang.t("خطای احراز هویت: ${e.errorCode}", "Authentication error: ${e.errorCode}")
    }
    e is GetCredentialCancellationException -> AppLang.t("ورود با گوگل لغو شد.", "Google sign-in was canceled.")
    e is NoCredentialException -> AppLang.t("حساب گوگلی روی این دستگاه پیدا نشد؛ یک حساب گوگل به گوشی اضافه کنید.", "No Google account was found on this device; add a Google account to your phone.")
    e is GetCredentialException -> AppLang.t("خطای ورود با گوگل: ${e.message ?: e.type}", "Google sign-in error: ${e.message ?: e.type}")
    e is ApiException -> when (e.statusCode) {
        12501 -> AppLang.t("ورود با گوگل لغو شد.", "Google sign-in was canceled.")
        10 -> AppLang.t("پیکربندی ورود با گوگل کامل نیست (اثرانگشت SHA-1 را در Firebase ثبت و google-services.json را دوباره دانلود کنید).", "Google sign-in configuration isn't complete (register the SHA-1 fingerprint in Firebase and download google-services.json again).")
        7 -> AppLang.t("اتصال اینترنت برقرار نیست.", "There is no internet connection.")
        else -> AppLang.t("خطای ورود با گوگل (کد ${e.statusCode})", "Google sign-in error (code ${e.statusCode})")
    }
    e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
        AppLang.t("دسترسی مجاز نیست. (قوانین Firestore را منتشر کرده‌اید؟)", "Access isn't allowed. (Have you published the Firestore rules?)")
    e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.FAILED_PRECONDITION ->
        AppLang.t("ایندکس Firestore ساخته نشده؛ فایل firestore.indexes.json را منتشر کنید.", "The Firestore index hasn't been built; publish the firestore.indexes.json file.")
    e is FirebaseFirestoreException && e.code == FirebaseFirestoreException.Code.UNAVAILABLE ->
        AppLang.t("سرور در دسترس نیست؛ اینترنت را بررسی کنید.", "The server isn't reachable; check the internet.")
    else -> e.message ?: AppLang.t("خطای نامشخص", "Unknown error")
}

object AuthRepository {
    private fun auth() = FirebaseAuth.getInstance()
    private fun db() = FirebaseFirestore.getInstance()

    @Volatile
    private var adminCache: Pair<String, Boolean>? = null

    @Volatile
    private var roleCache: Pair<String, String>? = null

    /** نقش کاربر در سند users (user / contributor)؛ مشارکت‌کنندهٔ مورداعتماد واژه‌هایش خودکار تأیید می‌شود. */
    suspend fun role(): String {
        val user = auth().currentUser ?: return "user"
        roleCache?.let { if (it.first == user.uid) return it.second }
        val role = try {
            db().collection("users").document(user.uid).get().await().getString("role") ?: "user"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "user"
        }
        roleCache = user.uid to role
        return role
    }

    fun currentUser() = auth().currentUser

    /** صفحهٔ ورود این را تنظیم می‌کند تا کد ۶ رقمی را از کاربر بگیرد؛ null = انصراف. */
    @Volatile
    var askCode: (suspend () -> String?)? = null

    /** ورود یا تأیید هویت؛ اگر حساب مرحلهٔ دوم (TOTP) داشته باشد، کد پرسیده می‌شود. */
    private suspend fun withSecondFactor(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: com.google.firebase.auth.FirebaseAuthMultiFactorException) {
            val totp = com.google.firebase.auth.TotpMultiFactorGenerator.FACTOR_ID
            val hint = e.resolver.hints.firstOrNull { it.factorId == totp } ?: throw e
            val code = askCode?.invoke()
                ?: throw IllegalStateException(AppLang.t("برای ورود، کد دومرحله‌ای لازم است.", "The two-step code is required."))
            e.resolver.resolveSignIn(
                com.google.firebase.auth.TotpMultiFactorGenerator.getAssertionForSignIn(hint.uid, code)
            ).await()
        }
    }
    fun isSignedIn(): Boolean = auth().currentUser != null
    fun email(): String = auth().currentUser?.email ?: ""
    fun displayName(): String =
        auth().currentUser?.displayName?.takeIf { it.isNotBlank() } ?: email()

    suspend fun register(email: String, password: String, username: String) {
        val result = auth().createUserWithEmailAndPassword(email, password).await()
        val user = result.user ?: return
        runCatching {
            user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(username).build()).await()
        }
        runCatching {
            db().collection("users").document(user.uid).set(
                hashMapOf<String, Any>(
                    "uid" to user.uid,
                    "username" to username,
                    "email" to email,
                    "role" to "user",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastLogin" to FieldValue.serverTimestamp()
                )
            ).await()
        }
    }

    suspend fun login(email: String, password: String) {
        withSecondFactor { auth().signInWithEmailAndPassword(email, password).await() }
        val uid = auth().currentUser?.uid ?: return
        adminCache = null
        roleCache = null
        enforceAccountState(null)   // حساب غیرفعال/حذف‌شده توسط ادمین نباید وارد شود
        runCatching {
            db().collection("users").document(uid)
                .set(hashMapOf<String, Any>("lastLogin" to FieldValue.serverTimestamp()), SetOptions.merge())
                .await()
        }
    }

    /**
     * خروج کامل: پاک‌کردن توکن FCM از سند کاربر (تا وقتی هنوز وارد است)، لغو اشتراک تاپیک،
     * خروج از Firebase و از حساب گوگل (تا دفعهٔ بعد انتخاب حساب دوباره نشان داده شود).
     */
    suspend fun logout(context: Context) {
        val uid = auth().currentUser?.uid
        if (uid != null) {
            runCatching {
                withTimeoutOrNull(4_000L) {
                    db().collection("users").document(uid)
                        .update("fcmToken", FieldValue.delete()).await()
                }
            }
        }
        runCatching { FirebaseMessaging.getInstance().unsubscribeFromTopic(PUSH_TOPIC_ALL) }
        auth().signOut()
        runCatching { clearGoogleCredentialState(context) }
        adminCache = null
        roleCache = null
    }

    // ─────────────────────────────────────────────────────────────
    // ورود با گوگل
    // ─────────────────────────────────────────────────────────────

    /**
     * درخواست توکن هویت گوگل با Credential Manager (جایگزین GoogleSignIn منسوخ).
     * default_web_client_id را افزونهٔ Google Services از google-services.json می‌سازد.
     */
    suspend fun requestGoogleIdToken(activity: Activity): String {
        val option = GetSignInWithGoogleOption.Builder(activity.getString(R.string.default_web_client_id)).build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        val credential = CredentialManager.create(activity).getCredential(activity, request).credential
        if (credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            return GoogleIdTokenCredential.createFrom(credential.data).idToken
        }
        throw IllegalStateException(AppLang.t("توکن گوگل دریافت نشد؛ دوباره امتحان کنید.", "The Google token wasn't received; try again."))
    }

    /** پاک‌کردن وضعیت ورود گوگل هنگام خروج (جایگزین GoogleSignInClient.signOut). */
    suspend fun clearGoogleCredentialState(context: Context) {
        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    }

    /** ورود به Firebase با توکن هویت گوگل؛ اگر سند users/{uid} نبود، می‌سازد. */
    suspend fun signInWithGoogle(idToken: String): FirebaseUser {
        val credential = GoogleAuthProvider.getCredential(idToken, null)
        withSecondFactor { auth().signInWithCredential(credential).await() }
        val user = auth().currentUser ?: throw IllegalStateException(AppLang.t("ورود با گوگل ناموفق بود.", "Google sign-in failed."))
        adminCache = null
        roleCache = null
        enforceAccountState(null)   // قبل از ensureUserDoc تا سند حذف‌شده دوباره ساخته نشود
        ensureUserDoc(user)
        return user
    }

    /** اگر سند کاربر نیست با role=user می‌سازد، وگرنه فقط lastLogin را به‌روز می‌کند. */
    private suspend fun ensureUserDoc(user: FirebaseUser) {
        runCatching {
            val ref = db().collection("users").document(user.uid)
            val exists = withTimeoutOrNull(10_000L) { ref.get().await().exists() }
            if (exists == true) {
                ref.set(hashMapOf<String, Any>("lastLogin" to FieldValue.serverTimestamp()), SetOptions.merge()).await()
            } else if (exists == false) {
                val name = user.displayName?.takeIf { it.isNotBlank() }
                    ?: user.email?.substringBefore('@').orEmpty()
                ref.set(
                    hashMapOf<String, Any>(
                        "uid" to user.uid,
                        "username" to name,
                        "email" to (user.email ?: ""),
                        "role" to "user",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "lastLogin" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // FCM: توکن دستگاه و تاپیک همگانی
    // ─────────────────────────────────────────────────────────────
    const val PUSH_TOPIC_ALL = "all_users"
    private const val PUSH_PREF_ENABLED = "push_all_enabled"
    private const val PUSH_PREF_LAST_SYNC = "push_last_sync"
    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** کاربر اعلان‌های همگانی را می‌خواهد؟ (پیش‌فرض بله) */
    fun pushEnabled(context: Context): Boolean =
        DictionaryNotifications.prefs(context).getBoolean(PUSH_PREF_ENABLED, true)

    fun setPushEnabled(context: Context, on: Boolean) {
        DictionaryNotifications.prefs(context).edit().putBoolean(PUSH_PREF_ENABLED, on).apply()
        if (on) subscribeToAllUsersTopic() else unsubscribeFromAllUsersTopic()
    }

    /** ذخیرهٔ توکن FCM در users/{uid}.fcmToken (برای ارسال هدفمند از کنسول Firebase). */
    suspend fun saveFcmToken(token: String) {
        val uid = auth().currentUser?.uid ?: return
        withTimeoutOrNull(10_000L) {
            db().collection("users").document(uid).set(
                hashMapOf<String, Any>(
                    "fcmToken" to token,
                    "fcmUpdatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        }
    }

    fun subscribeToAllUsersTopic() {
        FirebaseMessaging.getInstance().subscribeToTopic(PUSH_TOPIC_ALL)
    }

    fun unsubscribeFromAllUsersTopic() {
        FirebaseMessaging.getInstance().unsubscribeFromTopic(PUSH_TOPIC_ALL)
    }

    /** گرفتن توکن، ذخیره در سند کاربر و (اگر کاربر نخواسته خاموش باشد) اشتراک تاپیک. */
    suspend fun registerForPush(context: Context) {
        val token = FirebaseMessaging.getInstance().token.await()
        saveFcmToken(token)
        if (pushEnabled(context)) subscribeToAllUsersTopic()
    }

    /**
     * همان registerForPush ولی در پس‌زمینه و بدون وابستگی به عمر صفحه؛ خطا قورت داده می‌شود.
     * بدون force حداکثر روزی یک‌بار اجرا می‌شود (برای کاربرانی که از قبل وارد بوده‌اند).
     */
    fun registerForPushInBackground(context: Context, force: Boolean = false) {
        if (!isSignedIn()) return
        val app = context.applicationContext
        val p = DictionaryNotifications.prefs(app)
        val now = System.currentTimeMillis()
        if (!force && now - p.getLong(PUSH_PREF_LAST_SYNC, 0L) < 24L * 3600_000L) return
        bgScope.launch {
            runSafely { registerForPush(app) }.onSuccess {
                p.edit().putLong(PUSH_PREF_LAST_SYNC, System.currentTimeMillis()).apply()
            }
        }
    }

    // ─────────────────────────────────────────────────────────────
    // ایمیل‌ها: بازیابی رمز و تأیید ایمیل (از طریق سرور Vercel)
    // ─────────────────────────────────────────────────────────────

    /**
     * ارسال ایمیل بازیابی رمز از طریق سرور اختصاصی Vercel (از دامنه ssanssak.ir).
     * در صورت خطای سرور، به Firebase پیش‌فرض برمی‌گردد تا کاربر بدون جواب نماند.
     */
    suspend fun resetPassword(email: String) {
        try {
            EmailServer.sendResetEmail(email)
        } catch (e: Exception) {
            runCatching { auth().sendPasswordResetEmail(email).await() }
                .onFailure { throw e }
        }
    }

    /**
     * ارسال ایمیل تأیید آدرس ایمیل از طریق سرور اختصاصی Vercel.
     * (جایگزین user.sendEmailVerification() پیش‌فرض Firebase)
     */
    suspend fun sendEmailVerification() {
        val user = auth().currentUser
            ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val email = user.email
            ?: throw IllegalStateException(AppLang.t("ایمیلی ثبت نشده است.", "No email is registered."))
        try {
            EmailServer.sendVerifyEmail(email, user.getIdToken(false).await().token.orEmpty())
        } catch (e: Exception) {
            runCatching { user.sendEmailVerification().await() }
                .onFailure { throw e }
        }
    }

    /**
    * ارسال اعلان همگانی از سرور Vercel (Firebase Admin SDK + FCM).
    * فقط ادمین می‌تونه صدا بزنه (API Key محافظت می‌کنه).
    */
    suspend fun sendBroadcastNotification(title: String, body: String): Boolean =
        withContext(Dispatchers.IO) {
            val idToken = auth().currentUser?.getIdToken(false)?.await()?.token
                ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
            val url = java.net.URL("https://dabire-email-server.vercel.app/api/send-notification")
            val conn = (url.openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $idToken")
            }
            try {
                val json = org.json.JSONObject()
                    .put("title", title)
                    .put("body", body)
                    .toString()
                conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }

                val code = conn.responseCode
                if (code in 200..299) return@withContext true

                val err = (conn.errorStream ?: conn.inputStream)
                    ?.bufferedReader()?.use { it.readText() }
                val msg = try {
                    org.json.JSONObject(err ?: "").optString("error").ifBlank { AppLang.t("خطای سرور (کد $code)", "Server error (code $code)") }
                } catch (_: Exception) {
                    AppLang.t("خطای سرور (کد $code)", "Server error (code $code)")
                }
                throw IllegalStateException(msg)
            } finally {
                conn.disconnect()
            }
        }

        
    /** ادمین بودن = وجود سند admins/{uid} (با کنسول Firebase ساخته می‌شود؛ نیازی به Cloud Function نیست). */
    suspend fun isAdmin(): Boolean {
        val user = auth().currentUser ?: return false
        adminCache?.let { if (it.first == user.uid) return it.second }
        val admin = try {
            db().collection("admins").document(user.uid).get().await().exists()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
        adminCache = user.uid to admin
        return admin
    }

    enum class AccountState { OK, DISABLED, DELETED }

    /**
     * وضعیت حساب فعلی طبق تصمیم ادمین. اگر سرور در دسترس نباشد، OK برمی‌گرداند
     * (کاربر به‌خاطر اینترنت ضعیف قفل نشود؛ قوانین Firestore هر حال سمت سرور را می‌گیرند).
     */
    suspend fun accountState(): AccountState {
        val user = auth().currentUser ?: return AccountState.OK
        return try {
            when {
                db().collection("deletedAccounts").document(user.uid).get().await().exists() ->
                    AccountState.DELETED
                db().collection("users").document(user.uid).get().await().getBoolean("disabled") == true ->
                    AccountState.DISABLED
                else -> AccountState.OK
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AccountState.OK
        }
    }

    /**
     * اگر ادمین حساب را غیرفعال کرده، کاربر خارج می‌شود؛ اگر حذف کرده، حساب (پشتیبان‌ها، صندوق ورودی و
     * رکورد ورود Firebase) از سمت خودِ کاربر کامل پاک می‌شود. در هر دو حالت IllegalStateException با پیام فارسی
     * پرتاب می‌شود. [context] برای خروج کامل از گوگل است و می‌تواند null باشد.
     */
    suspend fun enforceAccountState(context: Context?) {
        when (accountState()) {
            AccountState.OK -> Unit
            AccountState.DISABLED -> {
                if (context != null) logout(context) else { auth().signOut(); adminCache = null; roleCache = null }
                throw IllegalStateException(AppLang.t("این حساب توسط ادمین غیرفعال شده است. برای پیگیری با پشتیبانی تماس بگیرید.", "This account has been disabled by the admin. Contact support for follow-up."))
            }
            AccountState.DELETED -> {
                val uid = auth().currentUser?.uid
                if (uid != null) runCatching { NotificationRepository.deleteAll(uid) }
                runCatching { deleteAccount() }
                if (context != null) runCatching { clearGoogleCredentialState(context) }
                auth().signOut()
                adminCache = null
                roleCache = null
                throw IllegalStateException(AppLang.t("این حساب توسط ادمین حذف شده است.", "This account has been deleted by the admin."))
            }
        }
    }

    /** حساب با ایمیل و گذرواژه ساخته/متصل شده؟ (وگرنه فقط گوگل) */
    fun hasPassword(): Boolean =
        auth().currentUser?.providerData?.any { it.providerId == "password" } == true

    /** تأیید دوبارهٔ هویت؛ پیش از حذف حساب یا تغییر گذرواژه لازم است. */
    suspend fun reauthWithPassword(password: String) {
        val user = auth().currentUser ?: return
        val credential = com.google.firebase.auth.EmailAuthProvider.getCredential(email(), password)
        withSecondFactor { user.reauthenticate(credential).await() }
    }

    suspend fun reauthWithGoogle(activity: Activity) {
        val user = auth().currentUser ?: return
        val credential = GoogleAuthProvider.getCredential(requestGoogleIdToken(activity), null)
        withSecondFactor { user.reauthenticate(credential).await() }
    }

    suspend fun changePassword(current: String, new: String) {
        reauthWithPassword(current)
        auth().currentUser?.updatePassword(new)?.await()
    }

    /** وضعیت تازهٔ تأیید ایمیل از سرور. */
    suspend fun emailVerified(): Boolean {
        runSafely { auth().currentUser?.reload()?.await() }
        return auth().currentUser?.isEmailVerified == true
    }

    /** حذف حساب و سند کاربر (الزام فروشگاه‌ها). */
    suspend fun deleteAccount() {
        val user = auth().currentUser ?: return
        runCatching { CloudBackup.deleteAll(user.uid) }
        runCatching { ProfileRepository.deleteMine() }
        // صندوق ورودی و پیام‌های ادمین هم پاک شوند (تا داده‌ای از کاربر نماند)
        runCatching { withTimeoutOrNull(15_000L) { NotificationRepository.deleteAll(user.uid) } }
        runCatching { withTimeoutOrNull(15_000L) { AdminMessages.deleteAllMine() } }
        runCatching { db().collection("users").document(user.uid).delete().await() }
        user.delete().await()
        adminCache = null
        roleCache = null
    }
}

data class RemoteWord(val docId: String, val word: WordEntity, val contributorId: String, val target: String = "")

/** یک واژهٔ ارسال‌شدهٔ خودِ کاربر با وضعیت و دلیل رد. */
data class MineWord(
    val docId: String,
    val word: WordEntity,
    val status: String,
    val reason: String,
    val createdAt: Long,
    val target: String = ""
)

object DictionaryRemote {
    private const val WORDS = "words"

    private fun db() = FirebaseFirestore.getInstance()

    private fun strList(v: Any?): List<String> =
        (v as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()

    private fun millis(d: DocumentSnapshot, field: String): Long =
        try {
            d.getTimestamp(field)?.toDate()?.time ?: System.currentTimeMillis()
        } catch (e: Exception) {
            System.currentTimeMillis()
        }

    private fun fromDoc(d: DocumentSnapshot): WordEntity? {
        val term = d.getString("term") ?: return null
        val langText = d.getString("language") ?: ""
        return WordEntity(
            id = WordEntity.REMOTE_PREFIX + d.id,
            dictionaryId = DictionaryRepository.CACHE_ID,
            term = term,
            farsi = d.getString("farsi") ?: "",
            english = d.getString("english") ?: "",
            phonetic = d.getString("phonetic") ?: "",
            language = LanguageCatalog.find(langText)?.id ?: langText,
            script = d.getString("script") ?: "",
            partOfSpeech = d.getString("partOfSpeech") ?: "",
            etymology = d.getString("etymology") ?: "",
            notes = d.getString("notes") ?: "",
            examples = strList(d.get("examples")),
            synonyms = strList(d.get("synonyms")),
            antonyms = strList(d.get("antonyms")),
            searchTerms = strList(d.get("searchTerms")),
            tags = strList(d.get("tags")),
            audioUrl = d.getString("audioUrl") ?: "",
            imageUrl = d.getString("imageUrl") ?: "",
            iranianWriting = d.getString("iranianWriting") ?: "",
            showIranian = d.getBoolean("showIranian") ?: true,
            latinWriting = d.getString("latinWriting") ?: "",
            arabicWriting = d.getString("arabicWriting") ?: "",
            phonemic = d.getString("phonemic") ?: "",
            showHandwriting = d.getBoolean("showHandwriting") ?: true,
            sourceBook = d.getString("sourceBook") ?: "",
            sourceKey = d.getString("sourceKey") ?: "",
            sourcePage = (d.getLong("sourcePage") ?: 0L).toInt(),
            cognates = d.getString("cognates") ?: "",
            status = d.getString("status") ?: "approved",
            contributorId = d.getString("contributorId") ?: "",
            createdAt = millis(d, "createdAt"),
            updatedAt = millis(d, "updatedAt"),
            custom = CustomFieldsJson.valuesToJson(
                (d.get("custom") as? Map<*, *>)?.entries
                    ?.associate { it.key.toString() to (it.value?.toString() ?: "") } ?: emptyMap()
            )
        ).reindexed(strList(d.get("searchTerms")))
    }

    fun docIdFor(wordId: String, target: String): String =
        if (target.isBlank()) wordId else "${wordId}__$target"

    private fun toMap(w: WordEntity, status: String, uid: String, target: String = ""): HashMap<String, Any> =
        hashMapOf(
            "targetDictionaryId" to target,
            "custom" to w.customValues(),
            "term" to w.term,
            "farsi" to w.farsi,
            "english" to w.english,
            "phonetic" to w.phonetic,
            "language" to LanguageCatalog.label(w.language),
            "script" to w.script,
            "partOfSpeech" to w.partOfSpeech,
            "etymology" to w.etymology,
            "notes" to w.notes,
            "examples" to w.examples,
            "synonyms" to w.synonyms,
            "antonyms" to w.antonyms,
            "searchTerms" to w.searchTerms,
            "tags" to w.tags,
            "audioUrl" to w.audioUrl,
            "imageUrl" to w.imageUrl,
            "iranianWriting" to w.iranianWriting,
            "showIranian" to w.showIranian,
            "latinWriting" to w.latinWriting,
            "arabicWriting" to w.arabicWriting,
            "phonemic" to w.phonemic,
            "showHandwriting" to w.showHandwriting,
            "sourceBook" to w.sourceBook,
            "sourceKey" to w.sourceKey,
            "sourcePage" to w.sourcePage,
            "cognates" to w.cognates,
            "status" to status,
            "contributorId" to uid,
            "contributorHandle" to ProfileRepository.cachedHandle(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )

    /** جستجوی واژه‌های تأییدشده با whereArrayContains روی searchTerms (کوئری نرمال‌شده). */
    suspend fun searchApproved(rawQuery: String, limit: Long = 40): List<WordEntity> {
        val q = TextNormalizer.normalize(rawQuery)
        if (q.isEmpty()) return emptyList()
        val snap = db().collection(WORDS)
            .whereEqualTo("status", "approved")
            .whereArrayContains("searchTerms", q)
            .limit(limit)
            .get().await()
        // واژه‌هایی که فقط برای یک دیکشنری مشخص فرستاده شده‌اند در استخر مشترک نمایش داده نمی‌شوند.
        return snap.documents.filter { (it.getString("targetDictionaryId") ?: "").isBlank() }
            .mapNotNull { fromDoc(it) }
    }

    /** واژه‌های تأییدشدهٔ مشارکت‌کنندگان برای یک دیکشنری عمومی مشخص (هنگام دانلود/به‌روزرسانی ادغام می‌شوند). */
    suspend fun approvedForDictionary(dictId: String, limit: Long = 1000): List<WordEntity> {
        val snap = db().collection(WORDS)
            .whereEqualTo("targetDictionaryId", dictId)
            .whereEqualTo("status", "approved")
            .limit(limit).get().await()
        return snap.documents.mapNotNull { fromDoc(it) }
    }

    /** واژه‌های تأییدشدهٔ استخر مشترک برای ابزار «گزارش کیفیت» ادمین. */
    suspend fun approvedBatch(limit: Long = 500): List<RemoteWord> {
        val snap = db().collection(WORDS).whereEqualTo("status", "approved").limit(limit).get().await()
        return snap.documents.mapNotNull { d ->
            fromDoc(d)?.let {
                RemoteWord(d.id, it, d.getString("contributorId") ?: "", d.getString("targetDictionaryId") ?: "")
            }
        }
    }

    /** تغییر دسته‌جمعی چند فیلد روی چند واژه (فقط ادمین؛ قوانین Firestore بررسی می‌کنند). */
    suspend fun bulkUpdate(docIds: List<String>, fields: Map<String, Any>) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        for (chunk in docIds.chunked(400)) {
            val batch = db().batch()
            for (id in chunk) {
                batch.update(
                    db().collection(WORDS).document(id),
                    fields + mapOf<String, Any>("editedBy" to uid, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
        }
    }

    /**
     * ویرایش فیلدهای یک واژهٔ ارسال‌شده: ادمین پیش از تأیید، یا سازنده تا وقتی واژه pending است.
     * وضعیت و سازنده تغییر نمی‌کنند.
     */
    suspend fun updateWord(docId: String, w: WordEntity) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        db().collection(WORDS).document(docId).update(
            hashMapOf<String, Any>(
                "term" to w.term, "farsi" to w.farsi, "english" to w.english, "phonetic" to w.phonetic,
                "language" to LanguageCatalog.label(w.language), "script" to w.script,
                "partOfSpeech" to w.partOfSpeech, "etymology" to w.etymology, "notes" to w.notes,
                "examples" to w.examples, "synonyms" to w.synonyms, "antonyms" to w.antonyms,
                "searchTerms" to w.searchTerms, "tags" to w.tags, "custom" to w.customValues(),
                "iranianWriting" to w.iranianWriting, "showIranian" to w.showIranian,
                "latinWriting" to w.latinWriting, "arabicWriting" to w.arabicWriting,
                "phonemic" to w.phonemic, "showHandwriting" to w.showHandwriting,
                "sourceBook" to w.sourceBook, "sourceKey" to w.sourceKey,
                "sourcePage" to w.sourcePage, "cognates" to w.cognates,
                "editedBy" to uid, "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }

    /** ارسال واژه؛ کاربر عادی → pending، ادمین → approved. وضعیت نهایی را برمی‌گرداند. */
    suspend fun submitWord(w: WordEntity, admin: Boolean, target: String = ""): String {
        val user = AuthRepository.currentUser() ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val trusted = admin || AuthRepository.role() == "contributor"
        val status = if (trusted) "approved" else "pending"
        // شناسهٔ سند = شناسهٔ واژه؛ پس ارسال دوباره (از صف آفلاین) هیچ‌وقت تکراری نمی‌سازد.
        // نوشتنِ Firestore هنگام آفلاین‌بودن هرگز تمام نمی‌شود، پس با timeout قطع و به صف سپرده می‌شود.
        val ref = db().collection(WORDS).document(docIdFor(w.id, target))
        val ok = withTimeoutOrNull(12_000L) {
            ref.set(toMap(w, status, user.uid, target)).await()
            true
        }
        if (ok == null) throw IOException(AppLang.t("اتصال اینترنت ضعیف یا قطع است.", "The internet connection is weak or lost."))
        if (trusted) runCatching { Leaderboard.bump(user.uid, AuthRepository.displayName()) }
        return status
    }

    /** خطاهای نبود/ضعف اینترنت (برای قراردادن در صف ارسال). */
    fun isOffline(e: Throwable): Boolean =
        e is FirebaseNetworkException || e is IOException ||
            (e is FirebaseFirestoreException &&
                (e.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                    e.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED))

    /** واژه‌های ارسال‌شدهٔ کاربر فعلی (تازه‌ترین اول). */
    suspend fun mine(limit: Long = 100): List<MineWord> {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        val snap = db().collection(WORDS).whereEqualTo("contributorId", uid).limit(limit).get().await()
        return snap.documents.mapNotNull { d ->
            fromDoc(d)?.let {
                MineWord(
                    d.id, it, d.getString("status") ?: "pending", d.getString("rejectReason") ?: "",
                    it.createdAt, d.getString("targetDictionaryId") ?: ""
                )
            }
        }.sortedByDescending { it.createdAt }
    }

    suspend fun deleteWord(docId: String) {
        db().collection(WORDS).document(docId).delete().await()
    }

    suspend fun pending(limit: Long = 50): List<RemoteWord> {
        val snap = db().collection(WORDS).whereEqualTo("status", "pending").limit(limit).get().await()
        return snap.documents.mapNotNull { d ->
            fromDoc(d)?.let { RemoteWord(d.id, it, d.getString("contributorId") ?: "", d.getString("targetDictionaryId") ?: "") }
        }
    }

    suspend fun setStatus(docId: String, status: String, reason: String = "", contributorId: String = "") {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        db().collection(WORDS).document(docId).update(
            mapOf<String, Any>(
                "status" to status,
                "rejectReason" to reason,
                "reviewedBy" to uid,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        ).await()
        if (status == "approved" && contributorId.isNotBlank()) {
            runCatching {
                val name = db().collection("users").document(contributorId).get().await()
                    .getString("username") ?: "—"
                Leaderboard.bump(contributorId, name)
            }
        }
        // اعلان درون‌برنامه‌ای برای سازندهٔ واژه (صندوق ورودی)
        if (contributorId.isNotBlank() && contributorId != uid && (status == "approved" || status == "rejected")) {
            runCatching {
                val term = db().collection(WORDS).document(docId).get().await().getString("term").orEmpty()
                if (status == "approved") {
                    NotificationRepository.create(
                        contributorId, NotificationRepository.TYPE_WORD_REVIEW,
                        AppLang.t("واژهٔ شما تأیید شد", "Your word was approved"), AppLang.t("واژهٔ «$term» تأیید و منتشر شد.", "The word “$term” was approved and published."), docId
                    )
                } else {
                    NotificationRepository.create(
                        contributorId, NotificationRepository.TYPE_WORD_REVIEW,
                        AppLang.t("واژهٔ شما رد شد", "Your word was rejected"),
                        AppLang.t("واژهٔ «$term» رد شد.", "The word “$term” was rejected.") + if (reason.isNotBlank()) AppLang.t(" دلیل: $reason", " Reason: $reason") else "",
                        ""
                    )
                }
            }
        }
    }

    /** دریافت یک واژهٔ آنلاین با شناسهٔ سند (برای باز کردن از صندوق ورودی)؛ اگر نبود یا دسترسی نبود null. */
    suspend fun fetchById(docId: String): WordEntity? {
        val d = db().collection(WORDS).document(docId).get().await()
        return if (d.exists()) fromDoc(d) else null
    }

    suspend fun report(wordDocId: String, reason: String) {
        val uid = AuthRepository.currentUser()?.uid ?: throw IllegalStateException(AppLang.t("ابتدا وارد حساب شوید.", "First sign in."))
        db().collection("reports").add(
            hashMapOf<String, Any>(
                "wordId" to wordDocId,
                "reason" to reason,
                "reporterId" to uid,
                "createdAt" to FieldValue.serverTimestamp()
            )
        ).await()
    }
}
