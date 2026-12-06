package `in`.skdigitalcybercafe.nativeapp

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import org.json.JSONObject

internal object NativeStaffFinalUpload {
    fun upload(context: Context, session: AuthSession, assignmentId: String, uri: Uri, type: String, notes: String): String {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.lowercase() ?: throw IllegalArgumentException("फाइल का प्रकार पहचाना नहीं गया।")
        if (mime !in setOf("application/pdf", "image/jpeg", "image/png")) throw IllegalArgumentException("केवल PDF, JPG और PNG स्वीकार हैं।")
        val name = resolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }?.takeIf { it.isNotBlank() } ?: "final-document"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("फाइल पढ़ी नहीं जा सकी।")
        if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) throw IllegalArgumentException("फाइल 5 MB से छोटी होनी चाहिए।")
        val boundary = "SKFinal-" + UUID.randomUUID().toString().replace("-", "")
        val connection = (URL("${BuildConfig.SUPABASE_URL.trimEnd('/')}/functions/v1/staff-final-documents").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 60000; doOutput = true
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        fun field(key: String, value: String) = "--$boundary\r\nContent-Disposition: form-data; name=\"$key\"\r\n\r\n$value\r\n".toByteArray(Charsets.UTF_8)
        try {
            connection.outputStream.use { out ->
                out.write(field("assignment_id", assignmentId))
                out.write(field("document_type", type.take(80)))
                out.write(field("notes", notes.take(500)))
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: $mime\r\n\r\n".toByteArray(Charsets.UTF_8))
                out.write(bytes)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = runCatching { JSONObject(body) }.getOrNull()
            if (status !in 200..299 || response?.optBoolean("success") != true) {
                throw IllegalStateException(response?.optString("error")?.takeIf { it.isNotBlank() } ?: "Final file जमा नहीं हुई (HTTP $status)")
            }
            return response.optString("message").ifBlank { "Final file Admin समीक्षा के लिए जमा हो गई।" }
        } finally { connection.disconnect() }
    }
}
