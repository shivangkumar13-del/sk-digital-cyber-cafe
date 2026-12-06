package `in`.skdigitalcybercafe.nativeapp

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

@Composable
internal fun NativeWorkflowsPanel(session: AuthSession, adminMode: Boolean) {
    val context = LocalContext.current
    var finalUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var finalType by remember { mutableStateOf("अंतिम प्रमाण पत्र / फाइल") }
    var finalNotes by remember { mutableStateOf("") }
    var finalBusy by remember { mutableStateOf(false) }
    var finalMessage by remember { mutableStateOf("") }
    val finalPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { finalUri = it }
    var apps by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var staff by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var assignments by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selectedApp by remember { mutableStateOf("") }
    var selectedStaff by remember { mutableStateOf("") }
    var selectedAssignment by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("In Progress") }
    var note by remember { mutableStateOf("") }
    var instructions by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }

    fun refresh() {
        loading = true
        Thread {
            try {
                if (adminMode) {
                    val a = NativeData.rows(session, "applications?select=id,application_number,applicant_name,service,status&order=created_at.desc&limit=100")
                    val s = NativeData.rows(session, "staff_profiles?select=user_id,staff_name,staff_code,mobile&active=eq.true&order=staff_name.asc&limit=100")
                    val al = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                    val sl = (0 until s.length()).mapNotNull { s.optJSONObject(it) }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        apps = al; staff = sl
                        if (selectedApp.isBlank()) selectedApp = al.firstOrNull()?.optString("id").orEmpty()
                        if (selectedStaff.isBlank()) selectedStaff = sl.firstOrNull()?.optString("user_id").orEmpty()
                        loading = false
                    }
                } else {
                    val a = NativeData.rows(session, "work_assignments?select=id,status,staff_notes,instructions,applications(application_number,applicant_name,service,status)&staff_user_id=eq.${session.userId}&order=created_at.desc&limit=100")
                    val al = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        assignments = al
                        if (selectedAssignment.isBlank()) selectedAssignment = al.firstOrNull()?.optString("id").orEmpty()
                        loading = false
                    }
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    message = e.message ?: "सूची लोड नहीं हुई"; failed = true; loading = false
                }
            }
        }.start()
    }

    LaunchedEffect(session.userId, adminMode) { refresh() }
    val app = apps.firstOrNull { it.optString("id") == selectedApp }
    val worker = staff.firstOrNull { it.optString("user_id") == selectedStaff }
    val assignment = assignments.firstOrNull { it.optString("id") == selectedAssignment }
    val nestedApp = assignment?.optJSONObject("applications")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 10.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(if (adminMode) "Staff को नया कार्य सौंपें" else "मेरे कार्य की स्थिति अपडेट करें", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text(
            if (adminMode) "केवल सक्रिय Staff दिखाई देंगे। कार्य सुरक्षित रूप से Admin खाते से सौंपा जाएगा।"
            else "अपने assigned आवेदन का स्टेटस और प्रगति नोट Admin तक भेजें।",
            color = Color(0xFF65758B), fontSize = 12.sp
        )
        if (adminMode) {
            Box {
                OutlinedButton(onClick = { menu = "app" }, modifier = Modifier.fillMaxWidth(), enabled = apps.isNotEmpty()) {
                    Text(app?.let { "#${it.optString("application_number")} • ${it.optString("applicant_name")}" } ?: "आवेदन चुनें")
                }
                DropdownMenu(expanded = menu == "app", onDismissRequest = { menu = "" }) {
                    apps.forEach { item ->
                        DropdownMenuItem(text = { Text("#${item.optString("application_number")} • ${item.optString("applicant_name")} — ${item.optString("service")}") },
                            onClick = { selectedApp = item.optString("id"); menu = "" })
                    }
                }
            }
            Box {
                OutlinedButton(onClick = { menu = "staff" }, modifier = Modifier.fillMaxWidth(), enabled = staff.isNotEmpty()) {
                    Text(worker?.let { "${it.optString("staff_name")} • ${it.optString("staff_code")}" } ?: "Staff चुनें")
                }
                DropdownMenu(expanded = menu == "staff", onDismissRequest = { menu = "" }) {
                    staff.forEach { item ->
                        DropdownMenuItem(text = { Text("${item.optString("staff_name")} • ${item.optString("staff_code")}") },
                            onClick = { selectedStaff = item.optString("user_id"); menu = "" })
                    }
                }
            }
            OutlinedTextField(value = instructions, onValueChange = { instructions = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("काम के निर्देश") }, minLines = 3)
            Button(
                onClick = {
                    if (selectedApp.isBlank() || selectedStaff.isBlank()) { message = "आवेदन और Staff दोनों चुनें।"; failed = true }
                    else if (!busy) {
                        busy = true; message = "कार्य सौंपा जा रहा है…"; failed = false
                        Thread {
                            try {
                                val body = JSONObject().put("application_id", selectedApp).put("staff_user_id", selectedStaff)
                                    .put("assigned_by", session.userId).put("instructions", instructions.trim()).put("status", "Assigned")
                                NativeData.post(session, "rest/v1/work_assignments", body)
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    message = "सफल: कार्य Staff को सौंप दिया गया।"; instructions = ""; busy = false
                                }
                            } catch (e: Exception) {
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    message = e.message ?: "कार्य नहीं सौंपा गया"; failed = true; busy = false
                                }
                            }
                        }.start()
                    }
                }, modifier = Modifier.fillMaxWidth(), enabled = !busy && !loading && apps.isNotEmpty() && staff.isNotEmpty()
            ) { Text(if (busy) "कृपया प्रतीक्षा करें…" else "Staff को कार्य सौंपें") }
        } else {
            Box {
                OutlinedButton(onClick = { menu = "assignment" }, modifier = Modifier.fillMaxWidth(), enabled = assignments.isNotEmpty()) {
                    Text(nestedApp?.let { "#${it.optString("application_number")} • ${it.optString("applicant_name")}" } ?: "अपना कार्य चुनें")
                }
                DropdownMenu(expanded = menu == "assignment", onDismissRequest = { menu = "" }) {
                    assignments.forEach { item ->
                        val a = item.optJSONObject("applications")
                        DropdownMenuItem(
                            text = { Text("#${a?.optString("application_number")} • ${a?.optString("applicant_name")}") },
                            onClick = { selectedAssignment = item.optString("id"); status = item.optString("status").ifBlank { "In Progress" }; note = item.optString("staff_notes"); menu = "" }
                        )
                    }
                }
            }
            if (assignment != null) {
                Text("सेवा: ${nestedApp?.optString("service").orEmpty()}", color = Color(0xFF65758B), fontSize = 13.sp)
                Text("वर्तमान स्थिति: ${assignment.optString("status")}", color = Color(0xFF2457C5), fontWeight = FontWeight.SemiBold)
                Box {
                    OutlinedButton(onClick = { menu = "status" }, modifier = Modifier.fillMaxWidth()) { Text("नई स्थिति: $status") }
                    DropdownMenu(expanded = menu == "status", onDismissRequest = { menu = "" }) {
                        listOf("Assigned", "In Progress", "Pending Documents", "Submitted to Admin", "Completed").forEach { value ->
                            DropdownMenuItem(text = { Text(value) }, onClick = { status = value; menu = "" })
                        }
                    }
                }
                OutlinedTextField(value = note, onValueChange = { note = it.take(1000) }, modifier = Modifier.fillMaxWidth(), label = { Text("कार्य प्रगति / नोट") }, minLines = 3)
                Button(
                    onClick = {
                        if (selectedAssignment.isBlank()) { message = "पहले कार्य चुनें।"; failed = true }
                        else if (!busy) {
                            busy = true; message = "स्थिति अपडेट हो रही है…"; failed = false
                            Thread {
                                try {
                                    val body = JSONObject().put("status", status).put("staff_notes", note.trim())
                                        .put("updated_at", java.time.Instant.now().toString())
                                    NativeData.patch(session, "rest/v1/work_assignments?id=eq.$selectedAssignment", body)
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        message = "सफल: कार्य की स्थिति Admin को भेज दी गई।"; busy = false; refresh()
                                    }
                                } catch (e: Exception) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        message = e.message ?: "स्थिति अपडेट नहीं हुई"; failed = true; busy = false
                                    }
                                }
                            }.start()
                        }
                    }, modifier = Modifier.fillMaxWidth(), enabled = !busy && !loading && assignment != null
                ) { Text(if (busy) "कृपया प्रतीक्षा करें…" else "कार्य अपडेट भेजें") }

                HorizontalDivider()
                Text("अंतिम फाइल Admin को जमा करें", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                Text("PDF, JPG या PNG • अधिकतम 5 MB • Admin की मंजूरी के बाद Customer को दिखाई देगी।", color = Color(0xFF65758B), fontSize = 11.sp)
                OutlinedTextField(value = finalType, onValueChange = { finalType = it.take(80) }, modifier = Modifier.fillMaxWidth(), label = { Text("फाइल का नाम / प्रकार") }, singleLine = true)
                OutlinedTextField(value = finalNotes, onValueChange = { finalNotes = it.take(500) }, modifier = Modifier.fillMaxWidth(), label = { Text("नोट (वैकल्पिक)") }, minLines = 2)
                OutlinedButton(onClick = { finalPicker.launch("*/*") }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AttachFile, contentDescription = null); Spacer(Modifier.width(7.dp))
                    Text(if (finalUri == null) "अंतिम फाइल चुनें" else "फाइल चुनी गई • बदलें")
                }
                if (finalMessage.isNotBlank()) Text(finalMessage, color = if (finalMessage.startsWith("सफल")) Color(0xFF159447) else Color(0xFFB42318), fontSize = 11.sp)
                Button(onClick = {
                    val uri = finalUri
                    if (uri == null) finalMessage = "पहले अंतिम फाइल चुनें।"
                    else if (selectedAssignment.isBlank()) finalMessage = "पहले अपना कार्य चुनें।"
                    else if (finalType.isBlank()) finalMessage = "फाइल का नाम लिखें।"
                    else if (!finalBusy) {
                        finalBusy = true; finalMessage = "फाइल जमा हो रही है…"
                        Thread {
                            try {
                                val result = NativeStaffFinalUpload.upload(context, session, selectedAssignment, uri, finalType.trim(), finalNotes.trim())
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    finalMessage = "सफल: $result"; finalUri = null; finalNotes = ""; finalBusy = false; refresh()
                                }
                            } catch (e: Exception) {
                                android.os.Handler(android.os.Looper.getMainLooper()).post { finalMessage = e.message ?: "फाइल जमा नहीं हुई"; finalBusy = false }
                            }
                        }.start()
                    }
                }, modifier = Modifier.fillMaxWidth(), enabled = !finalBusy && finalUri != null && selectedAssignment.isNotBlank()) {
                    Text(if (finalBusy) "जमा हो रही है…" else "Final File Admin को भेजें")
                }
            }
            if (assignments.isEmpty() && !loading) Text("अभी कोई कार्य सौंपा नहीं गया है।", color = Color(0xFF65758B))
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 12.sp)
        TextButton(onClick = { refresh() }, enabled = !loading) { Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(6.dp)); Text("सूची Refresh करें") }
    }
}
