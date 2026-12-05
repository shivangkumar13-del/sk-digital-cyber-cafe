package `in`.skdigitalcybercafe.nativeapp

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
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
    MEMBER("member", "Member"),
    STAFF("staff", "Staff"),
    SPECIAL_STAFF("special_staff", "Special Staff"),
    ADMIN("admin", "Admin")
}

data class AuthSession(
    val userId: String,
    val accessToken: String,
    val refreshToken: String,
    val expiresAt: Long
)

object SessionVault {
    private const val PREFS = "sk_native_secure_session"
    private const val KEY = "session_blob"
    private const val KS_ALIAS = "sk_native_session_key"

    private fun secretKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KS_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KS_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    fun save(context: Context, session: AuthSession) {
        val plain = JSONObject()
            .put("user_id", session.userId)
            .put("access_token", session.accessToken)
            .put("refresh_token", session.refreshToken)
            .put("expires_at", session.expiresAt)
            .toString().toByteArray(StandardCharsets.UTF_8)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(plain)
        val blob = cipher.iv + encrypted
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
    }

    fun load(context: Context): AuthSession? = runCatching {
        val encoded = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return null
        val blob = Base64.decode(encoded, Base64.NO_WRAP)
        require(blob.size > 12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        val json = JSONObject(String(cipher.doFinal(blob.copyOfRange(12, blob.size)), StandardCharsets.UTF_8))
        AuthSession(
            json.getString("user_id"),
            json.getString("access_token"),
            json.getString("refresh_token"),
            json.optLong("expires_at", 0)
        )
    }.getOrNull()

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

object SkAuth {
    private val baseUrl get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    private fun request(path: String, method: String = "GET", token: String? = null, body: JSONObject? = null): JSONObject {
        val connection = (URL("$baseUrl$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Accept", "application/json")
            token?.let { setRequestProperty("Authorization", "Bearer $it") }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = runCatching { JSONObject(response).optString("msg").ifBlank { JSONObject(response).optString("message") } }.getOrNull()
                throw IllegalStateException(message?.takeIf { it.isNotBlank() } ?: "Login असफल हुआ (HTTP $status)")
            }
            return if (response.isBlank()) JSONObject() else JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun authPassword(email: String, password: String): AuthSession {
        val data = request(
            "/auth/v1/token?grant_type=password",
            "POST",
            body = JSONObject().put("email", email).put("password", password)
        )
        val user = data.getJSONObject("user")
        val expiresIn = data.optLong("expires_in", 3600)
        return AuthSession(
            user.getString("id"),
            data.getString("access_token"),
            data.getString("refresh_token"),
            System.currentTimeMillis() / 1000 + expiresIn
        )
    }

    private fun verifyRole(session: AuthSession, role: AppRole) {
        val table = when (role) {
            AppRole.MEMBER -> "customer_profiles"
            AppRole.STAFF -> "staff_profiles"
            AppRole.SPECIAL_STAFF -> "special_staff_profiles"
            AppRole.ADMIN -> "admin_users"
        }
        val statusColumn = when (role) {
            AppRole.MEMBER -> "account_status"
            AppRole.STAFF, AppRole.SPECIAL_STAFF, AppRole.ADMIN -> "active"
        }
        val url = "/rest/v1/$table?select=user_id,$statusColumn&user_id=eq.${session.userId}&limit=1"
        val response = request(url, token = session.accessToken)
        val rows = org.json.JSONArray(response.toString())
        if (rows.length() == 0) throw IllegalStateException("यह Login ID इस App के लिए अधिकृत नहीं है।")
        val profile = rows.getJSONObject(0)
        when (role) {
            AppRole.MEMBER -> if (!profile.optString("account_status").equals("active", true)) {
                throw IllegalStateException("आपका Member Account अभी Active नहीं है।")
            }
            else -> if (!profile.optBoolean("active", false)) {
                throw IllegalStateException("यह Account बंद है। Admin से संपर्क करें।")
            }
        }
    }

    fun signIn(context: Context, role: AppRole, identifier: String, password: String): AuthSession {
        require(baseUrl.startsWith("https://") && apiKey.isNotBlank()) { "App की Supabase Configuration अधूरी है।" }
        require(identifier.isNotBlank() && password.isNotBlank()) { "Login ID और Password भरें।" }
        val session = if (role == AppRole.STAFF) {
            val result = request(
                "/functions/v1/staff-mobile-login",
                "POST",
                body = JSONObject().put("identifier", identifier.trim()).put("password", password)
            )
            val tokens = result.getJSONObject("session")
            val user = request("/auth/v1/user", token = tokens.getString("access_token"))
            AuthSession(
                user.getString("id"),
                tokens.getString("access_token"),
                tokens.getString("refresh_token"),
                System.currentTimeMillis() / 1000 + 3600
            )
        } else {
            val email = when (role) {
                AppRole.MEMBER -> {
                    val id = identifier.trim().uppercase()
                    val digits = id.filter { it.isDigit() }
                    when {
                        digits.length == 10 && digits.firstOrNull() in '6'..'9' -> "$digits@skdigital.test"
                        id.matches(Regex("SKC[A-Z2-9]{8}")) -> "${id.lowercase()}@skdigital.test"
                        else -> throw IllegalArgumentException("सही Member ID या 10 अंकों का मोबाइल नंबर डालें।")
                    }
                }
                else -> identifier.trim()
            }
            authPassword(email, password)
        }
        verifyRole(session, role)
        SessionVault.save(context, session)
        return session
    }

    fun restore(context: Context): AuthSession? {
        val saved = SessionVault.load(context) ?: return null
        if (saved.expiresAt > System.currentTimeMillis() / 1000 + 60) {
            return runCatching {
                request("/auth/v1/user", token = saved.accessToken)
                saved
            }.getOrNull() ?: refresh(context, saved)
        }
        return refresh(context, saved)
    }

    private fun refresh(context: Context, old: AuthSession): AuthSession? = runCatching {
        val data = request(
            "/auth/v1/token?grant_type=refresh_token",
            "POST",
            body = JSONObject().put("refresh_token", old.refreshToken)
        )
        val user = data.getJSONObject("user")
        AuthSession(
            user.getString("id"),
            data.getString("access_token"),
            data.getString("refresh_token"),
            System.currentTimeMillis() / 1000 + data.optLong("expires_in", 3600)
        ).also { SessionVault.save(context, it) }
    }.getOrElse {
        SessionVault.clear(context)
        null
    }

    fun signOut(context: Context, session: AuthSession?) {
        if (session != null) runCatching { request("/auth/v1/logout", "POST", session.accessToken) }
        SessionVault.clear(context)
    }
}
