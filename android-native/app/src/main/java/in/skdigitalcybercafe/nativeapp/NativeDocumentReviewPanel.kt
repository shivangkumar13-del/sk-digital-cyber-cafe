package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
internal fun NativeDocumentReviewPanel(session: AuthSession) {
    val context = LocalContext.current
    var docs by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var busyId by remember { mutableStateOf("") }
    var openingId by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true
        message = ""
        Thread {
            try {
                val data = NativeData.rows(session, "application_documents?select=id,application_id,file_name,file_path,document_type,mime_type,uploader_role,status,created_at,applications(application_number,applicant_name,service)&uploader_role=eq.staff&status=eq.Submitted&order=created_at.asc&limit=100")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { docs = list; loading = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    message = e.message ?: "Review सूची लोड नहीं हुई"; failed = true; loading = false
                }
            }
        }.start()
    }
    LaunchedEffect(session.userId) { refresh() }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Final Document Review", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("पहले Staff की असली फाइल खोलकर जाँचें; Approve होने पर Customer उसे देख सकेगा।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { refresh() }, enabled = !loading && busyId.isBlank()) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (docs.isEmpty() && !loading) Text("कोई Final File समीक्षा के लिए Pending नहीं है।", color = Color(0xFF65758B))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(docs) { doc ->
                val app = doc.optJSONObject("applications")
                val id = doc.optString("id")
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(13.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text("#${app?.optString("application_number")} • ${app?.optString("applicant_name")}", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                        Text("${app?.optString("service")} • ${doc.optString("document_type")}", color = Color(0xFF2457C5), fontSize = 12.sp)
                        Text("${doc.optString("file_name")} • ${doc.optString("mime_type")}", color = Color(0xFF65758B), fontSize = 10.sp)
                        OutlinedButton(
                            onClick = {
                                if (openingId.isBlank() && busyId.isBlank()) {
                                    openingId = id
                                    Thread {
                                        try {
                                            NativeStorage.openPrivateDocument(context, session, doc.optString("file_path"), doc.optString("mime_type"))
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                message = "सुरक्षित फाइल लिंक खोला गया।"; failed = false; openingId = ""
                                            }
                                        } catch (e: Exception) {
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                message = e.message ?: "फाइल नहीं खुली।"; failed = true; openingId = ""
                                            }
                                        }
                                    }.start()
                                }
                            },
                            enabled = openingId.isBlank() && busyId.isBlank() && doc.optString("file_path").isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(if (openingId == id) "फाइल खुल रही है…" else "फाइल देखें / डाउनलोड करें") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (busyId.isBlank()) {
                                        busyId = id
                                        reviewDocument(session, id, true) { ok, text ->
                                            message = text; failed = !ok; busyId = ""
                                            if (ok) refresh()
                                        }
                                    }
                                },
                                enabled = busyId.isBlank() && openingId.isBlank(),
                                modifier = Modifier.weight(1f)
                            ) { Text(if (busyId == id) "जाँच जारी…" else "Approve") }
                            OutlinedButton(
                                onClick = {
                                    if (busyId.isBlank()) {
                                        busyId = id
                                        reviewDocument(session, id, false) { ok, text ->
                                            message = text; failed = !ok; busyId = ""
                                            if (ok) refresh()
                                        }
                                    }
                                },
                                enabled = busyId.isBlank() && openingId.isBlank(),
                                modifier = Modifier.weight(1f)
                            ) { Text("Reject") }
                        }
                    }
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}

private fun reviewDocument(session: AuthSession, id: String, approve: Boolean, done: (Boolean, String) -> Unit) {
    Thread {
        try {
            val body = JSONObject().put("status", if (approve) "Approved" else "Rejected")
                .put("visible_to_customer", approve)
                .put("reviewed_by", session.userId)
                .put("reviewed_at", java.time.Instant.now().toString())
            NativeData.patch(session, "rest/v1/application_documents?id=eq.$id", body)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                done(true, if (approve) "सफल: फाइल Approve हुई; Customer को दिखाई देगी।" else "फाइल Reject कर दी गई।")
            }
        } catch (e: Exception) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(false, e.message ?: "Review नहीं हुई।") }
        }
    }.start()
}
