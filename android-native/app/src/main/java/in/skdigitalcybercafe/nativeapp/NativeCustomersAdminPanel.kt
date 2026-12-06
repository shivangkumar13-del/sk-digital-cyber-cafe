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

@Composable
internal fun NativeCustomersAdminPanel(session: AuthSession) {
    var customers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var applications by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf("") }
    var staffCreator by remember { mutableStateOf("") }
    var editName by remember { mutableStateOf("") }
    var editMobile by remember { mutableStateOf("") }
    var editAddress by remember { mutableStateOf("") }
    var editStatus by remember { mutableStateOf("Active") }
    var saving by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var detailLoading by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun load() {
        loading = true
        Thread {
            try {
                val data = NativeData.rows(session, "customer_profiles?select=user_id,full_name,mobile,address,customer_login_id,account_status,created_at,created_by_staff_id&order=created_at.desc&limit=500")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { customers = list; loading = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "Customer सूची नहीं खुली"; failed = true; loading = false }
            }
        }.start()
    }

    fun loadDetails(id: String) {
        selectedId = id; applications = emptyList(); balance = ""; staffCreator = ""; detailLoading = true
        customers.firstOrNull { it.optString("user_id") == id }?.let { customer ->
            editName = customer.optString("full_name")
            editMobile = customer.optString("mobile")
            editAddress = customer.optString("address")
            editStatus = customer.optString("account_status").ifBlank { "Active" }
        }
        Thread {
            try {
                val a = NativeData.rows(session, "applications?select=id,application_number,service,status,created_at&customer_user_id=eq.$id&order=created_at.desc&limit=100")
                val appList = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                val wallet = JSONObject(NativeData.post(session, "functions/v1/native-wallet", JSONObject().put("action", "summary").put("user_id", id)))
                if (!wallet.optBoolean("success")) throw IllegalStateException(wallet.optString("error"))
                val creatorId = customers.firstOrNull { it.optString("user_id") == id }?.optString("created_by_staff_id").orEmpty()
                val creator = if (creatorId.isBlank() || creatorId == "null") "Admin / सिस्टम" else {
                    val rows = NativeData.rows(session, "staff_profiles?select=staff_name,staff_code&user_id=eq.$creatorId&limit=1")
                    rows.optJSONObject(0)?.let { it.optString("staff_name") + " • " + it.optString("staff_code") } ?: creatorId
                }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    applications = appList; balance = wallet.optString("balance", "0"); staffCreator = creator; detailLoading = false
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "Customer विवरण नहीं खुला"; failed = true; detailLoading = false }
            }
        }.start()
    }

    fun saveCustomer() {
        val id = selectedId
        if (id.isBlank() || saving) return
        if (editName.trim().length < 2 || !editMobile.trim().matches(Regex("[6-9][0-9]{9}"))) {
            notice = "नाम और 10 अंकों का सही मोबाइल नंबर भरें।"; failed = true; return
        }
        saving = true; notice = "Customer विवरण सुरक्षित हो रहे हैं…"; failed = false
        Thread {
            try {
                val response = JSONObject(NativeData.post(session, "functions/v1/admin-customer-management",
                    JSONObject().put("action", "update").put("user_id", id)
                        .put("full_name", editName.trim()).put("mobile", editMobile.trim())
                        .put("address", editAddress.trim()).put("account_status", editStatus)))
                if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error").ifBlank { "Customer अपडेट नहीं हुआ।" })
                val customer = response.optJSONObject("customer") ?: throw IllegalStateException("Updated Customer data नहीं मिला।")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    customers = customers.map { if (it.optString("user_id") == id) customer else it }
                    saving = false; notice = "Customer Profile और Login Details अपडेट हो गईं।"; failed = false
                    loadDetails(id)
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { saving = false; notice = e.message ?: "Customer अपडेट नहीं हुआ।"; failed = true }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { load() }
    val selected = customers.firstOrNull { it.optString("user_id") == selectedId }
    val filtered = customers.filter {
        val q = search.trim()
        q.isBlank() || listOf("full_name", "mobile", "customer_login_id", "account_status").any { key -> it.optString(key).contains(q, true) }
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (selected == null) "Customer Directory" else selected.optString("full_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (selected == null) "सभी Customer की ID और खाते की जानकारी" else "Customer Profile और सेवा इतिहास", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { if (selected == null) load() else loadDetails(selectedId) }, enabled = !loading && !detailLoading && !saving) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        if (selected == null) {
            OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), label = { Text("नाम / मोबाइल / Customer ID खोजें") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
            Text("कुल Customer: ${customers.size} • खोज परिणाम: ${filtered.size}", color = Color(0xFF65758B), fontSize = 11.sp)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(filtered) { person ->
                    Card(onClick = { loadDetails(person.optString("user_id")) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.White)) {
                        Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(person.optString("full_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                            Text("${person.optString("mobile")} • ID: ${person.optString("customer_login_id")}", color = Color(0xFF65758B), fontSize = 11.sp)
                            Text("स्थिति: ${person.optString("account_status")} • ${person.optString("created_at").take(10)}", color = Color(0xFF2457C5), fontSize = 10.sp)
                        }
                    }
                }
            }
            if (filtered.isEmpty() && !loading) Text("कोई Customer नहीं मिला।", color = Color(0xFF65758B))
        } else {
            TextButton(onClick = { selectedId = ""; notice = ""; failed = false }) { Text("← सभी Customer") }
            if (detailLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Customer Profile Edit", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    OutlinedTextField(value = editName, onValueChange = { editName = it.take(100) }, modifier = Modifier.fillMaxWidth(), label = { Text("पूरा नाम") }, singleLine = true)
                    OutlinedTextField(value = editMobile, onValueChange = { editMobile = it.filter(Char::isDigit).take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("मोबाइल नंबर / Login ID") }, singleLine = true)
                    OutlinedTextField(value = editAddress, onValueChange = { editAddress = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("पता") }, minLines = 2)
                    Text("Account Status", color = Color(0xFF65758B), fontSize = 11.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Active", "Pending", "Blocked").forEach { state ->
                            FilterChip(selected = editStatus == state, onClick = { editStatus = state }, label = { Text(state) }, enabled = !saving)
                        }
                    }
                    Text("Customer Login ID: ${selected.optString("customer_login_id")}", color = Color(0xFF65758B), fontSize = 11.sp)
                    Text("ID बनाई: $staffCreator", color = Color(0xFF65758B), fontSize = 11.sp)
                    Text("Registration: ${selected.optString("created_at").replace("T", " ").take(16)}", color = Color(0xFF65758B), fontSize = 11.sp)
                    Button(onClick = { saveCustomer() }, modifier = Modifier.fillMaxWidth(), enabled = !saving && !detailLoading) {
                        Text(if (saving) "Save हो रहा…" else "Customer बदलाव सुरक्षित करें")
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF1FF)), shape = RoundedCornerShape(13.dp)) {
                Column(Modifier.fillMaxWidth().padding(13.dp)) {
                    Text("Wallet Balance", color = Color(0xFF2457C5), fontSize = 11.sp)
                    Text("₹${balance.ifBlank { "—" }}", color = Color(0xFF172B4D), fontWeight = FontWeight.ExtraBold, fontSize = 25.sp)
                }
            }
            Text("आवेदन इतिहास (${applications.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(applications) { app ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text("#${app.optString("application_number")} • ${app.optString("service")}", color = Color(0xFF2457C5), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text("स्थिति: ${app.optString("status")} • ${app.optString("created_at").take(16)}", color = Color(0xFF65758B), fontSize = 10.sp)
                        }
                    }
                }
            }
            if (applications.isEmpty() && !detailLoading) Text("अभी कोई आवेदन दर्ज नहीं है।", color = Color(0xFF65758B))
        }
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
