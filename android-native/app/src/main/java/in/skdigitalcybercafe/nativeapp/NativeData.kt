package `in`.skdigitalcybercafe.nativeapp

import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

object NativeData {
    private val baseUrl get() = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val apiKey get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY

    fun post(session: AuthSession, path: String, payload: org.json.JSONObject): String {
        val connection = (URL("$baseUrl/${path.trimStart('/')}").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 25000
            doOutput = true
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Prefer", "return=representation")
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    val j = org.json.JSONObject(body)
                    j.optString("message").ifBlank { j.optString("error").ifBlank { j.optString("msg") } }
                }.getOrNull().orEmpty()
                throw IllegalStateException(detail.ifBlank { "अनुरोध पूरा नहीं हुआ (HTTP $status)" })
            }
            return body.trim().trim('"')
        } finally {
            connection.disconnect()
        }
    }

    fun patch(session: AuthSession, path: String, payload: org.json.JSONObject): String {
        val connection = (URL("$baseUrl/${path.trimStart('/')}").openConnection() as HttpURLConnection).apply {
            requestMethod = "PATCH"
            connectTimeout = 15000
            readTimeout = 25000
            doOutput = true
            setRequestProperty("apikey", apiKey)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Prefer", "return=representation")
        }
        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val detail = runCatching {
                    val j = org.json.JSONObject(body)
                    j.optString("message").ifBlank { j.optString("error").ifBlank { j.optString("msg") } }
                }.getOrNull().orEmpty()
                throw IllegalStateException(detail.ifBlank { "अपडेट नहीं हुआ (HTTP $status)" })
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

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
