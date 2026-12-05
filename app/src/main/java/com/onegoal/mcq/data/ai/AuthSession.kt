package com.onegoal.mcq.data.ai

import com.onegoal.mcq.data.prefs.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Authenticator
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.Route

/**
 * The signed-in app user for AI Q/A. Holds the backend JWT, adds it to API calls, and swaps an
 * expired token for a fresh one (POST api/refresh) when the backend answers 401.
 */
class AuthSession(
    private val preferences: AppPreferences,
    private val json: Json,
    private val baseUrl: String,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var token: String? = null

    private val _user = MutableStateFlow<AuthUserDto?>(null)
    val user: StateFlow<AuthUserDto?> = _user.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    init {
        scope.launch {
            token = preferences.authToken()
            _user.value = preferences.authUserJson()?.let {
                runCatching { json.decodeFromString(AuthUserDto.serializer(), it) }.getOrNull()
            }
            if (token == null) _user.value = null
            _loaded.value = true
        }
    }

    val isLoggedIn: Boolean get() = token != null && _user.value != null

    suspend fun save(newToken: String, newUser: AuthUserDto) {
        token = newToken
        _user.value = newUser
        preferences.saveAuth(newToken, json.encodeToString(AuthUserDto.serializer(), newUser))
    }

    suspend fun clear() {
        token = null
        _user.value = null
        preferences.saveAuth(null, null)
    }

    /** Adds "Authorization: Bearer" to backend calls while signed in. */
    val interceptor = Interceptor { chain ->
        val request = chain.request()
        val current = token
        chain.proceed(
            if (current != null && request.header("Authorization") == null && request.url.toString().startsWith(baseUrl)) {
                request.newBuilder().header("Authorization", "Bearer $current").build()
            } else {
                request
            },
        )
    }

    /** OkHttp asks this after a 401: refresh the token once, or sign out when that fails too. */
    fun authenticator(refreshClient: OkHttpClient) = Authenticator { _: Route?, response: Response ->
        val sent = response.request.header("Authorization")?.removePrefix("Bearer ") ?: return@Authenticator null
        if (response.priorResponse != null || response.request.url.encodedPath.endsWith("api/refresh")) {
            return@Authenticator null
        }
        synchronized(this) {
            val fresh = if (token != sent) {
                token // another call already refreshed it
            } else {
                refresh(refreshClient, sent)
            }
            if (fresh == null) {
                runBlocking { clear() }
                null
            } else {
                response.request.newBuilder().header("Authorization", "Bearer $fresh").build()
            }
        }
    }

    private fun refresh(client: OkHttpClient, expired: String): String? = runCatching {
        val request = Request.Builder()
            .url(baseUrl + "api/refresh")
            .header("Authorization", "Bearer $expired")
            .header("Accept", "application/json")
            .post(ByteArray(0).toRequestBody(null))
            .build()
        client.newCall(request).execute().use { res ->
            if (!res.isSuccessful) return@use null
            val body = json.parseToJsonElement(res.body?.string().orEmpty()).jsonObject
            body["token"]?.jsonPrimitive?.content?.also { newToken ->
                token = newToken
                runBlocking { preferences.saveAuth(newToken, _user.value?.let { json.encodeToString(AuthUserDto.serializer(), it) }) }
            }
        }
    }.getOrNull()
}
