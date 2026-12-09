package com.sourcvpn.app.core

import com.google.gson.JsonParser
import com.sourcvpn.app.BuildConfig
import com.sourcvpn.app.vpn.VpnStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val latestVersion: String,
    val title: String,
    val releaseUrl: String
)

/**
 * Checks GitHub Releases for newer SourcVPN versions.
 * Strictly compiled OFF (BuildConfig.ENABLE_GITHUB_UPDATER == false) for Google Play AAB builds
 * so Play Store policy is never violated.
 */
object GitHubUpdateChecker {

    private const val LATEST_RELEASE_API = "https://api.github.com/repos/hamed0057/sourcapp/releases/latest"
    private const val FALLBACK_RELEASE_PAGE = "https://github.com/hamed0057/sourcapp/releases/latest"

    fun isNewerVersion(remoteTag: String, currentVersion: String): Boolean {
        val r = parseSemver(remoteTag)
        val c = parseSemver(currentVersion)
        for (i in 0 until 3) {
            if (r[i] != c[i]) return r[i] > c[i]
        }
        return false
    }

    private fun parseSemver(raw: String): IntArray {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore("-")
        val parts = clean.split(".")
        return intArrayOf(
            parts.getOrNull(0)?.toIntOrNull() ?: 0,
            parts.getOrNull(1)?.toIntOrNull() ?: 0,
            parts.getOrNull(2)?.toIntOrNull() ?: 0
        )
    }

    suspend fun checkLatestRelease(currentVersion: String = BuildConfig.VERSION_NAME): AppUpdateInfo? =
        withContext(Dispatchers.IO) {
            if (!BuildConfig.ENABLE_GITHUB_UPDATER) return@withContext null

            val request = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "SourcVPN/$currentVersion")
                .build()

            val clients = buildList {
                if (VpnStateHolder.isLocalProxyReady()) {
                    add(
                        OkHttpClient.Builder()
                            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", XrayConfigBuilder.LOCAL_HTTP_PORT)))
                            .connectTimeout(7, TimeUnit.SECONDS)
                            .readTimeout(7, TimeUnit.SECONDS)
                            .build()
                    )
                }
                add(
                    OkHttpClient.Builder()
                        .connectTimeout(7, TimeUnit.SECONDS)
                        .readTimeout(7, TimeUnit.SECONDS)
                        .build()
                )
            }

            for (client in clients) {
                try {
                    client.newCall(request).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val body = resp.body?.string().orEmpty()
                        if (body.isBlank()) return@use
                        val json = JsonParser.parseString(body).asJsonObject
                        val tag = json.get("tag_name")?.takeIf { !it.isJsonNull }?.asString?.trim().orEmpty()
                        if (tag.isBlank()) return@use
                        val normalizedLatest = tag.removePrefix("v").removePrefix("V")
                        if (!isNewerVersion(normalizedLatest, currentVersion)) {
                            return@withContext null
                        }
                        val name = json.get("name")?.takeIf { !it.isJsonNull }?.asString?.trim()
                            ?.takeIf { it.isNotBlank() } ?: "نسخه جدید SourcVPN v$normalizedLatest"
                        val htmlUrl = json.get("html_url")?.takeIf { !it.isJsonNull }?.asString?.trim()
                            ?.takeIf { it.startsWith("https://github.com/hamed0057/sourcapp") }
                            ?: FALLBACK_RELEASE_PAGE
                        return@withContext AppUpdateInfo(
                            latestVersion = normalizedLatest,
                            title = name,
                            releaseUrl = htmlUrl
                        )
                    }
                } catch (_: Throwable) {
                    // try fallback client
                }
            }
            null
        }
}
