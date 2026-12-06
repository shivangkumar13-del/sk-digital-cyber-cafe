package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
internal fun NativeChatOperatorPanel(session: AuthSession, adminMode: Boolean) {
    var threads by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var staff by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var messages by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var selectedStaff by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var newCustomerAddress by remember { mutableStateOf("") }
    var newCustomerPassword by remember { mutableStateOf("") }
    var creatingCustomer by remember { mutableStateOf(false) }
    var operatorName by remember { mutableStateOf(if (adminMode) "Admin" else "Staff") }
    var loading by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun refreshThreads() {
        loading = true
        Thread {
            try {
                val query = if (adminMode)
                    "customer_chat_threads?select=id,customer_name,customer_mobile,status,assigned_staff_id,referred_customer_name,referred_customer_mobile,created_customer_user_id,created_at,last_message_at&order=last_message_at.desc.nullslast&limit=100"
                else
                    "customer_chat_threads?select=id,customer_name,customer_mobile,status,assigned_staff_id,referred_customer_name,referred_customer_mobile,created_at,last_message_at&assigned_staff_id=eq.${session.userId}&order=last_message_at.desc.nullslast&limit=100"
                val data = NativeData.rows(session, query)
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                val staffList = if (adminMode) {
                    val s = NativeData.rows(session, "staff_profiles?select=user_id,staff_name,staff_code&active=eq.true&order=staff_name.asc&limit=100")
                    (0 until s.length()).mapNotNull { s.optJSONObject(it) }
                } else emptyList()
                val profileName = if (adminMode) {
                    val p = NativeData.rows(session, "admin_users?select=display_name&user_id=eq.${session.userId}&limit=1")
                    p.optJSONObject(0)?.optString("display_name").orEmpty().ifBlank { "Admin" }
                } else {
                    val p = NativeData.rows(session, "staff_profiles?select=staff_name&user_id=eq.${session.userId}&limit=1")
                    p.optJSONObject(0)?.optString("staff_name").orEmpty().ifBlank { "Staff" }
                }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    threads = list
                    staff = staffList
                    operatorName = profileName
                    if (selectedId.isBlank() || list.none { it.optString("id") == selectedId }) {
                        selectedId = list.firstOrNull()?.optString("id").orEmpty()
                    }
                    selectedStaff = list.firstOrNull { it.optString("id") == selectedId }?.optString("assigned_staff_id").orEmpty()
                    loading = false
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    notice = e.message ?: "Chat सूची लोड नहीं हुई"; failed = true; loading = false
                }
            }
        }.start()
    }

    fun loadMessages(id: String) {
        if (id.isBlank()) { messages = emptyList(); return }
        Thread {
            try {
                val data = NativeData.rows(session,
                    "customer_chat_messages?select=id,sender_role,sender_user_id,sender_name,message,created_at&thread_id=eq.$id&order=created_at.asc&limit=200")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { messages = list }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    notice = e.message ?: "Messages नहीं खुल पाए"; failed = true
                }
            }
        }.start()
    }

    LaunchedEffect(session.userId, adminMode) {
        refreshThreads()
        while (true) {
            delay(20_000)
            if (!loading && !sending) refreshThreads()
        }
    }
    LaunchedEffect(selectedId) {
        loadMessages(selectedId)
        while (selectedId.isNotBlank()) {
            delay(12_000)
            loadMessages(selectedId)
        }
    }
    val selected = threads.firstOrNull { it.optString("id") == selectedId }
    val assignedName = staff.firstOrNull { it.optString("user_id") == selectedStaff }?.optString("staff_name").orEmpty()

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (adminMode) "ग्राहक सहायता केंद्र" else "मेरी ग्राहक चैट", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (adminMode) "सभी ग्राहक चैट देखें, Staff को सौंपें और जवाब दें।" else "आपको सौंपे गए ग्राहकों को जवाब दें।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { refreshThreads() }, enabled = !loading) { Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color(0xFF2457C5)) }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (threads.isEmpty() && !loading) Text("अभी कोई ग्राहक चैट नहीं है।", color = Color(0xFF65758B), modifier = Modifier.padding(12.dp))
        if (threads.isNotEmpty()) {
            Text("चैट अनुरोध (${threads.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold)
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 190.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(threads) { thread ->
                    val active = thread.optString("id") == selectedId
                    Card(onClick = {
                        selectedId = thread.optString("id")
                        selectedStaff = thread.optString("assigned_staff_id")
                        notice = ""; failed = false
                    }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = if (active) Color(0xFFEAF1FF) else Color.White)) {
                        Column(Modifier.padding(10.dp)) {
                            Text(thread.optString("customer_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(thread.optString("customer_mobile") + " • " + thread.optString("status"), color = Color(0xFF65758B), fontSize = 11.sp)
                            if (!thread.optString("referred_customer_name").isNullOrBlank()) {
                                Text("नया ID अनुरोध: ${thread.optString("referred_customer_name")} • ${thread.optString("referred_customer_mobile")}", color = Color(0xFF159447), fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
            if (selected != null) {
                HorizontalDivider()
                Text("चयनित चैट: ${selected.optString("customer_name")} • ${selected.optString("customer_mobile")}", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                if (!selected.optString("referred_customer_name").isNullOrBlank()) {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF8EF)), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text("नया Customer ID Referral अनुरोध", color = Color(0xFF159447), fontWeight = FontWeight.Bold)
                            Text("नाम: ${selected.optString("referred_customer_name")} • मोबाइल: ${selected.optString("referred_customer_mobile")}", color = Color(0xFF172B4D), fontSize = 12.sp)
                            if (selected.optString("created_customer_user_id").isNotBlank()) {
                                Text("Customer ID बन चुकी है। पहली सफल Login के बाद Referrer को ₹20 Bonus मिलेगा।", color = Color(0xFF159447), fontSize = 11.sp)
                            } else {
                                OutlinedTextField(value = newCustomerAddress, onValueChange = { newCustomerAddress = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("ग्राहक का पता") }, minLines = 2)
                                OutlinedTextField(value = newCustomerPassword, onValueChange = { newCustomerPassword = it.take(72) }, modifier = Modifier.fillMaxWidth(), label = { Text("अस्थायी Password (8+ अक्षर)") }, singleLine = true)
                                Button(onClick = {
                                    if (newCustomerPassword.length < 8) { notice = "Password कम से कम 8 अक्षर का रखें।"; failed = true }
                                    else if (!creatingCustomer) {
                                        creatingCustomer = true; notice = "Customer ID बनाई जा रही है…"; failed = false
                                        Thread {
                                            try {
                                                val payload = JSONObject().put("action", "create")
                                                    .put("full_name", selected.optString("referred_customer_name"))
                                                    .put("mobile", selected.optString("referred_customer_mobile"))
                                                    .put("address", newCustomerAddress.trim())
                                                    .put("password", newCustomerPassword)
                                                    .put("chat_thread_id", selectedId)
                                                val response = JSONObject(NativeData.post(session, "functions/v1/staff-customer-accounts", payload))
                                                if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error").ifBlank { "Customer ID नहीं बनी।" })
                                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                    notice = "सफल: Customer ID ${response.optString("login_id")} बनी। ${response.optString("approval_message")}"; failed = false
                                                    newCustomerAddress = ""; newCustomerPassword = ""; creatingCustomer = false; refreshThreads()
                                                }
                                            } catch (e: Exception) {
                                                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "Customer ID नहीं बनी"; failed = true; creatingCustomer = false }
                                            }
                                        }.start()
                                    }
                                }, modifier = Modifier.fillMaxWidth(), enabled = !creatingCustomer) {
                                    Text(if (creatingCustomer) "ID बन रही है…" else "इस अनुरोध से Customer ID बनाएँ")
                                }
                            }
                        }
                    }
                }
                if (adminMode) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(assignedName.ifBlank { "Staff को असाइन करें" })
                            }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("असाइन हटाएँ") }, onClick = { selectedStaff = ""; menu = false })
                                staff.forEach { person ->
                                    DropdownMenuItem(text = { Text("${person.optString("staff_name")} • ${person.optString("staff_code")}") },
                                        onClick = { selectedStaff = person.optString("user_id"); menu = false })
                                }
                            }
                        }
                        Button(onClick = {
                            Thread {
                                try {
                                    val body = JSONObject().put("assigned_staff_id", if (selectedStaff.isBlank()) JSONObject.NULL else selectedStaff)
                                    NativeData.patch(session, "rest/v1/customer_chat_threads?id=eq.$selectedId", body)
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { notice = "Chat assignment अपडेट हो गया।"; failed = false; refreshThreads() }
                                } catch (e: Exception) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "Assignment अपडेट नहीं हुआ"; failed = true }
                                }
                            }.start()
                        }) { Text("सौंपें") }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = {
                            Thread {
                                try {
                                    NativeData.patch(session, "rest/v1/customer_chat_threads?id=eq.$selectedId",
                                        JSONObject().put("status", if (selected.optString("status") == "Open") "Closed" else "Open"))
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { notice = "Chat status अपडेट हो गया।"; failed = false; refreshThreads() }
                                } catch (e: Exception) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "Status अपडेट नहीं हुआ"; failed = true }
                                }
                            }.start()
                        }) { Text(if (selected.optString("status") == "Open") "Chat बंद करें" else "फिर खोलें") }
                    }
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 120.dp, max = 310.dp),
                    contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(messages) { message ->
                        val mine = message.optString("sender_user_id") == session.userId || message.optString("sender_role") == if (adminMode) "admin" else "staff"
                        Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = if (mine) Color(0xFFEAF1FF) else Color.White)) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(message.optString("sender_name"), color = Color(0xFF2457C5), fontWeight = FontWeight.Bold, fontSize = 10.sp)
                                Text(message.optString("message"), color = Color(0xFF172B4D), fontSize = 13.sp)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = draft, onValueChange = { draft = it.take(4000) }, modifier = Modifier.weight(1f),
                        label = { Text("जवाब लिखें") }, maxLines = 3)
                    IconButton(enabled = draft.isNotBlank() && !sending && selected.optString("status") == "Open",
                        onClick = {
                            val message = draft.trim()
                            sending = true
                            Thread {
                                try {
                                    NativeData.post(session, "rest/v1/customer_chat_messages",
                                        JSONObject().put("thread_id", selectedId)
                                            .put("sender_role", if (adminMode) "admin" else "staff")
                                            .put("sender_user_id", session.userId).put("sender_name", operatorName).put("message", message))
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        draft = ""; sending = false; notice = "संदेश भेज दिया गया।"; failed = false; loadMessages(selectedId)
                                    }
                                } catch (e: Exception) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "संदेश नहीं भेजा गया"; failed = true; sending = false }
                                }
                            }.start()
                        }) { Icon(Icons.Default.Send, contentDescription = "Send", tint = Color(0xFF2457C5)) }
                }
            }
        }
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
