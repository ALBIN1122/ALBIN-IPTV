package com.albin.iptv

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks GitHub for a newer release of the app, downloads the APK and opens the Android
 * installer. Android always asks the user to confirm the install; everything else is automatic.
 */
class UpdateChecker(private val activity: AppCompatActivity) {

    companion object {
        private const val LATEST_RELEASE =
            "https://api.github.com/repos/ALBIN1122/ALBIN-IPTV/releases/latest"

        /** Check only once each time the app is started, not on every screen rotation. */
        private var checkedThisLaunch = false
    }

    private class Release(val versionCode: Long, val versionName: String, val apkUrl: String)

    private var downloadJob: Job? = null
    /** An APK waiting for the user to allow installs in Settings. */
    private var pendingApk: File? = null

    val currentVersionName: String
        get() = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "?"

    private val currentVersionCode: Long
        get() = PackageInfoCompat.getLongVersionCode(activity.packageManager.getPackageInfo(activity.packageName, 0))

    fun checkOnStart() {
        if (checkedThisLaunch) return
        checkedThisLaunch = true
        check(manual = false)
    }

    /** Called from the activity's onResume, to continue after the user allowed installs. */
    fun onResume() {
        val apk = pendingApk ?: return
        if (canInstall()) {
            pendingApk = null
            openInstaller(apk)
        }
    }

    fun check(manual: Boolean) {
        activity.lifecycleScope.launch {
            val latest = withContext(Dispatchers.IO) { runCatching { fetchLatest() }.getOrNull() }
            if (latest == null) {
                if (manual) toast(activity.getString(R.string.update_check_failed))
                return@launch
            }
            if (latest.versionCode <= currentVersionCode) {
                if (manual) toast(activity.getString(R.string.update_none, currentVersionName))
                return@launch
            }
            if (activity.isFinishing) return@launch
            AlertDialog.Builder(activity)
                .setTitle(R.string.update_title)
                .setMessage(activity.getString(R.string.update_message, latest.versionName, currentVersionName))
                .setPositiveButton(R.string.update_now) { _, _ -> download(latest) }
                .setNegativeButton(R.string.update_later, null)
                .show()
        }
    }

    private fun fetchLatest(): Release? {
        val connection = URL(LATEST_RELEASE).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        // Releases are tagged v1.0.<build number>, and the build number is the app's version code.
        val tag = json.getString("tag_name")
        val code = tag.substringAfterLast('.').toLongOrNull() ?: return null
        val assets = json.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            if (asset.getString("name").endsWith(".apk")) {
                return Release(code, tag.removePrefix("v"), asset.getString("browser_download_url"))
            }
        }
        return null
    }

    private fun download(release: Release) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_progress, null)
        val bar = view.findViewById<ProgressBar>(R.id.downloadBar)
        val text = view.findViewById<TextView>(R.id.downloadText)
        text.setText(R.string.update_downloading)

        val dialog = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.update_title))
            .setView(view)
            .setCancelable(false)
            .setNegativeButton(R.string.cancel) { _, _ -> downloadJob?.cancel() }
            .show()

        downloadJob = activity.lifecycleScope.launch {
            val apk = withContext(Dispatchers.IO) {
                runCatching {
                    downloadApk(release.apkUrl) { percent ->
                        activity.runOnUiThread {
                            bar.progress = percent
                            text.text = activity.getString(R.string.update_progress, percent)
                        }
                    }
                }.getOrNull()
            }
            dialog.dismiss()
            if (apk == null) {
                toast(activity.getString(R.string.update_download_failed))
                return@launch
            }
            install(apk)
        }
    }

    private suspend fun downloadApk(url: String, onProgress: (Int) -> Unit): File {
        // Android 7+ shares the file with the installer safely; older versions need a public folder.
        val file = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            File(activity.cacheDir, "updates/ALBIN-IPTV.apk")
        } else {
            File(activity.getExternalFilesDir(null) ?: activity.cacheDir, "ALBIN-IPTV.apk")
        }
        file.parentFile?.mkdirs()

        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 15000
        connection.readTimeout = 30000
        connection.instanceFollowRedirects = true
        val total = connection.contentLength.toLong()
        var lastPercent = -1
        connection.inputStream.use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var done = 0L
                while (true) {
                    kotlin.coroutines.coroutineContext.ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    if (total > 0) {
                        val percent = (done * 100 / total).toInt()
                        if (percent != lastPercent) { lastPercent = percent; onProgress(percent) }
                    }
                }
            }
        }
        return file
    }

    private fun canInstall(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || activity.packageManager.canRequestPackageInstalls()

    private fun install(apk: File) {
        if (canInstall()) {
            openInstaller(apk)
            return
        }
        // First update only: Android needs permission for this app to install apps.
        pendingApk = apk
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_permission_title)
            .setMessage(R.string.update_permission_message)
            .setPositiveButton(R.string.ok) { _, _ ->
                try {
                    activity.startActivity(
                        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
                    )
                } catch (_: ActivityNotFoundException) {
                    // Some TV boxes have no such screen; the installer then asks by itself.
                    pendingApk = null
                    openInstaller(apk)
                }
            }
            .setNegativeButton(R.string.cancel) { _, _ -> pendingApk = null }
            .show()
    }

    private fun openInstaller(apk: File) {
        val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", apk)
        } else {
            Uri.fromFile(apk)
        }
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            activity.startActivity(intent)
        } catch (_: Exception) {
            toast(activity.getString(R.string.update_install_failed))
        }
    }

    private fun toast(message: String) = Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
}
