package `in`.skdigitalcybercafe.nativeapp

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import org.json.JSONObject

object NativeDocumentUpload {
    fun uploadCustomerDocument(
        context: Context,
        session: AuthSession,
        applicationId: String,
        uri: Uri,
        documentType: String,
        notes: String
    ): String {
        val resolver = context.contentResolver
        val mime = resolver.getType(uri)?.lowercase()
            ?: throw IllegalArgumentException("फ़ाइल का प्रकार पहचाना नहीं गया।")
        if (mime !in setOf("application/pdf", "image/jpeg", "image/png")) {
            throw IllegalArgumentException("केवल PDF, JPG और PNG फ़ाइल अपलोड करें।")
        }
        val fileName = resolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }?.takeIf { it.isNotBlank() } ?: "document"
        val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("चुनी गई फ़ाइल पढ़ी नहीं जा सकी।")
        if (bytes.isEmpty() || bytes.size > 5 * 1024 * 1024) {
            throw IllegalArgumentException("फ़ाइल 5 MB से छोटी और खाली न होनी चाहिए।")
        }
        val boundary = "SKDigital-" + UUID.randomUUID().toString().replace("-", "")
        val connection = (URL("${BuildConfig.SUPABASE_URL.trimEnd('/')}/functions/v1/customer-documents")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        }
        fun field(name: String, value: String): ByteArray =
            "--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray(Charsets.UTF_8)
        try {
            connection.outputStream.use { out ->
                out.write(field("application_id", applicationId))
                out.write(field("document_type", documentType.take(80)))
                out.write(field("notes", notes.take(500)))
                out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"document\"\r\nContent-Type: $mime\r\n\r\n".toByteArray(Charsets.UTF_8))
                out.write(bytes)
                out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = runCatching { JSONObject(body) }.getOrNull()
            if (status !in 200..299 || response?.optBoolean("success") != true) {
                throw IllegalStateException(response?.optString("error")?.takeIf { it.isNotBlank() }
                    ?: "दस्तावेज़ अपलोड नहीं हुआ (HTTP $status)")
            }
            return "दस्तावेज़ जमा हो गया • आवेदन संख्या ${response.optString("application_number")}"
        } finally {
            connection.disconnect()
        }
    }
}
