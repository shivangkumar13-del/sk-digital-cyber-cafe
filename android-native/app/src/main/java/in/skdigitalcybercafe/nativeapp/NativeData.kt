package `in`.skdigitalcybercafe.nativeapp

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object NativeData {
    private val baseUrl get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    fun rows(session: AuthSession, resource: String): JSONArray {
        require(resource.matches(Regex("[A-Za-z0-9_?&=.,()*/:+%-]+"))) { "Invalid data request" }
        val connection = (URL("$baseUrl/rest/v1/$resource").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15000
            readTimeout = 20000
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching { org.json.JSONObject(body).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(detail.ifBlank { "डेटा लोड नहीं हुआ (HTTP $status)" })
            }
            return JSONArray(body)
        } finally {
            connection.disconnect()
        }
    }
}
