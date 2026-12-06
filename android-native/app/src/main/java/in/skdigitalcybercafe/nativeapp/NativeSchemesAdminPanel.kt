package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
internal fun NativeSchemesAdminPanel(session: AuthSession) {
    var schemes by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedId by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("सरकारी योजना") }
    var fee by remember { mutableStateOf("") }
    var summary by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var benefits by remember { mutableStateOf("") }
    var eligibility by remember { mutableStateOf("") }
    var documents by remember { mutableStateOf("") }
    var steps by remember { mutableStateOf("") }
    var officialUrl by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var sortOrder by remember { mutableStateOf("0") }
    var active by remember { mutableStateOf(true) }
    var featured by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun reset() {
        selectedId = ""; title = ""; category = "सरकारी योजना"; fee = ""; summary = ""; description = ""
        benefits = ""; eligibility = ""; documents = ""; steps = ""; officialUrl = ""; imageUrl = ""
        sortOrder = "0"; active = true; featured = false
    }

    fun load() {
        loading = true
        Thread {
            try {
                val data = NativeData.rows(session, "public_schemes?select=id,title,category,service_fee,summary,description,benefits,eligibility,documents,application_steps,official_url,image_url,sort_order,active,featured,created_at&order=sort_order.asc,created_at.desc&limit=500")
                val list = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { schemes = list; loading = false }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { notice = e.message ?: "योजना सूची नहीं खुली"; failed = true; loading = false }
            }
        }.start()
    }

    fun edit(item: JSONObject) {
        selectedId = item.optString("id")
        title = item.optString("title"); category = item.optString("category").ifBlank { "सरकारी योजना" }
        fee = item.optString("service_fee"); summary = item.optString("summary"); description = item.optString("description")
        benefits = item.optString("benefits"); eligibility = item.optString("eligibility"); documents = item.optString("documents")
        steps = item.optString("application_steps"); officialUrl = item.optString("official_url"); imageUrl = item.optString("image_url")
        sortOrder = item.optString("sort_order").ifBlank { "0" }; active = item.optBoolean("active"); featured = item.optBoolean("featured")
    }

    fun save() {
        val order = sortOrder.toIntOrNull()
        if (title.trim().length < 2 || summary.trim().isBlank() || description.trim().isBlank()) {
            notice = "योजना का नाम, छोटा विवरण और पूरी जानकारी जरूरी है।"; failed = true; return
        }
        if (officialUrl.isNotBlank() && !officialUrl.startsWith("https://")) {
            notice = "Official link https:// से शुरू होना चाहिए।"; failed = true; return
        }
        if (imageUrl.isNotBlank() && !imageUrl.startsWith("https://")) {
            notice = "Image link https:// से शुरू होना चाहिए।"; failed = true; return
        }
        if (featured && (!active || order == null || order !in 1..5)) {
            notice = "Featured Slider के लिए योजना Active रखें और क्रम 1 से 5 चुनें।"; failed = true; return
        }
        if (saving) return
        saving = true; notice = "योजना सुरक्षित हो रही है…"; failed = false
        Thread {
            try {
                val body = JSONObject()
                    .put("title", title.trim()).put("category", category.trim())
                    .put("service_fee", fee.trim()).put("summary", summary.trim()).put("description", description.trim())
                    .put("benefits", benefits.trim()).put("eligibility", eligibility.trim()).put("documents", documents.trim())
                    .put("application_steps", steps.trim())
                    .put("official_url", if (officialUrl.isBlank()) JSONObject.NULL else officialUrl.trim())
                    .put("image_url", if (imageUrl.isBlank()) JSONObject.NULL else imageUrl.trim())
                    .put("sort_order", order ?: 0).put("active", active).put("featured", featured)
                    .put("updated_at", java.time.Instant.now().toString())
                if (selectedId.isBlank()) NativeData.post(session, "rest/v1/public_schemes", body)
                else NativeData.patch(session, "rest/v1/public_schemes?id=eq.$selectedId", body)
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    saving = false; notice = "योजना सुरक्षित हो गई।"; failed = false; reset(); load()
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { saving = false; notice = e.message ?: "योजना Save नहीं हुई"; failed = true }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { load() }
    val filtered = schemes.filter { it.optString("title").contains(search, true) || it.optString("category").contains(search, true) || it.optString("summary").contains(search, true) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("योजना / Homepage Slider Manager", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("मौजूदा public_schemes सूची से योजनाएँ खोजें, जोड़ें और अपडेट करें।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { load() }, enabled = !loading && !saving) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), label = { Text("योजना / Category खोजें") }, leadingIcon = { Icon(Icons.Default.Search, null) }, singleLine = true)
        Text("कुल ${schemes.size} • परिणाम ${filtered.size} • प्रकाशित ${schemes.count { it.optBoolean("active") }}", color = Color(0xFF65758B), fontSize = 11.sp)
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            filtered.take(100).forEach { item ->
                Card(onClick = { edit(item) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(11.dp),
                    colors = CardDefaults.cardColors(containerColor = if (selectedId == item.optString("id")) Color(0xFFEAF1FF) else Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(item.optString("title"), color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                        Text("${item.optString("category")} • फीस: ₹${item.optString("service_fee").ifBlank { "नहीं दी गई" }}", color = Color(0xFF65758B), fontSize = 10.sp)
                        Text((if (item.optBoolean("active")) "Published" else "Hidden") + if (item.optBoolean("featured")) " • Slider Featured #${item.optString("sort_order")}" else " • सामान्य योजना", color = Color(0xFF2457C5), fontSize = 10.sp)
                        Text("Edit करने के लिए खोलें", color = Color(0xFF65758B), fontSize = 10.sp)
                    }
                }
            }
        }
        HorizontalDivider()
        Text(if (selectedId.isBlank()) "नई योजना जोड़ें" else "योजना Edit करें", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        OutlinedTextField(value = title, onValueChange = { title = it.take(180) }, modifier = Modifier.fillMaxWidth(), label = { Text("योजना का नाम *") }, singleLine = true)
        OutlinedTextField(value = category, onValueChange = { category = it.take(100) }, modifier = Modifier.fillMaxWidth(), label = { Text("Category") }, singleLine = true)
        OutlinedTextField(value = fee, onValueChange = { fee = it.take(40) }, modifier = Modifier.fillMaxWidth(), label = { Text("Service Fee (₹)") }, singleLine = true)
        OutlinedTextField(value = summary, onValueChange = { summary = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("छोटा विवरण *") }, minLines = 2)
        OutlinedTextField(value = description, onValueChange = { description = it.take(4000) }, modifier = Modifier.fillMaxWidth(), label = { Text("पूरी जानकारी *") }, minLines = 3)
        OutlinedTextField(value = benefits, onValueChange = { benefits = it.take(3000) }, modifier = Modifier.fillMaxWidth(), label = { Text("लाभ") }, minLines = 2)
        OutlinedTextField(value = eligibility, onValueChange = { eligibility = it.take(3000) }, modifier = Modifier.fillMaxWidth(), label = { Text("पात्रता") }, minLines = 2)
        OutlinedTextField(value = documents, onValueChange = { documents = it.take(3000) }, modifier = Modifier.fillMaxWidth(), label = { Text("जरूरी दस्तावेज़") }, minLines = 2)
        OutlinedTextField(value = steps, onValueChange = { steps = it.take(3000) }, modifier = Modifier.fillMaxWidth(), label = { Text("आवेदन प्रक्रिया") }, minLines = 2)
        OutlinedTextField(value = officialUrl, onValueChange = { officialUrl = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("Official URL (https://)") }, singleLine = true)
        OutlinedTextField(value = imageUrl, onValueChange = { imageUrl = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("Image URL (https://)") }, singleLine = true)
        OutlinedTextField(value = sortOrder, onValueChange = { sortOrder = it.filter(Char::isDigit).take(3) }, modifier = Modifier.fillMaxWidth(), label = { Text("क्रम / Slider slot (1–5)") }, singleLine = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = active, onCheckedChange = { active = it }); Text("Homepage पर प्रकाशित", color = Color(0xFF172B4D))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = featured, onCheckedChange = { featured = it }); Text("Homepage Slider में दिखाएँ", color = Color(0xFF172B4D))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { save() }, modifier = Modifier.weight(1f), enabled = !saving) { Text(if (saving) "Save हो रहा…" else "Save करें") }
            OutlinedButton(onClick = { reset() }, enabled = !saving) { Text("नया / Reset") }
        }
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
