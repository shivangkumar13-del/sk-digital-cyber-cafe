package `in`.skdigitalcybercafe.nativeapp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class AppRole(val wireValue: String, val label: String) {
    MEMBER("member", "Member"), STAFF("staff", "Staff"),
    SPECIAL_STAFF("special_staff", "Special Staff"), ADMIN("admin", "Admin")
}

data class AuthSession(val userId: String, val accessToken: String, val refreshToken: String, val expiresAt: Long, val mustChangePassword: Boolean = false)

object SessionVault {
    private const val PREFS = "sk_native_secure_session"
    private const val KEY = "session_blob"
    private const val KS_ALIAS = "sk_native_session_key"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KS_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KS_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    fun save(context: Context, session: AuthSession) {
        val plain = JSONObject().put("user_id", session.userId).put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken).put("expires_at", session.expiresAt).put("must_change_password", session.mustChangePassword)
            .toString().toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, secretKey()) }
        val blob = cipher.iv + cipher.doFinal(plain)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
    }

    fun load(context: Context): AuthSession? = runCatching {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        val blob = Base64.decode(encoded, Base64.NO_WRAP); require(blob.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        val j = JSONObject(String(cipher.doFinal(blob.copyOfRange(12, blob.size)), StandardCharsets.UTF_8))
        AuthSession(j.getString("user_id"), j.getString("access_token"), j.getString("refresh_token"), j.optLong("expires_at"), j.optBoolean("must_change_password", false))
    }.getOrNull()

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

object SkAuth {
    private val baseUrl get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    private fun requestText(path: String, method: String = "GET", token: String? = null, body: JSONObject? = null): String {
        val connection = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method; connectTimeout = 15000; readTimeout = 20000
            setRequestProperty("apikey", apiKey); setRequestProperty("Accept", "application/json")
            token?.let { setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) { doOutput = true; setRequestProperty("Content-Type", "application/json") }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching {
                    val j = JSONObject(response); j.optString("msg").ifBlank { j.optString("message").ifBlank { j.optString("error_description") } }
                }.getOrNull()
                throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Login असफल हुआ (HTTP $status)")
            }
            return response
        } finally { connection.disconnect() }
    }

    private fun requestObject(path: String, method: String = "GET", token: String? = null, body: JSONObject? = null) =
        JSONObject(requestText(path, method, token, body))

    private fun authPassword(email: String, password: String): AuthSession {
        val data = requestObject("/auth/v1/token?grant_type=password", "POST",
            body = JSONObject().put("email", email).put("password", password))
        val user = data.getJSONObject("user")
        return AuthSession(user.getString("id"), data.getString("access_token"), data.getString("refresh_token"),
            System.currentTimeMillis() / 1000 + data.optLong("expires_in", 3600))
    }

    private fun verifyRole(session: AuthSession, role: AppRole) {
        val table = when (role) {
            AppRole.MEMBER -> "customer_profiles"; AppRole.STAFF -> "staff_profiles"
            AppRole.SPECIAL_STAFF -> "special_staff_profiles"; AppRole.ADMIN -> "admin_users"
        }
        val state = if (role == AppRole.MEMBER) "account_status" else "active"
        val rows = JSONArray(requestText("/rest/v1/$table?select=user_id,$state&user_id=eq.${session.userId}&limit=1", token = session.accessToken))
        if (rows.length() == 0) throw IllegalStateException("यह Login ID इस App के लिए अधिकृत नहीं है।")
        val profile = rows.getJSONObject(0)
        if (role == AppRole.MEMBER && !profile.optString("account_status").equals("active", true))
            throw IllegalStateException("आपका Member Account अभी Active नहीं है।")
        if (role != AppRole.MEMBER && !profile.optBoolean("active", false))
            throw IllegalStateException("यह Account बंद है। Admin से संपर्क करें।")
    }

    fun signIn(context: Context, role: AppRole, identifier: String, password: String): AuthSession {
        require(baseUrl.startsWith("https://") && apiKey.isNotBlank()) { "App की Supabase Configuration अधूरी है।" }
        require(identifier.isNotBlank() && password.isNotBlank()) { "Login ID और Password भरें।" }
        val clean = identifier.trim()
        val session = when (role) {
            AppRole.STAFF -> {
                val result = requestObject("/functions/v1/staff-mobile-login", "POST",
                    body = JSONObject().put("identifier", clean).put("password", password))
                val tokens = result.getJSONObject("session")
                val access = tokens.getString("access_token")
                val user = requestObject("/auth/v1/user", token = access)
                AuthSession(user.getString("id"), access, tokens.getString("refresh_token"), System.currentTimeMillis() / 1000 + 3600)
            }
            AppRole.MEMBER -> {
                val digits = clean.filter { it.isDigit() }
                if (!digits.matches(Regex("[6-9][0-9]{9}"))) throw IllegalArgumentException("Registered 10 अंकों का मोबाइल नंबर डालें।")
                authPassword("$digits@skdigital.test", password)
            }
            AppRole.ADMIN -> {
                if (!clean.contains("@")) throw IllegalArgumentException("Admin का registered Email डालें।")
                authPassword(clean.lowercase(), password)
            }
            AppRole.SPECIAL_STAFF -> {
                val code = clean.uppercase()
                if (!code.matches(Regex("SKSP[A-Z2-9]{8}"))) throw IllegalArgumentException("सही Special Staff ID डालें।")
                authPassword("${code.lowercase()}@special.skdigital.test", password)
            }
        }
        val userInfo = requestObject("/auth/v1/user", token = session.accessToken)
        val mustChange = userInfo.optJSONObject("app_metadata")?.optBoolean("must_change_password")
            ?: userInfo.optJSONObject("user_metadata")?.optBoolean("must_change_password", false) ?: false
        val authorizedSession = session.copy(mustChangePassword = mustChange)
        verifyRole(authorizedSession, role)
        if (role == AppRole.MEMBER) runCatching {
            requestText("/rest/v1/rpc/record_customer_first_login", "POST", authorizedSession.accessToken, JSONObject())
        }
        SessionVault.save(context, authorizedSession)
        return authorizedSession
    }

    fun restore(context: Context, role: AppRole): AuthSession? {
        val saved = SessionVault.load(context) ?: return null
        if (saved.expiresAt > System.currentTimeMillis() / 1000 + 60) {
            val userInfo = runCatching { requestObject("/auth/v1/user", token = saved.accessToken) }.getOrNull()
            if (userInfo != null) {
                val mustChange = userInfo.optJSONObject("app_metadata")?.optBoolean("must_change_password")
                    ?: userInfo.optJSONObject("user_metadata")?.optBoolean("must_change_password", false)
                    ?: saved.mustChangePassword
                val restored = saved.copy(mustChangePassword = mustChange)
                val authorized = runCatching { verifyRole(restored, role); true }.getOrDefault(false)
                if (authorized) {
                    SessionVault.save(context, restored)
                    return restored
                }
                SessionVault.clear(context)
                return null
            }
        }
        return runCatching {
            val data = requestObject("/auth/v1/token?grant_type=refresh_token", "POST",
                body = JSONObject().put("refresh_token", saved.refreshToken))
            val user = data.getJSONObject("user")
            val mustChange = user.optJSONObject("app_metadata")?.optBoolean("must_change_password")
                ?: user.optJSONObject("user_metadata")?.optBoolean("must_change_password", false) ?: false
            AuthSession(user.getString("id"), data.getString("access_token"), data.getString("refresh_token"),
                System.currentTimeMillis() / 1000 + data.optLong("expires_in", 3600), mustChange).also {
                    verifyRole(it, role)
                    SessionVault.save(context, it)
                }
        }.getOrElse { SessionVault.clear(context); null }
    }

    fun changePassword(context: Context, session: AuthSession, password: String): AuthSession {
        require(password.length in 8..72) { "नया Password 8 से 72 अक्षरों का होना चाहिए।" }
        requestObject("/auth/v1/user", "PUT", session.accessToken,
            JSONObject().put("password", password).put("data", JSONObject().put("must_change_password", false)))
        requestObject("/functions/v1/complete-forced-password-change", "POST", session.accessToken, JSONObject())
        return session.copy(mustChangePassword = false).also { SessionVault.save(context, it) }
    }

    fun signOut(context: Context, session: AuthSession?) {
        if (session != null) runCatching { requestText("/auth/v1/logout", "POST", session.accessToken) }
        SessionVault.clear(context)
    }
}
