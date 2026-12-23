package com.example.persianfontkeyboard.dictionary

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

/**
 * امکانات 📎 و میکروفون «تالار آفلاین» برای «تالار گفتگو» (آنلاین).
 * فقط [sendText] به سرور می‌رود؛ همهٔ پیوست‌ها به [sendLocal] داده می‌شوند و روی گوشی می‌مانند.
 * باید هنگام ساخته‌شدن Activity (مقدار اولیهٔ فیلد) ساخته شود.
 */
class TalarOnlineAttachHost(
    private val act: AppCompatActivity,
    private val composerText: () -> String,
    private val sendLocal: (OfflineAttach, String) -> OfflineTalarEngine.SendResult,
    private val sendText: (String) -> OfflineTalarEngine.SendResult
) {
    private var docsCb: ((List<Uri>) -> Unit)? = null
    private var contactCb: ((String, String) -> Unit)? = null
    private var locationCb: ((Boolean) -> Unit)? = null
    private var micCb: ((Boolean) -> Unit)? = null
    private var permsCb: (() -> Unit)? = null
    private var cameraCb: ((Uri?) -> Unit)? = null
    private var cameraUri: Uri? = null
    private var cameraVideo = false
    private var shapedCb: ((File?, Int) -> Unit)? = null

    private val docs = act.registerForActivityResult(object : ActivityResultContract<Array<String>, List<Uri>>() {
        override fun createIntent(context: Context, input: Array<String>): Intent =
            Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, input)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)

        override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
            if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
            val out = ArrayList<Uri>()
            intent.data?.let { out.add(it) }
            intent.clipData?.let { cd -> for (i in 0 until cd.itemCount) cd.getItemAt(i).uri?.let { if (it !in out) out.add(it) } }
            return out
        }
    }) { uris -> val cb = docsCb; docsCb = null; cb?.invoke(uris) }

    private val contact = act.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val cb = contactCb
        contactCb = null
        val uri = if (r.resultCode == Activity.RESULT_OK) r.data?.data else null
        if (uri != null && cb != null) {
            var name = ""
            var phone = ""
            try {
                act.contentResolver.query(
                    uri,
                    arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                    null, null, null
                )?.use { c ->
                    if (c.moveToFirst()) {
                        name = c.getString(0).orEmpty()
                        phone = c.getString(1).orEmpty()
                    }
                }
            } catch (_: Exception) {
            }
            cb(name, phone)
        }
    }

    private val location = act.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        val cb = locationCb; locationCb = null; cb?.invoke(res.values.any { it })
    }
    private val mic = act.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val cb = micCb; micCb = null; cb?.invoke(ok)
    }
    private val perms = act.registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val cb = permsCb; permsCb = null; cb?.invoke()
    }
    private val photo = act.registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> cameraDone(ok) }
    private val video = act.registerForActivityResult(object : ActivityResultContract<Uri, Boolean>() {
        override fun createIntent(context: Context, input: Uri): Intent =
            Intent(MediaStore.ACTION_VIDEO_CAPTURE)
                .putExtra(MediaStore.EXTRA_OUTPUT, input)
                .putExtra(MediaStore.EXTRA_SIZE_LIMIT, OfflineTalarProtocol.MAX_FILE_BYTES - 512L * 1024)

        override fun parseResult(resultCode: Int, intent: Intent?): Boolean = resultCode == Activity.RESULT_OK
    }) { ok -> cameraDone(ok) }
    private val shaped = act.registerForActivityResult(OfflineTalarCameraActivity.Contract()) { r ->
        val cb = shapedCb; shapedCb = null; cb?.invoke(r?.first, r?.second ?: 0)
    }
    private val cameraPerm = act.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) launchCamera() else cameraDone(false)
    }

    private fun cameraDone(ok: Boolean) {
        val cb = cameraCb
        val u = cameraUri
        cameraCb = null
        cameraUri = null
        cb?.invoke(if (ok) u else null)
    }

    private fun launchCamera() {
        try {
            val dir = File(act.cacheDir, "talar_cam").apply { mkdirs() }
            val f = File(dir, (if (cameraVideo) "VID_" else "IMG_") + System.currentTimeMillis() + (if (cameraVideo) ".mp4" else ".jpg"))
            val u = FileProvider.getUriForFile(act, act.packageName + ".fileprovider", f)
            cameraUri = u
            if (cameraVideo) video.launch(u) else photo.launch(u)
        } catch (_: Throwable) {
            cameraDone(false)
        }
    }

    private fun askMic(cb: (Boolean) -> Unit) {
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) cb(true)
        else {
            micCb = cb
            mic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private val voiceSheet: OfflineTalarVoiceSheet by lazy {
        OfflineTalarVoiceSheet(
            act = act,
            askMicPerm = { cb -> askMic(cb) },
            sendVoice = { att, caption -> sendLocal(att, caption) },
            sendText = { t -> sendText(t) }
        ).also { it.canSend = { true } }
    }

    private val menu: OfflineTalarAttachMenu by lazy {
        OfflineTalarAttachMenu(
            act = act,
            pickDocs = { mimes, _, cb -> docsCb = cb; docs.launch(mimes) },
            pickContact = { cb ->
                contactCb = cb
                contact.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
            },
            askLocationPerm = { cb ->
                if (OfflineTalarMedia.hasLocationPermission(act)) cb(true)
                else {
                    locationCb = cb
                    location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }
            },
            askMicPerm = { cb -> askMic(cb) },
            composerText = composerText,
            send = sendLocal,
            askPerms = { p, cb -> permsCb = cb; perms.launch(p) },
            takeMedia = { wantsVideo, cb ->
                cameraCb = cb
                cameraVideo = wantsVideo
                if (ContextCompat.checkSelfPermission(act, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                else cameraPerm.launch(Manifest.permission.CAMERA)
            },
            openVoice = { voiceSheet.show() },
            recordShaped = { cb -> shapedCb = cb; shaped.launch(Unit) },
            canSend = { true }
        )
    }

    fun showMenu() = menu.show()
    fun showVoice() = voiceSheet.show()
}
