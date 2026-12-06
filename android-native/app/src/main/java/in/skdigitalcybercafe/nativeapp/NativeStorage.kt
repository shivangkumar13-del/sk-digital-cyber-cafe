package `in`.skdigitalcybercafe.nativeapp

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONObject

internal object NativeStorage {
    fun openPrivateDocument(context: Context, session: AuthSession, path: String, mime: String) {
        require(path.isNotBlank()) { "फाइल का Storage Path उपलब्ध नहीं है।" }
        val encoded = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        val base = BuildConfig.SUPABASE_URL.trimEnd('/')
        val connection = (URL("$base/storage/v1/object/sign/application-documents/$encoded").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 15000; readTimeout = 20000; doOutput = true
            setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            setRequestProperty("Authorization", "Bearer ${session.accessToken}")
            setRequestProperty("Content-Type", "application/json")
        }
        val body: String
        try {
            connection.outputStream.use { it.write(JSONObject().put("expiresIn", 300).toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) throw IllegalStateException("फाइल का सुरक्षित लिंक नहीं मिला (HTTP $status)")
        } finally { connection.disconnect() }
        val signed = JSONObject(body).optString("signedURL").ifBlank { JSONObject(body).optString("signedUrl") }
        if (signed.isBlank()) throw IllegalStateException("Signed URL नहीं मिला।")
        val full = when {
            signed.startsWith("http") -> signed
            signed.startsWith("/storage/v1/") -> base + signed
            signed.startsWith("/") -> "$base/storage/v1$signed"
            else -> "$base/storage/v1/$signed"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(full)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (mime.isNotBlank()) setDataAndType(Uri.parse(full), mime)
        }
        context.startActivity(intent)
    }
}
