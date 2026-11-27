package com.opendriftcorrect.app.data.updater

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.opendriftcorrect.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val title: String,
    val changelog: String,
    val releaseHtmlUrl: String,
    val isNewer: Boolean
)

/**
 * Checks for new GitHub releases and opens the release page in the system browser
 * using a zero-permission ACTION_VIEW intent.
 */
object AppUpdateManager {
    private const val GITHUB_OWNER = "kinou-p"
    private const val GITHUB_REPO = "android-open-mapper"
    private const val API_URL = "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases/latest"

    suspend fun checkForUpdate(context: Context, currentVersion: String): AppReleaseInfo? = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(API_URL)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/vnd.github.v3+json")
            connection.setRequestProperty("User-Agent", "OpenDriftCorrect-Android-App")
            connection.connectTimeout = 8000
            connection.readTimeout = 8000

            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                return@withContext null
            }

            val reader = BufferedReader(InputStreamReader(connection.inputStream))
            val responseText = reader.use { it.readText() }

            val json = Json.parseToJsonElement(responseText).jsonObject
            val tagName = json["tag_name"]?.jsonPrimitive?.contentOrNull ?: return@withContext null
            val remoteVersion = tagName.removePrefix("v").trim()
            val title = json["name"]?.jsonPrimitive?.contentOrNull ?: context.getString(R.string.update_fallback_title, tagName)
            val changelog = json["body"]?.jsonPrimitive?.contentOrNull ?: ""
            val htmlUrl = json["html_url"]?.jsonPrimitive?.contentOrNull
                ?: "https://github.com/$GITHUB_OWNER/$GITHUB_REPO/releases"

            val isNewer = isVersionNewer(remoteVersion, currentVersion.removePrefix("v").trim())

            AppReleaseInfo(
                tagName = tagName,
                versionName = remoteVersion,
                title = title,
                changelog = changelog,
                releaseHtmlUrl = htmlUrl,
                isNewer = isNewer
            )
        } catch (_: Exception) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    fun isVersionNewer(remote: String, current: String): Boolean {
        return try {
            val remoteParts = remote.split("-")[0].split(".").mapNotNull { it.toIntOrNull() }
            val currentParts = current.split("-")[0].split(".").mapNotNull { it.toIntOrNull() }

            val length = maxOf(remoteParts.size, currentParts.size)
            for (i in 0 until length) {
                val r = remoteParts.getOrElse(i) { 0 }
                val c = currentParts.getOrElse(i) { 0 }
                if (r > c) return true
                if (r < c) return false
            }
            false
        } catch (_: Exception) {
            remote != current
        }
    }

    fun openUpdateLink(context: Context, releaseUrl: String) {
        try {
            val uri = Uri.parse(releaseUrl)
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }
}
