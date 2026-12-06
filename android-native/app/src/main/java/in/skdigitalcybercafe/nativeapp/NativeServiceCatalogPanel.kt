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
internal fun NativeServiceCatalogPanel(session: AuthSession) {
    var services by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var requirements by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var section by remember { mutableStateOf("services") }
    var expandedService by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var charge by remember { mutableStateOf("") }
    var coinFee by remember { mutableStateOf("") }
    var newServiceName by remember { mutableStateOf("") }
    var newServiceDescription by remember { mutableStateOf("") }
    var newServiceCharge by remember { mutableStateOf("") }
    var newServiceCoins by remember { mutableStateOf("") }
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
                val s = NativeData.rows(session, "services?select=id,name,description,charge,coin_fee,active,sort_order&order=sort_order.asc,name.asc&limit=300")
                val d = NativeData.rows(session, "application_required_documents?select=id,service_name,document_name,is_required,active,sort_order&order=service_name.asc,sort_order.asc&limit=500")
                val sl = (0 until s.length()).mapNotNull { s.optJSONObject(it) }
                val dl = (0 until d.length()).mapNotNull { d.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    services = sl; requirements = dl; loading = false
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    notice = e.message ?: "सेवा सूची लोड नहीं हुई"; failed = true; loading = false
                }
            }
        }.start()
    }

    fun saveService(id: String) {
        if (name.trim().length < 2 || description.length > 1000 || charge.toDoubleOrNull() == null || coinFee.toDoubleOrNull() == null) {
            notice = "नाम, विवरण और सही शुल्क भरें।"; failed = true; return
        }
        if (busy) return
        busy = true; notice = "सेवा अपडेट हो रही है…"; failed = false
        Thread {
            try {
                NativeData.patch(session, "rest/v1/services?id=eq.$id",
                    JSONObject().put("name", name.trim()).put("description", description.trim())
                        .put("charge", charge.toDouble()).put("coin_fee", coinFee.toDouble()))
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    busy = false; notice = "सफल: सेवा और शुल्क अपडेट हुए।"; refresh()
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    busy = false; notice = e.message ?: "सेवा अपडेट नहीं हुई"; failed = true
                }
            }
        }.start()
    }

    fun setServiceActive(id: String, active: Boolean) {
        if (busy) return
        busy = true
        Thread {
            try {
                NativeData.patch(session, "rest/v1/services?id=eq.$id", JSONObject().put("active", active))
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = "सेवा स्थिति अपडेट हुई।"; failed = false; refresh() }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = e.message ?: "स्थिति अपडेट नहीं हुई"; failed = true }
            }
        }.start()
    }

    fun addService() {
        val c = newServiceCharge.toDoubleOrNull()
        val coins = newServiceCoins.toDoubleOrNull()
        if (newServiceName.trim().length < 2 || c == null || c < 0 || coins == null || coins < 0) {
            notice = "सेवा का नाम और सही ₹ शुल्क / Coin शुल्क भरें।"; failed = true; return
        }
        if (busy) return
        busy = true; notice = "नई सेवा जोड़ी जा रही है…"; failed = false
        Thread {
            try {
                NativeData.post(session, "rest/v1/services",
                    JSONObject().put("name", newServiceName.trim()).put("description", newServiceDescription.trim())
                        .put("charge", c).put("coin_fee", coins).put("active", true).put("sort_order", services.size + 1))
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    busy = false; newServiceName = ""; newServiceDescription = ""; newServiceCharge = ""; newServiceCoins = ""
                    notice = "सफल: नई सेवा जोड़ दी गई।"; refresh()
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = e.message ?: "सेवा नहीं जुड़ी"; failed = true }
            }
        }.start()
    }

    fun addRequirement() {
        if (newDocService.trim().length < 2 || newDocName.trim().length < 2) {
            notice = "सेवा का नाम और दस्तावेज़ का नाम भरें।"; failed = true; return
        }
        if (busy) return
        busy = true; notice = "दस्तावेज़ आवश्यकता जोड़ी जा रही है…"; failed = false
        Thread {
            try {
                NativeData.post(session, "rest/v1/application_required_documents",
                    JSONObject().put("service_name", newDocService.trim()).put("document_name", newDocName.trim())
                        .put("is_required", true).put("active", true).put("sort_order", requirements.size + 1))
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    busy = false; newDocName = ""; notice = "सफल: आवश्यक दस्तावेज़ जोड़ दिया गया।"; refresh()
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = e.message ?: "दस्तावेज़ नहीं जुड़ा"; failed = true }
            }
        }.start()
    }

    fun updateRequirement(id: String, field: String, value: Boolean) {
        if (busy) return
        busy = true
        Thread {
            try {
                NativeData.patch(session, "rest/v1/application_required_documents?id=eq.$id", JSONObject().put(field, value))
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = "दस्तावेज़ नियम अपडेट हुआ।"; failed = false; refresh() }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = e.message ?: "दस्तावेज़ नियम अपडेट नहीं हुआ"; failed = true }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { refresh() }

    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("सेवा और दस्तावेज़ प्रबंधन", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Customer को दिखने वाली सेवा फीस और जरूरी दस्तावेज़ नियंत्रित करें।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { refresh() }, enabled = !loading && !busy) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = section == "services", onClick = { section = "services" }, label = { Text("सेवाएँ और फीस") })
            FilterChip(selected = section == "docs", onClick = { section = "docs" }, label = { Text("जरूरी दस्तावेज़") })
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (section == "services") {
            OutlinedTextField(value = newServiceName, onValueChange = { newServiceName = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("नई सेवा का नाम") }, singleLine = true)
            OutlinedTextField(value = newServiceDescription, onValueChange = { newServiceDescription = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("सेवा का विवरण") }, minLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = newServiceCharge, onValueChange = { newServiceCharge = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, modifier = Modifier.weight(1f), label = { Text("ग्राहक फीस ₹") }, singleLine = true)
                OutlinedTextField(value = newServiceCoins, onValueChange = { newServiceCoins = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, modifier = Modifier.weight(1f), label = { Text("Coin फीस") }, singleLine = true)
            }
            Button(onClick = { addService() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("नई सेवा जोड़ें") }
            Text("मौजूदा सेवाएँ (${services.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(services) { service ->
                    val id = service.optString("id")
                    val active = service.optBoolean("active", true)
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(service.optString("name"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                                    Text("ग्राहक फीस ₹${service.optString("charge")} • Coin ${service.optString("coin_fee")}", color = Color(0xFF65758B), fontSize = 11.sp)
                                }
                                Switch(checked = active, onCheckedChange = { setServiceActive(id, it) }, enabled = !busy)
                            }
                            TextButton(onClick = {
                                if (expandedService == id) expandedService = "" else {
                                    expandedService = id
                                    name = service.optString("name"); description = service.optString("description")
                                    charge = service.optString("charge"); coinFee = service.optString("coin_fee")
                                }
                            }) { Text(if (expandedService == id) "Edit बंद करें" else "सेवा विवरण / फीस बदलें") }
                            if (expandedService == id) {
                                OutlinedTextField(value = name, onValueChange = { name = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("सेवा का नाम") }, singleLine = true)
                                OutlinedTextField(value = description, onValueChange = { description = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("विवरण") }, minLines = 2)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(value = charge, onValueChange = { charge = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, modifier = Modifier.weight(1f), label = { Text("ग्राहक फीस ₹") }, singleLine = true)
                                    OutlinedTextField(value = coinFee, onValueChange = { coinFee = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, modifier = Modifier.weight(1f), label = { Text("Coin फीस") }, singleLine = true)
                                }
                                Button(onClick = { saveService(id) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("बदलाव सुरक्षित करें") }
                            }
                        }
                    }
                }
            }
        } else {
            OutlinedTextField(value = newDocService, onValueChange = { newDocService = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("सेवा का नाम") }, singleLine = true)
            OutlinedTextField(value = newDocName, onValueChange = { newDocName = it.take(120) }, modifier = Modifier.fillMaxWidth(), label = { Text("जरूरी दस्तावेज़ का नाम") }, singleLine = true)
            Button(onClick = { addRequirement() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("दस्तावेज़ जोड़ें") }
            Text("दस्तावेज़ नियम (${requirements.size})", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                items(requirements) { doc ->
                    val id = doc.optString("id")
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(11.dp)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(doc.optString("document_name"), color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold)
                            Text(doc.optString("service_name"), color = Color(0xFF65758B), fontSize = 11.sp)
                            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Text("जरूरी", Modifier.weight(1f), color = Color(0xFF65758B), fontSize = 11.sp)
                                Switch(checked = doc.optBoolean("is_required", true), onCheckedChange = { updateRequirement(id, "is_required", it) }, enabled = !busy)
                                Spacer(Modifier.width(8.dp))
                                Text("सक्रिय", color = Color(0xFF65758B), fontSize = 11.sp)
                                Switch(checked = doc.optBoolean("active", true), onCheckedChange = { updateRequirement(id, "active", it) }, enabled = !busy)
                            }
                        }
                    }
                }
            }
        }
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
