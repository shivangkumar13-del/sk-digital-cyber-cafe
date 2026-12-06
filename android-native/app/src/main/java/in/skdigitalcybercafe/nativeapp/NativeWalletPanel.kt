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
    var balance by remember { mutableStateOf("0.00") }
    var transactions by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var customers by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var staff by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var financeRequests by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var referrals by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedUser by remember { mutableStateOf("") }
    var selectedName by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Admin Recharge") }
    var note by remember { mutableStateOf("") }
    var entryType by remember { mutableStateOf("commission") }
    var menu by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun loadWallet(userId: String) {
        if (userId.isBlank()) return
        Thread {
            try {
                val account = NativeData.rows(session, "wallet_accounts?select=balance&user_id=eq.$userId&limit=1")
                val tx = NativeData.rows(session, "wallet_transactions?select=id,amount,direction,category,note,created_at&user_id=eq.$userId&order=created_at.desc&limit=50")
                val b = account.optJSONObject(0)?.optString("balance") ?: "0.00"
                val list = (0 until tx.length()).mapNotNull { tx.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { balance = b; transactions = list }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "Wallet नहीं खुला"; failed = true }
            }
        }.start()
    }

    fun refresh() {
        loading = true
        Thread {
            try {
                if (adminMode) {
                    val c = NativeData.rows(session, "customer_profiles?select=user_id,full_name,mobile,customer_login_id&order=full_name.asc&limit=200")
                    val s = NativeData.rows(session, "staff_profiles?select=user_id,staff_name,mobile,staff_code&active=eq.true&order=staff_name.asc&limit=100")
                    val q = NativeData.rows(session, "staff_finance_requests?select=id,staff_user_id,entry_type,amount,note,status,created_at&status=eq.pending&order=created_at.asc&limit=100")
                    val cl = (0 until c.length()).mapNotNull { c.optJSONObject(it) }
                    val sl = (0 until s.length()).mapNotNull { s.optJSONObject(it) }
                    val ql = (0 until q.length()).mapNotNull { q.optJSONObject(it) }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        customers = cl; staff = sl; financeRequests = ql
                        if (selectedUser.isBlank()) {
                            val first = cl.firstOrNull()
                            selectedUser = first?.optString("user_id").orEmpty()
                            selectedName = first?.optString("full_name").orEmpty()
                        }
                        loading = false
                        loadWallet(selectedUser)
                    }
                } else {
                    val tx = NativeData.rows(session, "wallet_transactions?select=id,amount,direction,category,note,created_at&user_id=eq.${session.userId}&order=created_at.desc&limit=50")
                    val account = NativeData.rows(session, "wallet_accounts?select=balance&user_id=eq.${session.userId}&limit=1")
                    val refs = if (!staffMode) NativeData.rows(session, "customer_referrals?select=id,referred_user_id,status,reward_coins,created_at&referrer_user_id=eq.${session.userId}&order=created_at.desc&limit=50") else null
                    val list = (0 until tx.length()).mapNotNull { tx.optJSONObject(it) }
                    val refList = refs?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it) } } ?: emptyList()
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        balance = account.optJSONObject(0)?.optString("balance") ?: "0.00"
                        transactions = list; referrals = refList; loading = false
                    }
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "Wallet डेटा लोड नहीं हुआ"; failed = true; loading = false }
            }
        }.start()
    }

    LaunchedEffect(session.userId, mode) { refresh() }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (adminMode) "Wallet & भुगतान नियंत्रण" else if (staffMode) "मेरी कमाई और खर्च" else "मेरा Wallet", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text(if (adminMode) "Recharge और Staff के दावे Admin approval से ही होंगे।" else "1 Coin = ₹1 • हर लेन-देन का रिकॉर्ड सुरक्षित है।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { refresh() }, enabled = !loading) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }

        if (adminMode) {
            Box {
                OutlinedButton(onClick = { menu = "user" }, modifier = Modifier.fillMaxWidth(), enabled = customers.isNotEmpty() || staff.isNotEmpty()) {
                    Text(selectedName.ifBlank { "Customer / Staff चुनें" })
                }
                DropdownMenu(expanded = menu == "user", onDismissRequest = { menu = "" }) {
                    customers.forEach { p ->
                        DropdownMenuItem(text = { Text("Customer • ${p.optString("full_name")} • ${p.optString("mobile")}") },
                            onClick = { selectedUser = p.optString("user_id"); selectedName = p.optString("full_name"); menu = ""; loadWallet(selectedUser) })
                    }
                    staff.forEach { p ->
                        DropdownMenuItem(text = { Text("Staff • ${p.optString("staff_name")} • ${p.optString("mobile")}") },
                            onClick = { selectedUser = p.optString("user_id"); selectedName = p.optString("staff_name"); menu = ""; loadWallet(selectedUser) })
                    }
                }
            }
        }

        Card(shape = RoundedCornerShape(18.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFFEAF1FF))) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text(if (adminMode) "चुने गए खाते का बैलेंस" else "उपलब्ध Wallet Balance", color = Color(0xFF2457C5), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text("₹$balance", color = Color(0xFF172B4D), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                Text("1 Coin = ₹1", color = Color(0xFF65758B), fontSize = 11.sp)
            }
        }

        if (adminMode) {
            Text("Admin Recharge", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            OutlinedTextField(value = amount, onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("राशि (₹ / Coins)") }, singleLine = true)
            OutlinedTextField(value = category, onValueChange = { category = it.take(80) }, modifier = Modifier.fillMaxWidth(), label = { Text("कारण") }, singleLine = true)
            OutlinedTextField(value = note, onValueChange = { note = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("नोट (वैकल्पिक)") }, minLines = 2)
            Button(onClick = {
                val value = amount.toBigDecimalOrNull()
                if (selectedUser.isBlank()) { message = "पहले Customer / Staff चुनें।"; failed = true }
                else if (value == null || value <= java.math.BigDecimal.ZERO || value > java.math.BigDecimal("1000000")) { message = "सही Recharge राशि भरें।"; failed = true }
                else if (!busy) {
                    busy = true; failed = false; message = "Wallet Recharge हो रहा है…"
                    Thread {
                        try {
                            NativeData.post(session, "rest/v1/rpc/admin_wallet_credit",
                                JSONObject().put("p_user_id", selectedUser).put("p_amount", value).put("p_category", category).put("p_note", note))
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                amount = ""; note = ""; message = "सफल: Wallet में ₹$value जोड़ दिए गए।"; busy = false; loadWallet(selectedUser)
                            }
                        } catch (e: Exception) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post { message = e.message ?: "Recharge नहीं हुआ"; failed = true; busy = false }
                        }
                    }.start()
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = !busy && !loading && selectedUser.isNotBlank()) { Text(if (busy) "कृपया प्रतीक्षा करें…" else "Wallet में पैसे जोड़ें") }

            if (financeRequests.isNotEmpty()) {
                HorizontalDivider()
                Text("Staff के Pending दावे (${financeRequests.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                LazyColumn(Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(financeRequests) { req ->
                        val person = staff.firstOrNull { it.optString("user_id") == req.optString("staff_user_id") }
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text("${person?.optString("staff_name").orEmpty()} • ${req.optString("entry_type")} • ₹${req.optString("amount")}", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                                Text(req.optString("note"), color = Color(0xFF65758B), fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { reviewFinance(session, req.optString("id"), "approved", "") { ok, msg -> message = msg; failed = !ok; if (ok) refresh() } }) { Text("Approve") }
                                    OutlinedButton(onClick = { reviewFinance(session, req.optString("id"), "rejected", "Admin द्वारा अस्वीकृत") { ok, msg -> message = msg; failed = !ok; if (ok) refresh() } }) { Text("Reject") }
                                }
                            }
                        }
                    }
                }
            }
        } else if (staffMode) {
            Text("Commission / Expense अनुरोध", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = entryType == "commission", onClick = { entryType = "commission" }, label = { Text("Commission") })
                FilterChip(selected = entryType == "expense", onClick = { entryType = "expense" }, label = { Text("Expense") })
            }
            OutlinedTextField(value = amount, onValueChange = { amount = it.filter { ch -> ch.isDigit() || ch == '.' }.take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("राशि (₹)") }, singleLine = true)
            OutlinedTextField(value = note, onValueChange = { note = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("काम / खर्च का विवरण") }, minLines = 2)
            Button(onClick = {
                val value = amount.toBigDecimalOrNull()
                if (value == null || value <= java.math.BigDecimal.ZERO || note.trim().length < 2) { message = "राशि और विवरण सही भरें।"; failed = true }
                else if (!busy) {
                    busy = true; message = "अनुरोध Admin को भेजा जा रहा है…"; failed = false
                    Thread {
                        try {
                            NativeData.post(session, "rest/v1/staff_finance_requests",
                                JSONObject().put("staff_user_id", session.userId).put("entry_type", entryType).put("amount", value).put("note", note.trim()))
                            android.os.Handler(android.os.Looper.getMainLooper()).post { amount = ""; note = ""; busy = false; message = "सफल: Admin approval के लिए भेज दिया गया।"; refresh() }
                        } catch (e: Exception) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; message = e.message ?: "अनुरोध नहीं भेजा गया"; failed = true }
                        }
                    }.start()
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text(if (busy) "भेजा जा रहा है…" else "Admin Approval के लिए भेजें") }
        } else {
            Text("Referral Bonus", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            Text("नए Customer की पहली सफल Login के बाद ₹20 Bonus Wallet में आएगा।", color = Color(0xFF65758B), fontSize = 11.sp)
            referrals.forEach { ref ->
                Text("Referral • ${ref.optString("status")} • ₹${ref.optString("reward_coins")}", color = Color(0xFF65758B), fontSize = 12.sp)
            }
        }

        HorizontalDivider()
        Text("लेन-देन का इतिहास", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
        if (transactions.isEmpty()) Text("अभी कोई Wallet लेन-देन नहीं है।", color = Color(0xFF65758B), fontSize = 12.sp)
        LazyColumn(Modifier.heightIn(max = 260.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(transactions) { tx ->
                val credit = tx.optString("direction") == "credit"
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(tx.optString("category"), color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Text(tx.optString("note"), color = Color(0xFF65758B), fontSize = 10.sp)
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

private fun reviewFinance(session: AuthSession, id: String, decision: String, note: String, done: (Boolean, String) -> Unit) {
    Thread {
        try {
            NativeData.post(session, "rest/v1/rpc/admin_review_staff_finance_request",
                JSONObject().put("p_request_id", id).put("p_decision", decision).put("p_admin_note", note))
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(true, if (decision == "approved") "Staff का दावा Approve हुआ और Wallet credit किया गया।" else "Staff का दावा Reject कर दिया गया।") }
        } catch (e: Exception) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { done(false, e.message ?: "Review पूरा नहीं हुआ।") }
        }
    }.start()
}
