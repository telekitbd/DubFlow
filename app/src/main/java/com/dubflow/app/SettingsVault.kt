package com.dubflow.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File

/**
 * Keeps a copy of the API keys in shared phone storage (DubFlow/settings.json).
 * App data is wiped on uninstall, but this file is not, so after a reinstall the keys come back
 * automatically (once storage access is granted again). It is only removed when the user taps
 * "Delete all saved keys" inside the app.
 */
object SettingsVault {
    private const val DIR = "DubFlow"
    private const val NAME = "settings.json"
    private val lock = Any()

    fun hasAccess(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }

    @Suppress("DEPRECATION")
    private fun file(): File = File(File(Environment.getExternalStorageDirectory(), DIR), NAME)

    fun displayPath(): String = "$DIR/$NAME"

    fun exists(): Boolean = runCatching { file().exists() }.getOrDefault(false)

    fun read(): Map<String, String>? = synchronized(lock) {
        runCatching<Map<String, String>?> {
            val f = file()
            if (!f.exists()) return@runCatching null
            val keys = JSONObject(f.readText()).optJSONObject("keys") ?: return@runCatching null
            val out = HashMap<String, String>()
            val it = keys.keys()
            while (it.hasNext()) {
                val k = it.next()
                out[k] = keys.optString(k)
            }
            out
        }.getOrNull()
    }

    fun write(values: Map<String, String>): Boolean = synchronized(lock) {
        runCatching {
            val f = file()
            f.parentFile?.mkdirs()
            val keys = JSONObject()
            for ((k, v) in values) if (v.isNotBlank()) keys.put(k, v)
            val tmp = File(f.parentFile, "$NAME.tmp")
            tmp.writeText(JSONObject().put("app", "DubFlow").put("version", 1).put("keys", keys).toString(2))
            if (!tmp.renameTo(f)) {
                tmp.copyTo(f, true)
                tmp.delete()
            }
        }.isSuccess
    }

    fun delete() {
        synchronized(lock) { runCatching { file().delete() } }
    }
}
