package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
internal fun NativeAdminApplicationsPanel(session: AuthSession) {
    val context = LocalContext.current
    var applications by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var documents by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("सभी") }
    var loading by remember { mutableStateOf(false) }
    var openingId by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true
        Thread {
            try {
                val data = NativeData.rows(session, "applications?select=id,application_number,applicant_name,mobile,service,address,status,created_at,customer_user_id&order=created_at.desc&limit=500")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { applications = list; loading = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "आवेदन सूची नहीं खुली"; failed = true; loading = false }
            }
        }.start()
    }

    fun loadDocuments(id: String) {
        if (id.isBlank()) { documents = emptyList(); return }
        loading = true
        Thread {
            try {
                val data = NativeData.rows(session, "application_documents?select=id,file_name,file_path,mime_type,document_type,status,uploader_role,created_at&application_id=eq.$id&order=created_at.asc&limit=200")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { documents = list; loading = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "आवेदन के दस्तावेज़ नहीं खुले"; failed = true; loading = false }
            }
        }.start()
    }

    LaunchedEffect(session.userId) {
        refresh()
        while (true) {
            delay(30_000)
            if (selectedId.isBlank() && !loading) refresh()
        }
    }
    LaunchedEffect(selectedId) { if (selectedId.isNotBlank()) loadDocuments(selectedId) }
    val selected = applications.firstOrNull { it.optString("id") == selectedId }
    val filtered = applications.filter { app ->
        val status = app.optString("status")
        val matchesStatus = when (filter) {
            "Pending" -> status.contains("pending", true) || status.contains("submitted", true)
            "चल रहे" -> status.contains("progress", true) || status.contains("assigned", true)
            "पूर्ण" -> status.contains("done", true) || status.contains("complete", true)
            else -> true
        }
        val query = search.trim()
        matchesStatus && (query.isBlank() || listOf("application_number", "applicant_name", "mobile", "service", "status")
            .any { app.optString(it).contains(query, true) })
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected != null) {
                IconButton(onClick = { selectedId = ""; documents = emptyList(); notice = "" }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                }
            }
            Column(Modifier.weight(1f)) {
                Text(if (selected == null) "सभी आवेदन" else "आवेदन #${selected.optString("application_number")}", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (selected == null) "आवेदन खोलकर ग्राहक विवरण और सभी जमा दस्तावेज़ देखें।" else "ग्राहक विवरण, स्थिति और संलग्न फाइलें", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { if (selected == null) refresh() else loadDocuments(selectedId) }, enabled = !loading) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (selected == null) {
            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, label = { Text("आवेदन संख्या / नाम / मोबाइल / सेवा खोजें") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) })
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("सभी", "Pending", "चल रहे", "पूर्ण").forEach { item ->
                    FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item) })
                }
            }
            Text("कुल ${filtered.size} आवेदन", color = Color(0xFF65758B), fontSize = 11.sp)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(filtered) { app ->
                    Card(onClick = { selectedId = app.optString("id"); notice = ""; failed = false },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("#${app.optString("application_number")} • ${app.optString("applicant_name")}", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                            Text("${app.optString("service")} • ${app.optString("mobile")}", color = Color(0xFF65758B), fontSize = 11.sp)
                            Text("स्थिति: ${app.optString("status")} • ${app.optString("created_at").replace("T", " ").take(16)}",
                                color = Color(0xFF2457C5), fontSize = 10.sp)
                        }
                    }
                }
            }
            if (filtered.isEmpty() && !loading) Text("इस खोज / Filter में कोई आवेदन नहीं मिला।", color = Color(0xFF65758B))
        } else {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(selected.optString("applicant_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("मोबाइल: ${selected.optString("mobile")}", color = Color(0xFF65758B), fontSize = 12.sp)
                    Text("सेवा: ${selected.optString("service")}", color = Color(0xFF65758B), fontSize = 12.sp)
                    Text("पता: ${selected.optString("address")}", color = Color(0xFF65758B), fontSize = 12.sp)
                    Text("Customer ID: ${selected.optString("customer_user_id")}", color = Color(0xFF65758B), fontSize = 10.sp)
                    Text("आवेदन समय: ${selected.optString("created_at").replace("T", " ").take(16)}", color = Color(0xFF65758B), fontSize = 11.sp)
                    Text("वर्तमान स्थिति: ${selected.optString("status")}", color = Color(0xFF2457C5), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                }
            }
            Text("संलग्न दस्तावेज़ / Staff की अंतिम फाइलें (${documents.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(documents) { doc ->
                    val id = doc.optString("id")
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(11.dp)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(doc.optString("document_type").ifBlank { doc.optString("file_name") }, color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold)
                            Text("${doc.optString("file_name")} • ${doc.optString("uploader_role")} • ${doc.optString("status")}", color = Color(0xFF65758B), fontSize = 10.sp)
                            OutlinedButton(
                                onClick = {
                                    if (openingId.isBlank()) {
                                        openingId = id
                                        Thread {
                                            try {
                                                NativeStorage.openPrivateDocument(context, session, doc.optString("file_path"), doc.optString("mime_type"))
                                                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = "फाइल खोल दी गई।"; failed = false; openingId = "" }
                                            } catch (e: Exception) {
                                                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "फाइल नहीं खुली"; failed = true; openingId = "" }
                                            }
                                        }.start()
                                    }
                                },
                                enabled = openingId.isBlank() && doc.optString("file_path").isNotBlank(),
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(if (openingId == id) "फाइल खुल रही है…" else "फाइल देखें / डाउनलोड करें") }
                        }
                    }
                }
            }
            if (documents.isEmpty() && !loading) Text("इस आवेदन में अभी कोई दस्तावेज़ नहीं मिला।", color = Color(0xFF65758B))
        }
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
