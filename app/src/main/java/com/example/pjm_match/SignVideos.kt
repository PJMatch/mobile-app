package com.example.pjm_match

import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Nagrania wzorcowe znaków z serwera.
 *
 * Lista znaków (GET /signs) jest pobierana raz i trzymana w pamięci. Dla każdego
 * znaku z nagraniem serwer zwraca video_url (np. "/signs/pieniadze/video"),
 * który doklejamy do API_BASE_URL. Samo wideo VideoView strumieniuje z serwera.
 */
object SignVideos {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** slug -> pełny adres nagrania; tylko znaki, które mają nagranie. Null = jeszcze nie pobrano. */
    @Volatile
    private var videoUrls: Map<String, String>? = null

    /**
     * Słowa z lekcji (Curriculum) i glosy (Signs.kt), których slug różni się od sluga
     * znaku na serwerze (server/internal/database/signs.json).
     */
    private val slugAliases = mapOf(
        "nie_chce" to "nie_chciec",  // lekcje: „Nie chcę”
        "pieniadz" to "pieniadze",   // Signs.kt i model: PIENIĄDZ
    )

    /** Slug znaku na serwerze dla słowa z lekcji („Uczyć się”) albo glosy („UCZYĆ-SIĘ”). */
    fun slug(text: String): String {
        val polish = mapOf('ą' to 'a', 'ć' to 'c', 'ę' to 'e', 'ł' to 'l', 'ń' to 'n', 'ó' to 'o', 'ś' to 's', 'ź' to 'z', 'ż' to 'z')
        val slug = text.trim().lowercase()
            .map { polish[it] ?: it }.joinToString("")
            .replace(' ', '_').replace('-', '_')
        return slugAliases[slug] ?: slug
    }

    /**
     * Adres nagrania dla słowa albo glosy. Callback wraca na głównym wątku:
     * Success(adres), Success(null) gdy znak nie ma nagrania, Failure(0) gdy nie ma połączenia z serwerem.
     */
    fun videoUrl(text: String, callback: (ApiResult<String?>) -> Unit) {
        val slug = slug(text)
        videoUrls?.let { callback(ApiResult.Success(it[slug])); return }

        // Jeden wątek: kilka zapytań naraz pobierze listę tylko raz
        executor.execute {
            val result: ApiResult<String?> = try {
                val urls = videoUrls ?: fetchVideoUrls().also { videoUrls = it }
                ApiResult.Success(urls[slug])
            } catch (e: IOException) {
                ApiResult.Failure(0)  // nie zapisujemy błędu, następne wywołanie spróbuje ponownie
            } catch (e: JSONException) {
                ApiResult.Failure(-1)
            }
            main.post { callback(result) }
        }
    }

    private fun fetchVideoUrls(): Map<String, String> {
        val connection = URL(BuildConfig.API_BASE_URL + "/signs").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != 200) throw IOException("GET /signs: ${connection.responseCode}")

            val signs = JSONArray(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
            val urls = HashMap<String, String>()
            for (i in 0 until signs.length()) {
                val sign = signs.getJSONObject(i)
                val videoUrl = sign.optString("video_url")
                if (videoUrl.isNotEmpty()) urls[sign.getString("slug")] = BuildConfig.API_BASE_URL + videoUrl
            }
            return urls
        } finally {
            connection.disconnect()
        }
    }
}
