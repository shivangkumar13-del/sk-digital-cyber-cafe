package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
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
internal fun NativeWalletPanel(session: AuthSession, mode: String) {
    val adminMode = mode == "admin"
    val staffMode = mode == "staff"
    var balance by remember { mutableStateOf("0") }
    var transactions by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var customers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var staffNames by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var reviewingId by remember { mutableStateOf("") }
    var financeRequests by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var referrals by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedUser by remember { mutableStateOf("") }
    var selectedName by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("Admin Recharge") }
    var details by remember { mutableStateOf("") }
    var requestType by remember { mutableStateOf("commission") }
    var menu by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun load(target: String = if (adminMode) selectedUser else session.userId) {
        loading = true
        Thread {
            try {
                if (adminMode && customers.isEmpty()) {
                    val c = NativeData.rows(session, "customer_profiles?select=user_id,full_name,mobile,customer_login_id&order=full_name.asc&limit=200")
                    val list = (0 until c.length()).mapNotNull { c.optJSONObject(it) }
                    val staffData = NativeData.rows(session, "staff_profiles?select=user_id,staff_name,staff_code&order=staff_name.asc&limit=200")
                    val staffMap = (0 until staffData.length()).mapNotNull { staffData.optJSONObject(it) }
                        .associate { it.optString("user_id") to (it.optString("staff_name") + " • " + it.optString("staff_code")) }
                    android.os.Handler(android.os.Looper.getMainLooper()).post { customers = list; staffNames = staffMap }
                }
                val payload = JSONObject().put("action", "summary")
                if (adminMode && target.isNotBlank()) payload.put("user_id", target)
                val data = JSONObject(NativeData.post(session, "functions/v1/native-wallet", payload))
                if (!data.optBoolean("success")) throw IllegalStateException(data.optString("error"))
                val tx = data.optJSONArray("transactions")
                val req = data.optJSONArray("finance_requests")
                val refs = data.optJSONArray("referrals")
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    balance = data.optString("balance", "0")
                    transactions = (0 until (tx?.length() ?: 0)).mapNotNull { tx?.optJSONObject(it) }
                    financeRequests = (0 until (req?.length() ?: 0)).mapNotNull { req?.optJSONObject(it) }
                    referrals = (0 until (refs?.length() ?: 0)).mapNotNull { refs?.optJSONObject(it) }
                    loading = false
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "Wallet डेटा नहीं खुला"; failed = true; loading = false }
            }
        }.start()
    }

    LaunchedEffect(session.userId, mode) { load() }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (adminMode) "Wallet & भुगतान नियंत्रण" else if (staffMode) "मेरी कमाई और खर्च" else "मेरा Wallet", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("1 Coin = ₹1 • सुरक्षित लेन-देन रिकॉर्ड", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { load() }, enabled = !loading) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }

        if (adminMode) {
            Box {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth(), enabled = customers.isNotEmpty()) {
                    Text(selectedName.ifBlank { "Recharge के लिए Customer चुनें" })
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    customers.forEach { p ->
                        DropdownMenuItem(text = { Text("${p.optString("full_name")} • ${p.optString("mobile")}") },
                            onClick = { selectedUser = p.optString("user_id"); selectedName = p.optString("full_name"); menu = false; load(selectedUser) })
                    }
                }
            }
        }

        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF1FF))) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(if (adminMode) "चुने गए Customer का बैलेंस" else "उपलब्ध Wallet Balance", color = Color(0xFF2457C5), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("₹$balance", color = Color(0xFF172B4D), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("1 Coin = ₹1", color = Color(0xFF65758B), fontSize = 11.sp)
            }
        }

        if (adminMode) {
            Text("Admin Recharge (केवल Admin)", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            OutlinedTextField(value = amount, onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("राशि ₹ / Coins") }, singleLine = true)
            OutlinedTextField(value = reason, onValueChange = { reason = it.take(160) }, modifier = Modifier.fillMaxWidth(), label = { Text("Recharge का कारण") }, singleLine = true)
            Button(onClick = {
                val v = amount.toDoubleOrNull()
                if (selectedUser.isBlank() || v == null || v <= 0 || v > 1000000) { message = "Customer और सही राशि चुनें।"; failed = true }
                else if (!busy) {
                    busy = true; message = "Recharge हो रहा है…"; failed = false
                    Thread {
                        try {
                            val response = JSONObject(NativeData.post(session, "functions/v1/native-wallet",
                                JSONObject().put("action", "admin_credit").put("user_id", selectedUser).put("amount", v).put("reason", reason)))
                            if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error"))
                            android.os.Handler(android.os.Looper.getMainLooper()).post { amount = ""; message = "सफल: Wallet Recharge हो गया।"; busy = false; load(selectedUser) }
                        } catch (e: Exception) { android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "Recharge विफल"; failed = true; busy = false } }
                    }.start()
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = !busy && selectedUser.isNotBlank()) { Text("Wallet में पैसे जोड़ें") }

            if (financeRequests.isNotEmpty()) {
                HorizontalDivider()
                Text("Staff के Pending दावे (${financeRequests.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                LazyColumn(Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    items(financeRequests) { req ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("${req.optString("entry_type")} • ₹${req.optString("amount")}", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                                Text("Staff: " + staffNames[req.optString("staff_user_id")].orEmpty().ifBlank { req.optString("staff_user_id") }, color = Color(0xFF2457C5), fontSize = 11.sp)
                                Text(req.optString("note"), color = Color(0xFF65758B), fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val id = req.optString("id")
                                            if (reviewingId.isBlank()) {
                                                reviewingId = id
                                                review(session, id, "approve") { ok, msg ->
                                                    message = msg; failed = !ok; reviewingId = ""
                                                    if (ok) load()
                                                }
                                            }
                                        },
                                        enabled = reviewingId.isBlank()
                                    ) { Text(if (reviewingId == req.optString("id")) "जाँच हो रही…" else "Approve") }
                                    OutlinedButton(
                                        onClick = {
                                            val id = req.optString("id")
                                            if (reviewingId.isBlank()) {
                                                reviewingId = id
                                                review(session, id, "reject") { ok, msg ->
                                                    message = msg; failed = !ok; reviewingId = ""
                                                    if (ok) load()
                                                }
                                            }
                                        },
                                        enabled = reviewingId.isBlank()
                                    ) { Text("Reject") }
                                }
                            }
                        }
                    }
                }
            }
        } else if (staffMode) {
            Text("Commission / Expense अनुरोध", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = requestType == "commission", onClick = { requestType = "commission" }, label = { Text("Commission") })
                FilterChip(selected = requestType == "expense", onClick = { requestType = "expense" }, label = { Text("Expense") })
            }
            OutlinedTextField(value = amount, onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("राशि ₹") }, singleLine = true)
            OutlinedTextField(value = details, onValueChange = { details = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("काम / खर्च का विवरण") }, minLines = 2)
            Button(onClick = {
                val v = amount.toDoubleOrNull()
                if (v == null || v <= 0 || details.trim().length < 2) { message = "राशि और विवरण सही भरें।"; failed = true }
                else if (!busy) {
                    busy = true; message = "Admin को भेजा जा रहा है…"; failed = false
                    Thread {
                        try {
                            val response = JSONObject(NativeData.post(session, "functions/v1/native-wallet",
                                JSONObject().put("action", "staff_request").put("request_type", requestType).put("amount", v).put("details", details.trim())))
                            if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error"))
                            android.os.Handler(android.os.Looper.getMainLooper()).post { amount = ""; details = ""; message = "सफल: Admin Approval के लिए भेज दिया।"; busy = false; load() }
                        } catch (e: Exception) { android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "अनुरोध विफल"; failed = true; busy = false } }
                    }.start()
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("Admin Approval के लिए भेजें") }
            if (financeRequests.isNotEmpty()) {
                HorizontalDivider()
                Text("मेरे पुराने अनुरोध", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                financeRequests.forEach { req ->
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${req.optString("request_type")} • ₹${req.optString("amount")}", color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Text(req.optString("details"), color = Color(0xFF65758B), fontSize = 10.sp)
                            }
                            Text(req.optString("status"), color = if (req.optString("status") == "approved") Color(0xFF159447) else if (req.optString("status") == "rejected") Color(0xFFB42318) else Color(0xFFB7791F), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        }
                    }
                }
            }
        } else {
            Text("Referral Bonus", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            Text("आपके अनुरोध से बना नया Customer पहली सफल Login करेगा तो ₹20 Bonus मिलेगा।", color = Color(0xFF65758B), fontSize = 11.sp)
            referrals.forEach { ref ->
                Text("Referral • ${ref.optString("status")} • ₹${ref.optString("reward_coins")}", color = Color(0xFF65758B), fontSize = 12.sp)
            }
        }

        HorizontalDivider()
        Text("लेन-देन का इतिहास", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
        if (transactions.isEmpty()) Text("अभी कोई लेन-देन नहीं है।", color = Color(0xFF65758B), fontSize = 12.sp)
        LazyColumn(Modifier.heightIn(max = 250.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(transactions) { tx ->
                val credit = tx.optString("direction") == "credit"
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tx.optString("note").ifBlank { tx.optString("category") }, color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(tx.optString("created_at"), color = Color(0xFF65758B), fontSize = 9.sp)
                        }
                        Text((if (credit) "+" else "-") + "₹" + tx.optString("amount"), color = if (credit) Color(0xFF159447) else Color(0xFFB42318), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}

private fun review(session: AuthSession, id: String, decision: String, done: (Boolean, String) -> Unit) {
    Thread {
        try {
            val response = JSONObject(NativeData.post(session, "functions/v1/native-wallet",
                JSONObject().put("action", "admin_review_finance").put("request_id", id).put("decision", decision)))
            if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error"))
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(true, response.optString("message")) }
        } catch (e: Exception) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(false, e.message ?: "Review नहीं हुई") }
        }
    }.start()
}
