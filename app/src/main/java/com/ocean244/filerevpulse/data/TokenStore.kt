package com.ocean244.filerevpulse.data

import android.content.Context
import com.ocean244.filerevpulse.BuildConfig

class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("filerev_pulse_store", Context.MODE_PRIVATE)

    fun load(): CloudCredentials = CloudCredentials(
        gdriveClientId = prefs.getString("gdrive_cid", null)?.ifBlank { BuildConfig.GDRIVE_CLIENT_ID } ?: BuildConfig.GDRIVE_CLIENT_ID,
        onedriveClientId = prefs.getString("onedrive_cid", null)?.ifBlank { BuildConfig.ONEDRIVE_CLIENT_ID } ?: BuildConfig.ONEDRIVE_CLIENT_ID,
        dropboxClientId = prefs.getString("dropbox_cid", null)?.ifBlank { BuildConfig.DROPBOX_CLIENT_ID } ?: BuildConfig.DROPBOX_CLIENT_ID,
        gdriveToken = prefs.getString("gdrive_tok", "") ?: "",
        onedriveToken = prefs.getString("onedrive_tok", "") ?: "",
        dropboxToken = prefs.getString("dropbox_tok", "") ?: ""
    )

    fun saveClientIds(gdriveCid: String, onedriveCid: String, dropboxCid: String) {
        prefs.edit()
            .putString("gdrive_cid", gdriveCid.trim())
            .putString("onedrive_cid", onedriveCid.trim())
            .putString("dropbox_cid", dropboxCid.trim())
            .apply()
    }

    fun saveToken(source: ScanSource, token: String) {
        val key = when (source) {
            ScanSource.GOOGLE_DRIVE -> "gdrive_tok"
            ScanSource.ONEDRIVE -> "onedrive_tok"
            ScanSource.DROPBOX -> "dropbox_tok"
            ScanSource.LOCAL_STORAGE -> return
        }
        prefs.edit().putString(key, token.trim()).apply()
    }
}
