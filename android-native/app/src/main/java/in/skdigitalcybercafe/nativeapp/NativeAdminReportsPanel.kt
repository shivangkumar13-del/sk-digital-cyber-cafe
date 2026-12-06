package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

private data class AdminStaffReport(
    val id: String, val name: String, val code: String, val active: Boolean,
    var total: Int = 0, var completed: Int = 0, var pending: Int = 0, var overdue: Int = 0, var customers: Int = 0
)

@Composable
internal fun NativeAdminReportsPanel(session: AuthSession) {
    var reports by remember { mutableStateOf<List<AdminStaffReport>>(emptyList()) }
    var search by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun load() {
        loading = true
        Thread {
            try {
                val staffData = NativeData.rows(session, "staff_profiles?select=user_id,staff_name,staff_code,active&order=staff_name.asc&limit=500")
                val workData = NativeData.rows(session, "work_assignments?select=id,staff_user_id,status,deadline,created_at&order=created_at.desc&limit=2000")
                val customerData = NativeData.rows(session, "customer_profiles?select=user_id,created_by_staff_id&created_by_staff_id=not.is.null&limit=2000")
                val map = linkedMapOf<String, AdminStaffReport>()
                for (i in 0 until staffData.length()) {
                    val p = staffData.optJSONObject(i) ?: continue
                    val id = p.optString("user_id")
                    map[id] = AdminStaffReport(id, p.optString("staff_name"), p.optString("staff_code"), p.optBoolean("active"))
                }
                val now = System.currentTimeMillis()
                for (i in 0 until workData.length()) {
                    val w = workData.optJSONObject(i) ?: continue
                    val row = map[w.optString("staff_user_id")] ?: continue
                    row.total++
                    val status = w.optString("status").lowercase()
                    if (status in listOf("completed", "done", "approved")) row.completed++
                    else if (status !in listOf("rejected", "cancelled", "canceled")) {
                        row.pending++
                        val deadline = w.optString("deadline")
                        val due = runCatching { java.time.Instant.parse(deadline).toEpochMilli() }.getOrDefault(0L)
                        if (due > 0 && due < now) row.overdue++
                    }
                }
                for (i in 0 until customerData.length()) {
                    val c = customerData.optJSONObject(i) ?: continue
                    map[c.optString("created_by_staff_id")]?.customers = (map[c.optString("created_by_staff_id")]?.customers ?: 0) + 1
                }
                val result = map.values.sortedWith(compareByDescending<AdminStaffReport> { it.total }.thenBy { it.name })
                android.os.Handler(android.os.Looper.getMainLooper()).post { reports = result; loading = false; notice = ""; failed = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { loading = false; notice = e.message ?: "रिपोर्ट लोड नहीं हुई"; failed = true }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { load() }
    val visible = reports.filter { search.isBlank() || it.name.contains(search, true) || it.code.contains(search, true) }
    val active = reports.count { it.active }
    val total = reports.sumOf { it.total }
    val completed = reports.sumOf { it.completed }
    val pending = reports.sumOf { it.pending }
    val overdue = reports.sumOf { it.overdue }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("टीम कार्य रिपोर्ट", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("काम, पूर्णता, लंबित समय-सीमा और बनाए गए Customer IDs", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { load() }, enabled = !loading) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Active Staff" to active.toString(), "कुल काम" to total.toString(), "पूर्ण" to completed.toString()).forEach { pair ->
                Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(11.dp)) {
                    Column(Modifier.padding(9.dp)) {
                        Text(pair.first, color = Color(0xFF65758B), fontSize = 10.sp)
                        Text(pair.second, color = Color(0xFF2457C5), fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(11.dp)) {
                Column(Modifier.padding(9.dp)) { Text("लंबित", color = Color(0xFF65758B), fontSize = 10.sp); Text(pending.toString(), color = Color(0xFFB7791F), fontWeight = FontWeight.Bold, fontSize = 19.sp) }
            }
            Card(Modifier.weight(1f), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(11.dp)) {
                Column(Modifier.padding(9.dp)) { Text("समय-सीमा पार", color = Color(0xFF65758B), fontSize = 10.sp); Text(overdue.toString(), color = Color(0xFFB42318), fontWeight = FontWeight.Bold, fontSize = 19.sp) }
            }
        }
        OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Staff नाम / ID खोजें") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
        Text("कर्मचारी ${visible.size} / ${reports.size}", color = Color(0xFF65758B), fontSize = 11.sp)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(visible) { row ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.name, color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                                Text(row.code, color = Color(0xFF65758B), fontSize = 10.sp)
                            }
                            Text(if (row.active) "Active" else "Inactive", color = if (row.active) Color(0xFF159447) else Color(0xFFB42318), fontWeight = FontWeight.Bold, fontSize = 10.sp)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("काम" to row.total, "पूर्ण" to row.completed, "लंबित" to row.pending, "Late" to row.overdue, "IDs" to row.customers).forEach { item ->
                                Surface(Modifier.weight(1f), color = Color(0xFFF2F6FC), shape = RoundedCornerShape(8.dp)) {
                                    Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(item.second.toString(), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(item.first, color = Color(0xFF65758B), fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (visible.isEmpty() && !loading) Text("कोई रिपोर्ट रिकॉर्ड नहीं मिला।", color = Color(0xFF65758B))
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
