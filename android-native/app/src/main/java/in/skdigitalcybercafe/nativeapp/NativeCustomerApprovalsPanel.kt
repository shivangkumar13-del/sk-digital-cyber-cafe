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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
internal fun NativeCustomerApprovalsPanel(session: AuthSession) {
    var pending by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var busyId by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf("") }
    var detailLoadingId by remember { mutableStateOf("") }
    var detailApps by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var creatorName by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true
        message = ""
        Thread {
            try {
                val data = NativeData.rows(session, "customer_profiles?select=user_id,full_name,mobile,customer_login_id,account_status,created_at,created_by_staff_id&account_status=eq.Pending&order=created_at.asc&limit=100")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    pending = list; loading = false
                    if (expandedId.isNotBlank() && list.none { it.optString("user_id") == expandedId }) {
                        expandedId = ""; detailApps = emptyList(); creatorName = ""
                    }
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    message = e.message ?: "Pending ID सूची नहीं खुली"; failed = true; loading = false
                }
            }
        }.start()
    }

    fun loadDetails(customer: JSONObject) {
        val id = customer.optString("user_id")
        if (id.isBlank()) return
        expandedId = id
        detailLoadingId = id
        detailApps = emptyList()
        creatorName = ""
        Thread {
            try {
                val apps = NativeData.rows(session, "applications?select=id,application_number,service,status,created_at&customer_user_id=eq.$id&order=created_at.desc&limit=100")
                val appList = (0 until apps.length()).mapNotNull { apps.optJSONObject(it) }
                val creatorId = customer.optString("created_by_staff_id")
                val creator = if (creatorId.isNotBlank() && creatorId != "null") {
                    val rows = NativeData.rows(session, "staff_profiles?select=staff_name,staff_code&user_id=eq.$creatorId&limit=1")
                    rows.optJSONObject(0)?.let { "${it.optString("staff_name")} • ${it.optString("staff_code")}" }.orEmpty()
                } else ""
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    if (expandedId == id) {
                        detailApps = appList
                        creatorName = creator
                    }
                    detailLoadingId = ""
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    detailLoadingId = ""
                    message = e.message ?: "Customer विवरण लोड नहीं हुआ"
                    failed = true
                }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { refresh() }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Customer ID Approval", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Approve करने से पहले Customer की पूरी उपलब्ध जानकारी और आवेदन देखें।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { refresh() }, enabled = !loading && busyId.isBlank()) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh")
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (pending.isEmpty() && !loading) Text("कोई Pending Customer ID नहीं है।", color = Color(0xFF65758B))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pending) { customer ->
                val id = customer.optString("user_id")
                val expanded = expandedId == id
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(customer.optString("full_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("मोबाइल: ${customer.optString("mobile")} • Login ID: ${customer.optString("customer_login_id")}", color = Color(0xFF65758B), fontSize = 11.sp)
                        Text("स्थिति: Pending Approval", color = Color(0xFFB7791F), fontSize = 11.sp)
                        OutlinedButton(
                            onClick = { if (expanded) { expandedId = ""; detailApps = emptyList() } else loadDetails(customer) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = detailLoadingId.isBlank()
                        ) { Text(if (expanded) "विवरण बंद करें" else "पूरा Customer विवरण देखें") }
                        if (expanded) {
                            HorizontalDivider()
                            Text("Customer ID: $id", color = Color(0xFF65758B), fontSize = 10.sp)
                            Text("ID बनाई गई: ${customer.optString("created_at").replace("T", " ").take(16)}", color = Color(0xFF65758B), fontSize = 11.sp)
                            val creatorId = customer.optString("created_by_staff_id")
                            Text(
                                if (creatorId.isBlank() || creatorId == "null") "ID बनाई: Admin / सिस्टम" else "बनाने वाले Staff: ${creatorName.ifBlank { if (detailLoadingId == id) "लोड हो रहा है…" else creatorId }}",
                                color = Color(0xFF65758B), fontSize = 11.sp
                            )
                            Text("इस Customer के आवेदन (${detailApps.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            if (detailLoadingId == id) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else if (detailApps.isEmpty()) Text("अभी इस Customer का कोई आवेदन नहीं मिला।", color = Color(0xFF65758B), fontSize = 11.sp)
                            else detailApps.forEach { app ->
                                Surface(color = Color(0xFFF4F7FF), shape = RoundedCornerShape(9.dp)) {
                                    Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("#${app.optString("application_number")} • ${app.optString("service")}", color = Color(0xFF2457C5), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                        Text("स्थिति: ${app.optString("status")} • ${app.optString("created_at").replace("T", " ").take(16)}", color = Color(0xFF65758B), fontSize = 10.sp)
                                    }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                if (busyId.isBlank()) {
                                    busyId = id; message = "ID Approve हो रही है…"; failed = false
                                    Thread {
                                        try {
                                            val response = JSONObject(NativeData.post(session, "functions/v1/staff-customer-accounts",
                                                JSONObject().put("action", "approve").put("user_id", id)))
                                            if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error").ifBlank { "Approval नहीं हुई" })
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                message = "सफल: ${customer.optString("full_name")} की ID Active कर दी गई।"
                                                failed = false; busyId = ""; refresh()
                                            }
                                        } catch (e: Exception) {
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                message = e.message ?: "Approval नहीं हुई"; failed = true; busyId = ""
                                            }
                                        }
                                    }.start()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = busyId.isBlank() && detailLoadingId.isBlank()
                        ) { Text(if (busyId == id) "Approve हो रहा है…" else "Customer ID Approve करें") }
                    }
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
