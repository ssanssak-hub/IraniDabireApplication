import sys, pathlib

def rd(p): return open(p,encoding='utf-8',newline='').read()
def wr(p,t): open(p,'w',encoding='utf-8',newline='').write(t)

ROOT = pathlib.Path('PersianFontKeyboard/app')
SRC = ROOT / 'src/main/java/com/example/persianfontkeyboard/dictionary'

def rw(path, pairs):
    s = rd(path)
    for old, new in pairs:
        if s.count(old) != 1:
            print("MISS/MULTI", path.name, s.count(old), repr(old[:70])); sys.exit(1)
        s = s.replace(old, new)
    wr(path, s)

# ---------------- DictionaryRemote.kt ----------------
rw(SRC / 'DictionaryRemote.kt', [
("""import android.content.Context
import com.example.persianfontkeyboard.R
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
""",
"""import android.app.Activity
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
"""),
("""    e is ApiException -> when (e.statusCode) {""",
"""    e is GetCredentialCancellationException -> AppLang.t("ورود با گوگل لغو شد.", "Google sign-in was canceled.")
    e is NoCredentialException -> AppLang.t("حساب گوگلی روی این دستگاه پیدا نشد؛ یک حساب گوگل به گوشی اضافه کنید.", "No Google account was found on this device; add a Google account to your phone.")
    e is GetCredentialException -> AppLang.t("خطای ورود با گوگل: ${e.message ?: e.type}", "Google sign-in error: ${e.message ?: e.type}")
    e is ApiException -> when (e.statusCode) {"""),
("""        runCatching { getGoogleSignInClient(context).signOut() }
        adminCache = null""",
"""        runCatching { clearGoogleCredentialState(context) }
        adminCache = null"""),
("""                if (context != null) runCatching { getGoogleSignInClient(context).signOut() }""",
"""                if (context != null) runCatching { clearGoogleCredentialState(context) }"""),
])

# replace getGoogleSignInClient() + signInWithGoogle(account) header
p = SRC / 'DictionaryRemote.kt'
s = rd(p)
a = s.index("    /** کلاینت ورود گوگل؛")
b = s.index("        val credential = GoogleAuthProvider.getCredential(idToken, null)", a)
new_block = '''    /**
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
'''
s = s[:a] + new_block + s[b:]
wr(p, s)

# ---------------- AuthActivity.kt ----------------
rw(SRC / 'AuthActivity.kt', [
("""import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
""",
"""import androidx.credentials.exceptions.GetCredentialCancellationException
"""),
("""    // ورود با گوگل (Activity Result API؛ جایگزین startActivityForResult منسوخ)
    private val googleLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            onGoogleResult(res.resultCode, res.data)
        }

""", ""),
])
p = SRC / 'AuthActivity.kt'
s = rd(p)
a = s.index("    private fun startGoogleSignIn() {")
b = s.index("    // [[ADMINMSG-BEGIN]]", a)
s = s[:a] + '''    private fun startGoogleSignIn() {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            // Credential Manager: پنل انتخاب حساب گوگل → توکن هویت → ورود به Firebase
            val r = runSafely {
                val idToken = AuthRepository.requestGoogleIdToken(this@AuthActivity)
                AuthRepository.signInWithGoogle(idToken)
            }
            busy = false
            r.onSuccess { afterLogin(AppLang.t("با حساب گوگل وارد شدید", "You signed in with a Google account")) }
                .onFailure { e ->
                    // منصرف‌شدن کاربر خطا نیست
                    if (e !is GetCredentialCancellationException) toast(friendlyError(e))
                }
        }
    }

''' + s[b:]
wr(p, s)

# ---------------- app/build.gradle ----------------
rw(ROOT / 'build.gradle', [
("""    // ورود با گوگل (Google Sign-In) و اعلان‌های همگانی (FCM)
    implementation 'com.google.android.gms:play-services-auth:21.2.0'
""",
"""    // ورود با گوگل: Credential Manager (GoogleSignIn در play-services-auth 22 حذف شده) + Firebase Auth
    implementation 'androidx.credentials:credentials:1.6.0'
    implementation 'androidx.credentials:credentials-play-services-auth:1.6.0'
    implementation 'com.google.android.libraries.identity.googleid:googleid:1.2.1'
"""),
])
print("OK")
