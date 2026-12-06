package `in`.skdigitalcybercafe.nativeapp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@Composable
internal fun NativeRegisterPanel(session: AuthSession) {
    val context = LocalContext.current
    var applications by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var documents by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var generating by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun loadApplications() {
        loading = true
        Thread {
            try {
                val data = NativeData.rows(session, "applications?select=id,application_number,applicant_name,mobile,service,address,status,created_at&order=created_at.desc&limit=200")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    applications = list
                    if (selectedId.isBlank()) selectedId = list.firstOrNull()?.optString("id").orEmpty()
                    loading = false
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "आवेदन लोड नहीं हुए"; failed = true; loading = false }
            }
        }.start()
    }

    fun loadDocuments(appId: String) {
        if (appId.isBlank()) { documents = emptyList(); return }
        loading = true
        Thread {
            try {
                val data = NativeData.rows(session, "application_documents?select=id,file_name,file_path,mime_type,file_size,document_type,notes,status,uploader_role,created_at&application_id=eq.$appId&order=created_at.asc&limit=100")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { documents = list; loading = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "दस्तावेज़ सूची नहीं खुली"; failed = true; loading = false }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { loadApplications() }
    LaunchedEffect(selectedId) { loadDocuments(selectedId) }
    val selected = applications.firstOrNull { it.optString("id") == selectedId }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("डिजिटल आवेदन रजिस्टर", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("आवेदन नंबर चुनें; ग्राहक और Staff के दस्तावेज़ एक PDF में प्रिंट करें।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { loadApplications() }, enabled = !loading) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        Box {
            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth(), enabled = applications.isNotEmpty()) {
                Text(selected?.let { "#${it.optString("application_number")} • ${it.optString("applicant_name")}" } ?: "आवेदन नंबर चुनें")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                applications.forEach { app ->
                    DropdownMenuItem(text = { Text("#${app.optString("application_number")} • ${app.optString("applicant_name")} — ${app.optString("service")}") },
                        onClick = { selectedId = app.optString("id"); menu = false; message = "" })
                }
            }
        }
        if (selected != null) {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("आवेदन #${selected.optString("application_number")}", color = Color(0xFF2457C5), fontWeight = FontWeight.Bold)
                    Text("नाम: ${selected.optString("applicant_name")} • मोबाइल: ${selected.optString("mobile")}", color = Color(0xFF172B4D), fontSize = 12.sp)
                    Text("सेवा: ${selected.optString("service")} • स्थिति: ${selected.optString("status")}", color = Color(0xFF65758B), fontSize = 12.sp)
                    Text("पता: ${selected.optString("address")}", color = Color(0xFF65758B), fontSize = 11.sp)
                }
            }
        }
        Text("दस्तावेज़ और Staff की अंतिम फाइलें (${documents.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(documents) { doc ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        Text(doc.optString("document_type").ifBlank { doc.optString("file_name") }, color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("${doc.optString("file_name")} • ${doc.optString("uploader_role")} • ${doc.optString("status")}", color = Color(0xFF65758B), fontSize = 10.sp)
                    }
                }
            }
        }
        if (documents.isEmpty() && !loading && selectedId.isNotBlank()) Text("इस आवेदन में अभी कोई दस्तावेज़ दर्ज नहीं है।", color = Color(0xFF65758B), fontSize = 12.sp)
        if (message.isNotBlank()) Text(message, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 12.sp)
        Button(
            onClick = {
                val app = selected
                if (app == null) { message = "पहले आवेदन चुनें।"; failed = true }
                else if (!generating) {
                    generating = true; message = "PDF तैयार हो रही है…"; failed = false
                    Thread {
                        try {
                            val file = createRegisterPdf(context, session, app, documents)
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                generating = false; message = "PDF तैयार है। Print preview खुल रहा है।"; printRegister(context, file)
                            }
                        } catch (e: Exception) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post { generating = false; message = e.message ?: "PDF नहीं बनी"; failed = true }
                        }
                    }.start()
                }
            },
            modifier = Modifier.fillMaxWidth(), enabled = selected != null && !loading && !generating,
            shape = RoundedCornerShape(12.dp)
        ) {
            if (generating) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else { Icon(Icons.Default.Print, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("पूरा रजिस्टर PDF / Print करें") }
        }
    }
}

private fun createRegisterPdf(context: Context, session: AuthSession, app: JSONObject, docs: List<JSONObject>): File {
    val pdf = PdfDocument()
    val width = 595
    val height = 842
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f; isFakeBoldText = true; color = android.graphics.Color.rgb(36, 87, 197) }
    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13f; color = android.graphics.Color.rgb(23, 43, 77) }
    val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10f; color = android.graphics.Color.DKGRAY }
    var pageNo = 1

    fun newPage(heading: String): Pair<PdfDocument.Page, Canvas> {
        val info = PdfDocument.PageInfo.Builder(width, height, pageNo++).create()
        val page = pdf.startPage(info)
        page.canvas.drawText("SK DIGITAL CYBER CAFE", 36f, 42f, titlePaint)
        page.canvas.drawText(heading, 36f, 72f, textPaint)
        page.canvas.drawLine(36f, 88f, 559f, 88f, Paint().apply { color = android.graphics.Color.LTGRAY; strokeWidth = 1f })
        return page to page.canvas
    }

    var (summaryPage, canvas) = newPage("DIGITAL APPLICATION REGISTER")
    var y = 125f
    val summary = listOf(
        "Application Number: #${app.optString("application_number")}",
        "Applicant Name: ${app.optString("applicant_name")}",
        "Mobile: ${app.optString("mobile")}",
        "Service / Scheme: ${app.optString("service")}",
        "Current Status: ${app.optString("status")}",
        "Address: ${app.optString("address")}",
        "Application Date: ${app.optString("created_at")}",
        "Total attached documents: ${docs.size}"
    )
    summary.forEach { line -> canvas.drawText(line.take(95), 42f, y, textPaint); y += 28f }
    y += 18f
    canvas.drawText("DOCUMENT INDEX", 42f, y, titlePaint); y += 32f
    docs.forEachIndexed { i, doc ->
        canvas.drawText("${i + 1}. ${doc.optString("document_type")} | ${doc.optString("file_name")} | ${doc.optString("uploader_role")} | ${doc.optString("status")}".take(100), 42f, y, smallPaint)
        y += 18f
        if (y > 790f) {
            pdf.finishPage(summaryPage)
            val next = newPage("DOCUMENT INDEX (continued)")
            summaryPage = next.first; canvas = next.second; y = 125f
        }
    }
    pdf.finishPage(summaryPage)

    docs.forEach { doc ->
        val fileName = doc.optString("file_name").ifBlank { doc.optString("document_type") }
        try {
            val bytes = downloadPrivateDocument(session, doc.optString("file_path"))
            when {
                doc.optString("mime_type").startsWith("image/") -> {
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?: throw IllegalStateException("Image file नहीं खुली")
                    drawBitmapPages(pdf, bitmap, fileName, doc, width, height, pageNo).also { pageNo += it }
                    bitmap.recycle()
                }
                doc.optString("mime_type") == "application/pdf" -> {
                    val source = File(context.cacheDir, "register_source_${System.nanoTime()}.pdf")
                    source.writeBytes(bytes)
                    val pfd = ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY)
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { sourcePage ->
                                val bitmap = Bitmap.createBitmap(sourcePage.width.coerceAtMost(1600), sourcePage.height.coerceAtMost(2200), Bitmap.Config.ARGB_8888)
                                sourcePage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                drawBitmapPages(pdf, bitmap, "$fileName (Page ${i + 1})", doc, width, height, pageNo).also { pageNo += it }
                                bitmap.recycle()
                            }
                        }
                    }
                    pfd.close(); source.delete()
                }
                else -> throw IllegalStateException("Unsupported document type")
            }
        } catch (e: Exception) {
            val (page, c) = newPage("ATTACHMENT: $fileName")
            c.drawText("Document: $fileName".take(85), 42f, 130f, textPaint)
            c.drawText("Type: ${doc.optString("mime_type")}", 42f, 160f, textPaint)
            c.drawText("Status: ${doc.optString("status")}", 42f, 190f, textPaint)
            c.drawText("File preview unavailable: ${e.message.orEmpty()}".take(85), 42f, 230f, smallPaint)
            pdf.finishPage(page)
        }
    }
    val output = File(context.cacheDir, "SK-Digital-Register-${app.optString("application_number")}.pdf")
    FileOutputStream(output).use { pdf.writeTo(it) }
    pdf.close()
    return output
}

private fun drawBitmapPages(pdf: PdfDocument, bitmap: Bitmap, name: String, doc: JSONObject, width: Int, height: Int, pageNumber: Int): Int {
    val page = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, pageNumber).create())
    val c = page.canvas
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    c.drawText("SK DIGITAL CYBER CAFE", 36f, 42f, Paint(paint).apply { textSize = 18f; isFakeBoldText = true; color = android.graphics.Color.rgb(36, 87, 197) })
    c.drawText(name.take(75), 36f, 70f, Paint(paint).apply { textSize = 11f; color = android.graphics.Color.DKGRAY })
    c.drawText("Type: ${doc.optString("document_type")} • By: ${doc.optString("uploader_role")} • ${doc.optString("status")}".take(90), 36f, 88f, Paint(paint).apply { textSize = 9f; color = android.graphics.Color.DKGRAY })
    val target = RectF(36f, 110f, 559f, 806f)
    val scale = minOf(target.width() / bitmap.width, target.height() / bitmap.height)
    val w = bitmap.width * scale
    val h = bitmap.height * scale
    val dst = RectF(target.centerX() - w / 2, target.centerY() - h / 2, target.centerX() + w / 2, target.centerY() + h / 2)
    c.drawBitmap(bitmap, null, dst, paint)
    pdf.finishPage(page)
    return 1
}

private fun downloadPrivateDocument(session: AuthSession, path: String): ByteArray {
    require(path.isNotBlank()) { "Storage path खाली है" }
    val encoded = path.split("/").joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    val base = BuildConfig.SUPABASE_URL.trimEnd('/')
    val signConnection = (URL("$base/storage/v1/object/sign/application-documents/$encoded").openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"; connectTimeout = 15000; readTimeout = 25000; doOutput = true
        setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
        setRequestProperty("Authorization", "Bearer ${session.accessToken}")
        setRequestProperty("Content-Type", "application/json")
    }
    val signBody: String
    try {
        signConnection.outputStream.use { it.write(JSONObject().put("expiresIn", 300).toString().toByteArray(StandardCharsets.UTF_8)) }
        val status = signConnection.responseCode
        val stream = if (status in 200..299) signConnection.inputStream else signConnection.errorStream
        signBody = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (status !in 200..299) throw IllegalStateException("Secure file access नहीं मिला (HTTP $status)")
    } finally { signConnection.disconnect() }
    val signed = JSONObject(signBody).optString("signedURL").ifBlank { JSONObject(signBody).optString("signedUrl") }
    if (signed.isBlank()) throw IllegalStateException("Storage signed URL नहीं मिला")
    val fullUrl = when {
        signed.startsWith("http") -> signed
        signed.startsWith("/storage/v1/") -> base + signed
        signed.startsWith("/") -> "$base/storage/v1$signed"
        else -> "$base/storage/v1/$signed"
    }
    val connection = (URL(fullUrl).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15000; readTimeout = 30000
        setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
    }
    try {
        val status = connection.responseCode
        if (status !in 200..299) throw IllegalStateException("Private file डाउनलोड नहीं हुई (HTTP $status)")
        return connection.inputStream.use { it.readBytes() }
    } finally { connection.disconnect() }
}

private fun printRegister(context: Context, file: File) {
    val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
    manager.print("SK Digital Register", object : PrintDocumentAdapter() {
        override fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?, cancellationSignal: android.os.CancellationSignal?,
            callback: LayoutResultCallback, extras: android.os.Bundle?) {
            if (cancellationSignal?.isCanceled == true) { callback.onLayoutCancelled(); return }
            val info = PrintDocumentInfo.Builder(file.name).setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN).build()
            callback.onLayoutFinished(info, true)
        }
        override fun onWrite(pages: Array<out android.print.PageRange>?, destination: ParcelFileDescriptor,
            cancellationSignal: android.os.CancellationSignal?, callback: WriteResultCallback) {
            try {
                if (cancellationSignal?.isCanceled == true) { callback.onWriteCancelled(); return }
                FileInputStream(file).use { input -> ParcelFileDescriptor.AutoCloseOutputStream(destination).use { output -> input.copyTo(output) } }
                callback.onWriteFinished(arrayOf(android.print.PageRange.ALL_PAGES))
            } catch (e: Exception) { callback.onWriteFailed(e.message) }
        }
    }, PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4)
        .setResolution(PrintAttributes.Resolution("skdigital", "SK Digital", 300, 300))
        .setMinMargins(PrintAttributes.Margins.NO_MARGINS).build())
}
