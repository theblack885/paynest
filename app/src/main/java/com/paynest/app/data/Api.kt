package com.paynest.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.paynest.app.Config
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

class ApiException(msg: String) : Exception(msg)

data class Profile(
    val id: String,
    val name: String,
    val email: String,
    val walletId: String,
    val balance: Double,
    val hasPin: Boolean
)

data class Tx(
    val id: Long,
    val senderId: String,
    val receiverId: String,
    val senderName: String,
    val receiverName: String,
    val amount: Double,
    val kind: String,
    val note: String,
    val createdAt: String
)

private fun JSONObject.str(k: String): String = if (isNull(k)) "" else getString(k)

object Api {
    private val client = OkHttpClient()
    private val JSON = "application/json".toMediaType()
    private var prefs: SharedPreferences? = null
    private var access: String? = null
    private var refresh: String? = null

    val loggedIn: Boolean get() = refresh != null

    fun init(ctx: Context) {
        val key = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        val p = EncryptedSharedPreferences.create(
            ctx, "paynest_secure", key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
        prefs = p
        access = p.getString("at", null)
        refresh = p.getString("rt", null)
    }

    fun logout() {
        prefs?.edit()?.clear()?.apply()
        access = null
        refresh = null
    }

    private fun storeSession(j: JSONObject) {
        access = j.getString("access_token")
        refresh = j.getString("refresh_token")
        prefs?.edit()?.putString("at", access)?.putString("rt", refresh)?.apply()
    }

    private fun raw(method: String, path: String, body: String?, auth: Boolean): Pair<Int, String> {
        val token = if (auth) (access ?: Config.SUPABASE_ANON_KEY) else Config.SUPABASE_ANON_KEY
        val rb = Request.Builder()
            .url(Config.SUPABASE_URL + path)
            .header("apikey", Config.SUPABASE_ANON_KEY)
            .header("Authorization", "Bearer $token")
        if (method == "GET") rb.get() else rb.method(method, (body ?: "{}").toRequestBody(JSON))
        return try {
            client.newCall(rb.build()).execute().use { it.code to (it.body?.string() ?: "") }
        } catch (e: IOException) {
            throw ApiException("Internet check karo")
        }
    }

    private fun errorOf(code: Int, text: String): String = try {
        val j = JSONObject(text)
        listOf("msg", "message", "error_description").map { j.optString(it) }
            .firstOrNull { it.isNotBlank() } ?: "Error $code"
    } catch (e: Exception) {
        "Error $code"
    }

    private fun refreshSession(): Boolean {
        val rt = refresh ?: return false
        val (c, t) = raw(
            "POST", "/auth/v1/token?grant_type=refresh_token",
            JSONObject().put("refresh_token", rt).toString(), false
        )
        if (c != 200) return false
        storeSession(JSONObject(t))
        return true
    }

    private fun call(method: String, path: String, body: String? = null, auth: Boolean = true): String {
        var (code, text) = raw(method, path, body, auth)
        if (auth && code == 401 && refreshSession()) {
            val r = raw(method, path, body, auth)
            code = r.first
            text = r.second
        }
        if (auth && code == 401) {
            logout()
            throw ApiException("Session khatam, dobara login karo")
        }
        if (code !in 200..299) throw ApiException(errorOf(code, text))
        return text
    }

    suspend fun sendOtp(email: String) = withContext(Dispatchers.IO) {
        call(
            "POST", "/auth/v1/otp",
            JSONObject().put("email", email).put("create_user", true).toString(), false
        )
        Unit
    }

    suspend fun verifyOtp(email: String, code: String) = withContext(Dispatchers.IO) {
        val t = call(
            "POST", "/auth/v1/verify",
            JSONObject().put("type", "email").put("email", email).put("token", code).toString(), false
        )
        storeSession(JSONObject(t))
    }

    suspend fun profile(): Profile = withContext(Dispatchers.IO) {
        val a = JSONArray(call("GET", "/rest/v1/profiles?select=*"))
        if (a.length() == 0) throw ApiException("Profile nahi mila")
        val j = a.getJSONObject(0)
        Profile(
            j.str("id"), j.str("name"), j.str("email"), j.str("wallet_id"),
            j.getDouble("balance"), j.getBoolean("has_pin")
        )
    }

    suspend fun transactions(): List<Tx> = withContext(Dispatchers.IO) {
        val a = JSONArray(call("GET", "/rest/v1/transactions?select=*&order=created_at.desc&limit=50"))
        (0 until a.length()).map {
            val j = a.getJSONObject(it)
            Tx(
                j.getLong("id"), j.str("sender_id"), j.str("receiver_id"),
                j.str("sender_name"), j.str("receiver_name"), j.getDouble("amount"),
                j.str("kind"), j.str("note"), j.str("created_at")
            )
        }
    }

    suspend fun rpc(name: String, args: JSONObject = JSONObject()): JSONObject =
        withContext(Dispatchers.IO) {
            val j = JSONObject(call("POST", "/rest/v1/rpc/$name", args.toString()))
            if (!j.optBoolean("ok", true)) throw ApiException(j.optString("error", "Kuch gadbad hui"))
            j
        }
}
