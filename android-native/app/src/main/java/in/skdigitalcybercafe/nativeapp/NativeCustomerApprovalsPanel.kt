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
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true
        Thread {
            try {
                val data = NativeData.rows(session, "customer_profiles?select=user_id,full_name,mobile,customer_login_id,account_status,created_at,created_by_staff_id&account_status=eq.Pending&order=created_at.asc&limit=100")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { pending = list; loading = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "Pending ID सूची नहीं खुली"; failed = true; loading = false }
            }
        }.start()
    }
    LaunchedEffect(session.userId) { refresh() }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Customer ID Approval", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Staff द्वारा बनाई गई ID जाँचकर Active करें।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { refresh() }, enabled = !loading) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (pending.isEmpty() && !loading) Text("कोई Pending Customer ID नहीं है।", color = Color(0xFF65758B))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(pending) { customer ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(customer.optString("full_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                        Text("मोबाइल: ${customer.optString("mobile")} • Login ID: ${customer.optString("customer_login_id")}", color = Color(0xFF65758B), fontSize = 11.sp)
                        Text("स्थिति: Pending Approval", color = Color(0xFFB7791F), fontSize = 11.sp)
                        Button(onClick = {
                            val id = customer.optString("user_id")
                            if (busyId.isBlank()) {
                                busyId = id; message = "ID Approve हो रही है…"; failed = false
                                Thread {
                                    try {
                                        val response = JSONObject(NativeData.post(session, "functions/v1/staff-customer-accounts",
                                            JSONObject().put("action", "approve").put("user_id", id)))
                                        if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error").ifBlank { "Approval नहीं हुई" })
                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                            message = "सफल: ${customer.optString("full_name")} की ID Active कर दी गई।"; failed = false; busyId = ""; refresh()
                                        }
                                    } catch (e: Exception) {
                                        android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "Approval नहीं हुई"; failed = true; busyId = "" }
                                    }
                                }.start()
                            }
                        }, modifier = Modifier.fillMaxWidth(), enabled = busyId.isBlank()) {
                            Text(if (busyId == customer.optString("user_id")) "Approve हो रहा है…" else "Customer ID Approve करें")
                        }
                    }
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
