package com.example.domain.services.updater

import com.example.utils.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class GitHubReleaseService {

    companion object {
        const val REPO_OWNER = "limon115"
        const val REPO_NAME = "Aipdfmaker"
        private const val PREFERRED_ASSET = "app-latest.apk"
        private const val API_BASE = "https://api.github.com"
        private const val TAG = "GitHubReleaseService"
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    suspend fun fetchReleases(
        includePrereleases: Boolean,
        optionalToken: String? = null
    ): Result<List<GitHubRelease>> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url("$API_BASE/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=15")
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "DocMorph-Android-Updater")
                .apply {
                    val tok = optionalToken?.trim().orEmpty()
                    if (tok.isNotEmpty()) header("Authorization", "Bearer $tok")
                }.build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("GitHub API error (${res.code})."))
                }
                val arr = JSONArray(res.body?.string().orEmpty())
                val out = mutableListOf<GitHubRelease>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false)) continue
                    val pre = obj.optBoolean("prerelease", false)
                    if (pre && !includePrereleases) continue
                    val assets = obj.optJSONArray("assets") ?: continue
                    var aName: String? = null; var aSize = 0L; var aUrl: String? = null
                    for (j in 0 until assets.length()) {
                        val a = assets.optJSONObject(j) ?: continue
                        val n = a.optString("name", "")
                        val u = a.optString("browser_download_url", "")
                        if (!n.endsWith(".apk", true) || u.isBlank()) continue
                        if (n.equals(PREFERRED_ASSET, true) || aUrl == null) {
                            aName = n; aSize = a.optLong("size", 0L); aUrl = u
                            if (n.equals(PREFERRED_ASSET, true)) break
                        }
                    }
                    if (aUrl == null || aName == null) continue
                    val pub = obj.optString("published_at", obj.optString("created_at", ""))
                    val tag = obj.optString("tag_name", "release")
                    out.add(GitHubRelease(
                        id = obj.optLong("id", i.toLong()),
                        tagName = tag,
                        name = obj.optString("name", tag).ifBlank { tag },
                        body = obj.optString("body", "").trim(),
                        publishedAt = pub,
                        isPrerelease = pre,
                        htmlUrl = obj.optString("html_url", ""),
                        assetName = aName,
                        assetSizeBytes = aSize,
                        downloadUrl = aUrl,
                        formattedSize = formatFileSize(aSize),
                        formattedDate = formatDate(pub)
                    ))
                }
                Result.success(out)
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Failed to fetch releases", e)
            Result.failure(e)
        }
    }

    suspend fun downloadReleaseApk(
        release: GitHubRelease,
        outputFile: File,
        optionalToken: String? = null,
        onProgress: (Long, Long, Long) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val req = Request.Builder()
                .url(release.downloadUrl)
                .header("Accept", "application/octet-stream")
                .header("User-Agent", "DocMorph-Android-Updater")
                .apply {
                    val tok = optionalToken?.trim().orEmpty()
                    if (tok.isNotEmpty()) header("Authorization", "Bearer $tok")
                }.build()

            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext Result.failure(Exception("Download failed (${res.code})."))
                val body = res.body ?: return@withContext Result.failure(Exception("Empty response body."))
                val total = body.contentLength().takeIf { it > 0L } ?: release.assetSizeBytes
                outputFile.parentFile?.mkdirs()
                if (outputFile.exists()) outputFile.delete()
                var dl = 0L; val start = System.currentTimeMillis(); var last = 0L
                BufferedInputStream(body.byteStream()).use { inp ->
                    BufferedOutputStream(FileOutputStream(outputFile)).use { out ->
                        val buf = ByteArray(16 * 1024)
                        var n: Int
                        while (inp.read(buf).also { n = it } != -1) {
                            out.write(buf, 0, n); dl += n
                            val now = System.currentTimeMillis()
                            if (now - last >= 150L || (total > 0L && dl >= total)) {
                                val sec = ((now - start).coerceAtLeast(1L)) / 1000.0
                                onProgress(dl, total, (dl / sec).toLong()); last = now
                            }
                        }
                        out.flush()
                    }
                }
                if (dl == 0L || !outputFile.exists()) Result.failure(Exception("Downloaded APK is empty."))
                else Result.success(outputFile)
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            Result.failure(e)
        }
    }

    private fun formatDate(iso: String): String = try {
        val d = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
            .apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso)
        if (d != null) SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.getDefault()).format(d) else iso.take(10)
    } catch (_: Exception) { iso.take(10) }
}
