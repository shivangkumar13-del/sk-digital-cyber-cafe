package `in`.skdigitalcybercafe.nativeapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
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

@Composable
internal fun NativeDocumentsPanel(session: AuthSession) {
    val context = LocalContext.current
    var applications by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var finalDocuments by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var menuOpen by remember { mutableStateOf(false) }
    var documentType by remember { mutableStateOf("आधार कार्ड") }
    var notes by remember { mutableStateOf("") }
    var selectedUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var selectedFileName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var uploading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }

    fun loadApplications() {
        loading = true
        Thread {
            try {
                val data = NativeData.rows(
                    session,
                    "applications?select=id,application_number,service,status&customer_user_id=eq.${session.userId}&order=created_at.desc&limit=100"
                )
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    applications = list
                    if (selectedId.isBlank()) selectedId = list.firstOrNull()?.optString("id").orEmpty()
                    loading = false
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    message = e.message ?: "आवेदन सूची लोड नहीं हुई"
                    error = true
                    loading = false
                }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { loadApplications() }
    LaunchedEffect(selectedId) {
        if (selectedId.isNotBlank()) {
            Thread {
                try {
                    val data = NativeData.rows(session, "application_documents?select=id,file_name,file_path,mime_type,document_type,created_at&application_id=eq.$selectedId&visible_to_customer=eq.true&status=eq.Approved&order=created_at.desc&limit=50")
                    val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                    android.os.Handler(android.os.Looper.getMainLooper()).post { finalDocuments = list }
                } catch (_: Exception) { }
            }.start()
        } else finalDocuments = emptyList()
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        selectedUri = uri
        selectedFileName = uri?.lastPathSegment?.substringAfterLast('/') ?: ""
        if (uri == null) message = "कोई फ़ाइल नहीं चुनी गई।"
    }

    val selectedApplication = applications.firstOrNull { it.optString("id") == selectedId }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("आवेदन के दस्तावेज़ जमा करें", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Color(0xFF172B4D))
        Text("अपने आवेदन के लिए PDF, JPG या PNG दस्तावेज़ चुनें। अधिकतम आकार 5 MB है।", fontSize = 12.sp, color = Color(0xFF65758B))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { menuOpen = true }, modifier = Modifier.fillMaxWidth(), enabled = applications.isNotEmpty()) {
                    Text(selectedApplication?.let { "#${it.optString("application_number")} • ${it.optString("service")}" } ?: "आवेदन चुनें")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    applications.forEach { app ->
                        DropdownMenuItem(
                            text = { Text("#${app.optString("application_number")} • ${app.optString("service")}") },
                            onClick = { selectedId = app.optString("id"); menuOpen = false; message = "" }
                        )
                    }
                }
            }
            IconButton(onClick = { loadApplications() }, enabled = !loading) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh applications")
            }
        }
        if (finalDocuments.isNotEmpty()) {
            Text("Admin द्वारा जारी अंतिम फाइलें", color = Color(0xFF159447), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            finalDocuments.forEach { doc ->
                OutlinedButton(onClick = {
                    Thread {
                        try { NativeStorage.openPrivateDocument(context, session, doc.optString("file_path"), doc.optString("mime_type")) }
                        catch (e: Exception) { android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "फाइल नहीं खुली"; error = true } }
                    }.start()
                }, modifier = Modifier.fillMaxWidth()) {
                    Text("${doc.optString("document_type")} • ${doc.optString("file_name")}")
                }
            }
        }
        OutlinedTextField(
            value = documentType,
            onValueChange = { documentType = it.take(80) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("दस्तावेज़ का नाम") },
            singleLine = true
        )
        OutlinedTextField(
            value = notes,
            onValueChange = { notes = it.take(500) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("नोट (वैकल्पिक)") },
            minLines = 2
        )
        OutlinedButton(
            onClick = { picker.launch("*/*") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Default.AttachFile, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (selectedUri == null) "PDF / JPG / PNG फ़ाइल चुनें" else "दूसरी फ़ाइल चुनें")
        }
        if (selectedUri != null) {
            Text("चुनी गई फ़ाइल: $selectedFileName", color = Color(0xFF2457C5), fontSize = 12.sp)
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) {
            Text(message, color = if (error) Color(0xFFB42318) else Color(0xFF159447), fontSize = 12.sp)
        }
        Button(
            onClick = {
                val appId = selectedId
                val uri = selectedUri
                if (appId.isBlank()) { message = "पहले अपना आवेदन चुनें।"; error = true }
                else if (uri == null) { message = "पहले दस्तावेज़ फ़ाइल चुनें।"; error = true }
                else if (documentType.isBlank()) { message = "दस्तावेज़ का नाम लिखें।"; error = true }
                else if (!uploading) {
                    uploading = true
                    message = "दस्तावेज़ सुरक्षित रूप से जमा हो रहा है…"
                    error = false
                    Thread {
                        try {
                            val result = NativeDocumentUpload.uploadCustomerDocument(
                                context, session, appId, uri, documentType.trim(), notes.trim()
                            )
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                message = result
                                selectedUri = null
                                selectedFileName = ""
                                notes = ""
                                uploading = false
                                error = false
                            }
                        } catch (e: Exception) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                message = e.message ?: "दस्तावेज़ अपलोड नहीं हुआ"
                                uploading = false
                                error = true
                            }
                        }
                    }.start()
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !uploading && !loading && selectedUri != null && selectedId.isNotBlank(),
            shape = RoundedCornerShape(12.dp)
        ) {
            if (uploading) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Text("दस्तावेज़ जमा करें")
        }
        if (applications.isEmpty() && !loading) {
            Text("अभी आपके खाते में कोई आवेदन नहीं मिला। पहले नया आवेदन जमा करें।", color = Color(0xFF65758B), fontSize = 12.sp)
        }
    }
}
