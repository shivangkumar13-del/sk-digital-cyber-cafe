package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
internal fun NativeServiceCatalogPanel(session: AuthSession) {
    var services by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var requirements by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var fees by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var section by remember { mutableStateOf("services") }
    var selectedId by remember { mutableStateOf("") }
    var selectedName by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var active by remember { mutableStateOf(true) }
    var governmentFee by remember { mutableStateOf("0") }
    var platformFee by remember { mutableStateOf("0") }
    var staffCompensation by remember { mutableStateOf("0") }
    var adminWorkIncome by remember { mutableStateOf("0") }
    var platformRetained by remember { mutableStateOf("0") }
    var newServiceName by remember { mutableStateOf("") }
    var newServiceDescription by remember { mutableStateOf("") }
    var newDocService by remember { mutableStateOf("") }
    var newDocName by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true
        Thread {
            try {
                val s = NativeData.rows(session, "services?select=id,name,description,active,sort_order&order=sort_order.asc,name.asc&limit=300")
                val d = NativeData.rows(session, "application_required_documents?select=id,service_name,document_name,is_required,active,sort_order&order=service_name.asc,sort_order.asc&limit=500")
                val f = NativeData.rows(session, "service_fee_settings?select=id,service_name,government_fee,platform_fee,staff_compensation,admin_work_income,platform_retained,effective_from,effective_to&effective_to=is.null&order=service_name.asc&limit=300")
                val sl = (0 until s.length()).mapNotNull { s.optJSONObject(it) }
                val dl = (0 until d.length()).mapNotNull { d.optJSONObject(it) }
                val fl = (0 until f.length()).mapNotNull { f.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    services = sl; requirements = dl; fees = fl; loading = false
                    val current = sl.firstOrNull { it.optString("id") == selectedId }
                    if (current != null) {
                        selectedId = current.optString("id")
                        selectedName = current.optString("name")
                        description = current.optString("description")
                        active = current.optBoolean("active", true)
                        val fee = fl.firstOrNull { it.optString("service_name").equals(selectedName, true) }
                        governmentFee = fee?.optString("government_fee")?.ifBlank { "0" } ?: "0"
                        platformFee = fee?.optString("platform_fee")?.ifBlank { "0" } ?: "0"
                        staffCompensation = fee?.optString("staff_compensation")?.ifBlank { "0" } ?: "0"
                        adminWorkIncome = fee?.optString("admin_work_income")?.ifBlank { "0" } ?: "0"
                        platformRetained = fee?.optString("platform_retained")?.ifBlank { "0" } ?: "0"
                    }
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    notice = e.message ?: "सेवा सूची लोड नहीं हुई"; failed = true; loading = false
                }
            }
        }.start()
    }

    fun runRequest(successText: String, request: () -> Unit) {
        if (busy) return
        busy = true; notice = "कृपया प्रतीक्षा करें…"; failed = false
        Thread {
            try {
                request()
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    busy = false; notice = successText; failed = false; refresh()
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    busy = false; notice = e.message ?: "कार्रवाई पूरी नहीं हुई"; failed = true
                }
            }
        }.start()
    }

    fun feeFor(name: String): JSONObject? = fees.firstOrNull { it.optString("service_name").equals(name, true) }

    fun selectService(item: JSONObject) {
        selectedId = item.optString("id")
        selectedName = item.optString("name")
        description = item.optString("description")
        active = item.optBoolean("active", true)
        val fee = feeFor(selectedName)
        governmentFee = fee?.optString("government_fee")?.ifBlank { "0" } ?: "0"
        platformFee = fee?.optString("platform_fee")?.ifBlank { "0" } ?: "0"
        staffCompensation = fee?.optString("staff_compensation")?.ifBlank { "0" } ?: "0"
        adminWorkIncome = fee?.optString("admin_work_income")?.ifBlank { "0" } ?: "0"
        platformRetained = fee?.optString("platform_retained")?.ifBlank { "0" } ?: "0"
    }

    LaunchedEffect(session.userId) { refresh() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("सेवा और दस्तावेज़ प्रबंधन", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Live database के मौजूदा Service और Fee records पर आधारित", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { refresh() }, enabled = !loading && !busy) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = section == "services", onClick = { section = "services" }, label = { Text("सेवाएँ (${services.size})") })
            FilterChip(selected = section == "documents", onClick = { section = "documents" }, label = { Text("जरूरी दस्तावेज़ (${requirements.size})") })
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())

        if (section == "services") {
            Text("मौजूदा सेवाएँ", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            services.forEach { item ->
                val fee = feeFor(item.optString("name"))
                Card(
                    onClick = { selectService(item) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(11.dp),
                    colors = CardDefaults.cardColors(containerColor = if (selectedId == item.optString("id")) Color(0xFFEAF1FF) else Color.White)
                ) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.optString("name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                        Text(item.optString("description"), color = Color(0xFF65758B), fontSize = 10.sp)
                        Text(
                            "सरकारी फीस ₹${fee?.optString("government_fee") ?: "—"} • Platform फीस ₹${fee?.optString("platform_fee") ?: "—"} • ${if (item.optBoolean("active")) "Active" else "Inactive"}",
                            color = Color(0xFF2457C5), fontSize = 10.sp
                        )
                    }
                }
            }
            HorizontalDivider()
            Text(if (selectedId.isBlank()) "नई सेवा जोड़ें" else "चुनी गई सेवा: $selectedName", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            if (selectedId.isBlank()) {
                OutlinedTextField(value = newServiceName, onValueChange = { newServiceName = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("सेवा का नाम") }, singleLine = true)
                OutlinedTextField(value = newServiceDescription, onValueChange = { newServiceDescription = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("विवरण") }, minLines = 2)
                Button(onClick = {
                    if (newServiceName.trim().length < 2) { notice = "सेवा का नाम सही भरें।"; failed = true }
                    else runRequest("नई सेवा जोड़ दी गई। अब उसे चुनकर Fee सेट करें।") {
                        NativeData.post(session, "rest/v1/services", JSONObject()
                            .put("name", newServiceName.trim()).put("description", newServiceDescription.trim())
                            .put("active", true).put("sort_order", services.size + 1))
                        android.os.Handler(android.os.Looper.getMainLooper()).post { newServiceName = ""; newServiceDescription = "" }
                    }
                }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("नई सेवा जोड़ें") }
            } else {
                Text("सेवा का नाम: $selectedName", color = Color(0xFF65758B), fontSize = 12.sp)
                OutlinedTextField(value = description, onValueChange = { description = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("विवरण") }, minLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = active, onCheckedChange = { active = it }); Text("सेवा Active रखें", color = Color(0xFF172B4D))
                }
                Text("ग्राहक फीस", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                OutlinedTextField(value = governmentFee, onValueChange = { governmentFee = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, modifier = Modifier.fillMaxWidth(), label = { Text("सरकारी फीस (₹)") }, singleLine = true)
                OutlinedTextField(value = platformFee, onValueChange = { platformFee = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, modifier = Modifier.fillMaxWidth(), label = { Text("Platform फीस (₹)") }, singleLine = true)
                Text("Platform Fee का आंतरिक बँटवारा", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                OutlinedTextField(value = staffCompensation, onValueChange = { staffCompensation = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, modifier = Modifier.fillMaxWidth(), label = { Text("Staff Compensation (₹)") }, singleLine = true)
                OutlinedTextField(value = adminWorkIncome, onValueChange = { adminWorkIncome = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, modifier = Modifier.fillMaxWidth(), label = { Text("Admin Work Income (₹)") }, singleLine = true)
                OutlinedTextField(value = platformRetained, onValueChange = { platformRetained = it.filter { c -> c.isDigit() || c == '.' }.take(12) }, modifier = Modifier.fillMaxWidth(), label = { Text("Platform Retained (₹)") }, singleLine = true)
                Text("तीनों आंतरिक हिस्सों का योग Platform फीस से अधिक नहीं होना चाहिए। नई Fee setting पुराने रिकॉर्ड को मिटाए बिना नई effective setting बनाएगी।", color = Color(0xFF65758B), fontSize = 10.sp)
                Button(onClick = {
                    val gov = governmentFee.toDoubleOrNull()
                    val platform = platformFee.toDoubleOrNull()
                    val staff = staffCompensation.toDoubleOrNull()
                    val adminIncome = adminWorkIncome.toDoubleOrNull()
                    val retained = platformRetained.toDoubleOrNull()
                    if (listOf(gov, platform, staff, adminIncome, retained).any { it == null || it < 0.0 } ||
                        staff!! + adminIncome!! + retained!! > platform!!) {
                        notice = "सभी फीस सही भरें। आंतरिक बँटवारा Platform फीस से अधिक नहीं हो सकता।"; failed = true
                    } else runRequest("सेवा, Active स्थिति और Fee setting सुरक्षित हो गई।") {
                        NativeData.patch(session, "rest/v1/services?id=eq.$selectedId",
                            JSONObject().put("description", description.trim()).put("active", active))
                        NativeData.post(session, "rest/v1/rpc/admin_save_service_fee_setting", JSONObject()
                            .put("p_service_name", selectedName).put("p_government_fee", gov)
                            .put("p_platform_fee", platform).put("p_staff_compensation", staff)
                            .put("p_admin_work_income", adminIncome).put("p_platform_retained", retained))
                    }
                }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("सेवा और Fee Save करें") }
                OutlinedButton(onClick = { selectedId = ""; selectedName = ""; description = ""; notice = "" }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("नई सेवा चुनें") }
            }
        } else {
            Text("दस्तावेज़ आवश्यकताएँ", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            requirements.forEach { item ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(10.dp)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.optString("service_name"), color = Color(0xFF2457C5), fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                        Text(item.optString("document_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = item.optBoolean("is_required"), onCheckedChange = { value ->
                                runRequest("दस्तावेज़ की अनिवार्यता अपडेट हुई।") {
                                    NativeData.patch(session, "rest/v1/application_required_documents?id=eq.${item.optString("id")}", JSONObject().put("is_required", value))
                                }
                            }, enabled = !busy)
                            Text("अनिवार्य", color = Color(0xFF65758B), fontSize = 11.sp)
                            Spacer(Modifier.weight(1f))
                            Switch(checked = item.optBoolean("active"), onCheckedChange = { value ->
                                runRequest("दस्तावेज़ की Active स्थिति अपडेट हुई।") {
                                    NativeData.patch(session, "rest/v1/application_required_documents?id=eq.${item.optString("id")}", JSONObject().put("active", value))
                                }
                            }, enabled = !busy)
                            Text("Active", color = Color(0xFF65758B), fontSize = 11.sp)
                        }
                    }
                }
            }
            HorizontalDivider()
            Text("नई दस्तावेज़ आवश्यकता जोड़ें", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            OutlinedTextField(value = newDocService, onValueChange = { newDocService = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("सेवा का नाम") }, singleLine = true)
            OutlinedTextField(value = newDocName, onValueChange = { newDocName = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("जरूरी दस्तावेज़ का नाम") }, singleLine = true)
            Button(onClick = {
                if (newDocService.trim().length < 2 || newDocName.trim().length < 2) { notice = "सेवा और दस्तावेज़ का नाम भरें।"; failed = true }
                else runRequest("नई दस्तावेज़ आवश्यकता जोड़ दी गई।") {
                    NativeData.post(session, "rest/v1/application_required_documents", JSONObject()
                        .put("service_name", newDocService.trim()).put("document_name", newDocName.trim())
                        .put("is_required", true).put("active", true).put("sort_order", requirements.size + 1))
                    android.os.Handler(android.os.Looper.getMainLooper()).post { newDocName = "" }
                }
            }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("दस्तावेज़ जोड़ें") }
        }
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
