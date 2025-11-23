package `fun`.hack337.photos.data

import android.content.Context
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.regex.Pattern

data class PhotoItem(
    val id: String,
    val previewPath: String,
    val fullPath: String
)

class PhotoRepository(private val context: Context) {
    private val client = OkHttpClient()
    private val prefs = context.getSharedPreferences("photos_prefs", Context.MODE_PRIVATE)
    private val cacheDir = File(context.cacheDir, "gallery_images")

    init {
        if (!cacheDir.exists()) cacheDir.mkdirs()
    }

    var albumUrl: String?
        get() = prefs.getString("album_url", null)
        set(value) = prefs.edit().putString("album_url", value).apply()

    private fun getCacheMap(): MutableMap<String, String> {
        val jsonString = prefs.getString("photo_map", "{}") ?: "{}"
        val map = mutableMapOf<String, String>()
        try {
            val json = JSONObject(jsonString)
            json.keys().forEach { key ->
                map[key] = json.getString(key)
            }
        } catch (e: Exception) { e.printStackTrace() }
        return map
    }

    private fun saveCacheMap(map: Map<String, String>) {
        val json = JSONObject(map)
        prefs.edit().putString("photo_map", json.toString()).apply()
    }

    private fun md5(str: String): String {
        val digest = MessageDigest.getInstance("MD5")
        val bytes = digest.digest(str.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun mapToList(map: Map<String, String>): List<PhotoItem> {
        return map.mapNotNull { (link, baseName) ->
            val previewFile = File(cacheDir, "${baseName}_preview.jpg")
            val fullFile = File(cacheDir, "${baseName}.jpg")

            if (previewFile.exists()) {
                PhotoItem(
                    id = link,
                    previewPath = previewFile.absolutePath,
                    fullPath = if (fullFile.exists()) fullFile.absolutePath else previewFile.absolutePath
                )
            } else {
                null
            }
        }
    }

    fun syncPhotos(
        url: String,
        onProgress: ((status: String, currentPhotos: List<PhotoItem>) -> Unit)? = null
    ): List<PhotoItem> {
        val currentCache = getCacheMap()

        Log.d("PhotoRepo", "Запрос альбома...")
        val request = Request.Builder().url(url).build()
        val response = client.newCall(request).execute()
        if (!response.isSuccessful) throw Exception("Ошибка: ${response.code}")

        val html = response.body?.string() ?: throw Exception("Пустой ответ")

        val pattern1 = Pattern.compile("href=\"\\.(/share/[^\"]+)\"")
        val matcher1 = pattern1.matcher(html)
        val onlineLinks = mutableSetOf<String>()
        while (matcher1.find()) matcher1.group(1)?.let { onlineLinks.add(it) }

        if (onlineLinks.isEmpty() && currentCache.isNotEmpty()) throw Exception("Альбом пуст/Ошибка")

        var hasChanges = false

        val linksToRemove = currentCache.keys - onlineLinks
        if (linksToRemove.isNotEmpty()) {
            linksToRemove.forEach { link ->
                val baseName = currentCache[link]
                if (baseName != null) {
                    File(cacheDir, "${baseName}_preview.jpg").delete()
                    File(cacheDir, "${baseName}.jpg").delete()
                }
                currentCache.remove(link)
            }
            hasChanges = true
            saveCacheMap(currentCache)
            onProgress?.invoke("Удаление...", mapToList(currentCache))
        }

        val linksToAdd = onlineLinks - currentCache.keys
        if (linksToAdd.isNotEmpty()) {
            val pattern2 = Pattern.compile("https://lh3\\.googleusercontent\\.com/pw/[a-zA-Z0-9\\-_]+")
            var processed = 0

            for (link in linksToAdd) {
                try {
                    val fullLink = "https://photos.google.com$link"
                    val subHtml = client.newCall(Request.Builder().url(fullLink).build()).execute().body?.string() ?: continue

                    val matcher2 = pattern2.matcher(subHtml)
                    var imgLink: String? = null
                    while (matcher2.find()) imgLink = matcher2.group()

                    if (imgLink != null) {
                        val baseName = md5(link)

                        val previewUrl = "$imgLink=w200-h200"
                        val previewBytes = client.newCall(Request.Builder().url(previewUrl).build()).execute().body?.bytes()

                        if (previewBytes != null) {
                            val previewFile = File(cacheDir, "${baseName}_preview.jpg")
                            previewFile.writeBytes(previewBytes)
                            currentCache[link] = baseName
                            saveCacheMap(currentCache)
                            hasChanges = true
                            processed++
                            onProgress?.invoke("Загрузка: $processed/${linksToAdd.size}", mapToList(currentCache))
                        }

                        try {
                            val fullUrl = "$imgLink=d" // =d это оригинал
                            val fullBytes = client.newCall(Request.Builder().url(fullUrl).build()).execute().body?.bytes()
                            if (fullBytes != null) {
                                File(cacheDir, "${baseName}.jpg").writeBytes(fullBytes)
                            }
                        } catch (e: Exception) {
                            Log.e("PhotoRepo", "Не удалось скачать оригинал для $link", e)
                        }
                    }
                } catch (e: Exception) {
                    Log.e("PhotoRepo", "Ошибка $link", e)
                }
            }
        }

        return mapToList(currentCache)
    }

    fun getCachedPhotos(): List<PhotoItem> = mapToList(getCacheMap())
}