package com.example.pjm_match

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** Dane zalogowanego użytkownika zwracane przez serwer. */
data class ApiUser(val id: String, val username: String, val role: String, val createdAt: String) {
    companion object {
        fun from(json: JSONObject) = ApiUser(
            id = json.optString("id"),
            username = json.optString("username"),
            role = json.optString("role"),
            createdAt = json.optString("created_at"),
        )
    }
}

sealed class ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>()
    /** status = 0 oznacza brak połączenia z serwerem. */
    data class Failure(val status: Int, val retryAfterSeconds: Int? = null) : ApiResult<Nothing>()
}

/** Tokeny i użytkownik zapisane na telefonie (prywatne SharedPreferences aplikacji). */
object Session {
    private const val PREFS = "pjm_match_session"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isLoggedIn(context: Context) = refreshToken(context) != null

    fun accessToken(context: Context): String? = prefs(context).getString("access_token", null)
    fun refreshToken(context: Context): String? = prefs(context).getString("refresh_token", null)
    fun username(context: Context): String? = prefs(context).getString("username", null)
    fun userId(context: Context): String? = prefs(context).getString("user_id", null)

    fun save(context: Context, json: JSONObject) {
        val user = json.optJSONObject("user")
        prefs(context).edit().apply {
            putString("access_token", json.getString("access_token"))
            putString("refresh_token", json.getString("refresh_token"))
            putLong("access_expires_at",
                System.currentTimeMillis() + json.optLong("expires_in", 900) * 1000)
            if (user != null) {
                putString("user_id", user.optString("id"))
                putString("username", user.optString("username"))
                putString("role", user.optString("role"))
            }
        }.apply()
    }

    /** Wylogowanie: serwer nie ma endpointu, wystarczy usunąć tokeny. */
    fun clear(context: Context) = prefs(context).edit().clear().apply()
}

/**
 * Klient /api/v1/auth.
 * Zapytania idą w tle, a callback wraca na głównym wątku.
 */
object AuthApi {
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private class HttpResponse(val status: Int, val body: JSONObject, val retryAfter: Int?)

    fun login(context: Context, username: String, password: String,
              callback: (ApiResult<ApiUser>) -> Unit) {
        val app = context.applicationContext
        run(callback) {
            val response = post("/auth/login/app", JSONObject()
                .put("username", username).put("password", password))
            if (response.status == 200) {
                Session.save(app, response.body)
                ApiResult.Success(ApiUser.from(response.body.getJSONObject("user")))
            } else ApiResult.Failure(response.status, response.retryAfter)
        }
    }

    /** Zwraca klucze odzyskiwania (pokazywane tylko raz). Nie loguje automatycznie. */
    fun register(username: String, password: String,
                 callback: (ApiResult<List<String>>) -> Unit) {
        run(callback) {
            val response = post("/auth/register", JSONObject()
                .put("username", username).put("password", password))
            if (response.status == 201) {
                val keys = response.body.optJSONArray("recovery_keys")
                ApiResult.Success(List(keys?.length() ?: 0) { keys!!.getString(it) })
            } else ApiResult.Failure(response.status, response.retryAfter)
        }
    }

    /**
     * Odnawia sesję refresh tokenem. Przy 401 sesja jest czyszczona
     * (refresh token wygasł) i użytkownik musi zalogować się ponownie.
     */
    fun refresh(context: Context, callback: (ApiResult<Unit>) -> Unit) {
        val app = context.applicationContext
        run(callback) { refreshBlocking(app) }
    }

    private fun refreshBlocking(app: Context): ApiResult<Unit> {
        val token = Session.refreshToken(app) ?: return ApiResult.Failure(401)
        val response = post("/auth/refresh-token", JSONObject().put("refresh_token", token))
        return when (response.status) {
            200 -> { Session.save(app, response.body); ApiResult.Success(Unit) }
            401 -> { Session.clear(app); ApiResult.Failure(401) }
            else -> ApiResult.Failure(response.status, response.retryAfter)
        }
    }

    private fun <T> run(callback: (ApiResult<T>) -> Unit, block: () -> ApiResult<T>) {
        executor.execute {
            val result = try {
                block()
            } catch (e: IOException) {
                ApiResult.Failure(0)
            } catch (e: org.json.JSONException) {
                ApiResult.Failure(-1)
            }
            main.post { callback(result) }
        }
    }

    private fun post(path: String, body: JSONObject, accessToken: String? = null): HttpResponse {
        val connection = URL(BuildConfig.API_BASE_URL + path).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 15_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.setRequestProperty("Accept", "application/json")
            if (accessToken != null) connection.setRequestProperty("Authorization", "Bearer $accessToken")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try { JSONObject(text) } catch (e: org.json.JSONException) { JSONObject() }
            val retryAfter = connection.getHeaderField("Retry-After")?.trim()?.toIntOrNull()
            return HttpResponse(status, json, retryAfter)
        } finally {
            connection.disconnect()
        }
    }

    /** Komunikat dla użytkownika dobrany do kodu statusu (opis z serwera jest po angielsku). */
    fun message(failure: ApiResult.Failure, context: Action): String = when (failure.status) {
        0 -> "Brak połączenia z serwerem. Sprawdź internet i spróbuj ponownie."
        400 -> when (context) {
            Action.LOGIN -> "Wpisz login i hasło."
            Action.REGISTER -> "Login musi mieć 3–50 znaków, a hasło 8–72 znaki."
        }
        401 -> "Nieprawidłowy login lub hasło."
        409 -> "Ten login jest już zajęty."
        429 -> failure.retryAfterSeconds
            ?.let { "Za dużo prób. Spróbuj ponownie za $it s." }
            ?: "Za dużo prób. Spróbuj ponownie za chwilę."
        else -> "Coś poszło nie tak (błąd ${failure.status}). Spróbuj ponownie."
    }

    enum class Action { LOGIN, REGISTER }
}
