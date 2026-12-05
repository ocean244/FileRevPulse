package com.ocean244.filerevpulse.data
import android.content.Context
import com.ocean244.filerevpulse.BuildConfig
class TokenStore(context: Context) {
    private val prefs = context.getSharedPreferences("filerev_pulse_store", Context.MODE_PRIVATE)
    fun load() = CloudCredentials(
        prefs.getString("gdrive_cid", null)?.ifBlank { BuildConfig.GDRIVE_CLIENT_ID } ?: BuildConfig.GDRIVE_CLIENT_ID,
        prefs.getString("onedrive_cid", null)?.ifBlank { BuildConfig.ONEDRIVE_CLIENT_ID } ?: BuildConfig.ONEDRIVE_CLIENT_ID,
        prefs.getString("dropbox_cid", null)?.ifBlank { BuildConfig.DROPBOX_CLIENT_ID } ?: BuildConfig.DROPBOX_CLIENT_ID,
        prefs.getString("gdrive_tok", "") ?: "", prefs.getString("onedrive_tok", "") ?: "", prefs.getString("dropbox_tok", "") ?: "")
    fun saveClientIds(gdriveCid: String, onedriveCid: String, dropboxCid: String) { prefs.edit().putString("gdrive_cid", gdriveCid.trim()).putString("onedrive_cid", onedriveCid.trim()).putString("dropbox_cid", dropboxCid.trim()).apply() }
    fun saveToken(source: ScanSource, token: String) {
        val key = when (source) { ScanSource.GOOGLE_DRIVE -> "gdrive_tok"; ScanSource.ONEDRIVE -> "onedrive_tok"; ScanSource.DROPBOX -> "dropbox_tok"; ScanSource.LOCAL_STORAGE -> return }
        prefs.edit().putString(key, token.trim()).apply()
    }
    data class LoginAttempt(val source: ScanSource, val verifier: String, val clientId: String)
    fun beginLogin(source: ScanSource, state: String, verifier: String, clientId: String) {
        prefs.edit().putString("oauth_source", source.name).putString("oauth_state", state).putString("oauth_verifier", verifier).putString("oauth_client_id", clientId).apply()
    }
    fun consumeLogin(uri: android.net.Uri): LoginAttempt? {
        val expected = prefs.getString("oauth_state", null)
        val savedSource = prefs.getString("oauth_source", null)
        val verifier = prefs.getString("oauth_verifier", null)
        val clientId = prefs.getString("oauth_client_id", null)
        if (uri.scheme != "filerevpulse" || uri.host != "oauth" || expected == null || uri.getQueryParameter("state") != expected) return null
        prefs.edit().remove("oauth_state").remove("oauth_source").remove("oauth_verifier").remove("oauth_client_id").apply()
        val source = ScanSource.entries.firstOrNull { it.name == savedSource && (it == ScanSource.ONEDRIVE || it == ScanSource.DROPBOX) } ?: return null
        return LoginAttempt(source, verifier ?: return null, clientId ?: return null)
    }
    fun clearToken(source: ScanSource) = saveToken(source, "")
}
