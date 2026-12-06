package `in`.skdigitalcybercafe.nativeapp

import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

@Composable
internal fun NativeTeamAdminPanel(session: AuthSession) {
    val context = LocalContext.current
    var section by remember { mutableStateOf("staff") }
    var staff by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var special by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var selected by remember { mutableStateOf<JSONObject?>(null) }
    var password by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var selectedPhoto by remember { mutableStateOf<android.net.Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { selectedPhoto = it }

    fun load() {
        loading = true
        Thread {
            try {
                val s = JSONObject(NativeData.post(session, "functions/v1/admin-staff-accounts", JSONObject().put("action", "list")))
                val p = JSONObject(NativeData.post(session, "functions/v1/admin-special-staff-accounts", JSONObject().put("action", "list")))
                if (!s.optBoolean("success") || !p.optBoolean("success")) throw IllegalStateException(s.optString("error").ifBlank { p.optString("error") })
                val sa = s.optJSONArray("staff"); val pa = p.optJSONArray("staff")
                val sl = (0 until (sa?.length() ?: 0)).mapNotNull { sa?.optJSONObject(it) }
                val pl = (0 until (pa?.length() ?: 0)).mapNotNull { pa?.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    staff = sl; special = pl; loading = false
                    val id = selected?.optString("user_id")
                    selected = (if (section == "staff") sl else pl).firstOrNull { it.optString("user_id") == id }
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { loading = false; notice = e.message ?: "Team सूची नहीं खुली"; failed = true }
            }
        }.start()
    }

    fun runAction(endpoint: String, body: JSONObject, successText: String) {
        if (busy) return
        busy = true; notice = "कृपया प्रतीक्षा करें…"; failed = false
        Thread {
            try {
                val response = JSONObject(NativeData.post(session, endpoint, body))
                if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error").ifBlank { "कार्रवाई पूरी नहीं हुई" })
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = successText; failed = false; password = ""; selectedPhoto = null; load() }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = e.message ?: "कार्रवाई पूरी नहीं हुई"; failed = true }
            }
        }.start()
    }

    LaunchedEffect(session.userId) { load() }
    val people = if (section == "staff") staff else special
    val selectedId = selected?.optString("user_id").orEmpty()
    val photo = selectedPhoto
    Column(Modifier.fillMaxSize().padding(top = 8.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Team Profile Manager", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("Staff और Special Staff की ID, स्थिति और सुरक्षा नियंत्रण।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { load() }, enabled = !loading && !busy) { Icon(Icons.Default.Refresh, contentDescription = "Refresh") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = section == "staff", onClick = { section = "staff"; selected = null; password = ""; notice = "" }, label = { Text("Staff (${staff.size})") })
            FilterChip(selected = section == "special", onClick = { section = "special"; selected = null; password = ""; notice = "" }, label = { Text("Special Staff (${special.size})") })
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(people) { person ->
                val id = person.optString("user_id")
                val active = person.optBoolean("active", true)
                val name = if (section == "staff") person.optString("staff_name") else person.optString("full_name")
                val code = if (section == "staff") person.optString("staff_code") else person.optString("special_staff_code")
                Card(onClick = { selected = person; password = ""; selectedPhoto = null }, modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = if (selectedId == id) Color(0xFFEAF1FF) else Color.White)) {
                    Column(Modifier.fillMaxWidth().padding(11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(name, color = Color(0xFF172B4D), fontWeight = FontWeight.Bold)
                        Text("$code • ${person.optString("mobile")}", color = Color(0xFF65758B), fontSize = 11.sp)
                        Text((if (active) "Active" else "Inactive") + " • ${person.optString("created_at").take(10)}", color = if (active) Color(0xFF159447) else Color(0xFFB42318), fontSize = 10.sp)
                    }
                }
            }
        }
        if (selected != null) {
            HorizontalDivider()
            val person = selected!!
            val id = person.optString("user_id")
            val name = if (section == "staff") person.optString("staff_name") else person.optString("full_name")
            val code = if (section == "staff") person.optString("staff_code") else person.optString("special_staff_code")
            Text("$name • $code", color = Color(0xFF172B4D), fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text("Mobile: ${person.optString("mobile")} • Account: $id", color = Color(0xFF65758B), fontSize = 10.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (section == "staff") "Staff Login" else "Special Staff Login", Modifier.weight(1f), color = Color(0xFF65758B), fontSize = 12.sp)
                Switch(checked = person.optBoolean("active", true), onCheckedChange = { enabled ->
                    runAction(
                        if (section == "staff") "functions/v1/admin-staff-accounts" else "functions/v1/admin-special-staff-accounts",
                        JSONObject().put("action", "toggle").put(if (section == "staff") "staff_user_id" else "user_id", id).put("active", enabled),
                        (if (section == "staff") "Staff" else "Special Staff") + if (enabled) " ID Active कर दी गई।" else " ID बंद कर दी गई।"
                    )
                }, enabled = !busy)
            }
            if (section == "staff") {
                Text("Profile Photo (Admin managed)", color = Color(0xFF172B4D), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth(), enabled = !busy) {
                    Text(if (photo == null) if (person.optString("photo_path").isBlank()) "Staff फोटो चुनें" else "नई फोटो चुनें (मौजूदा फोटो बदलें)" else "नई फोटो चुनी गई")
                }
                if (photo != null) {
                    Button(onClick = {
                        if (!busy) {
                            busy = true; notice = "फोटो सुरक्षित रूप से Upload हो रही है…"; failed = false
                            Thread {
                                try {
                                    val bytes = context.contentResolver.openInputStream(photo)?.use { it.readBytes() } ?: throw IllegalStateException("फोटो पढ़ी नहीं जा सकी")
                                    if (bytes.size > 2 * 1024 * 1024) throw IllegalStateException("फोटो 2 MB से छोटी रखें।")
                                    val mime = context.contentResolver.getType(photo) ?: "image/jpeg"
                                    if (mime !in listOf("image/jpeg", "image/png", "image/webp")) throw IllegalStateException("JPG, PNG या WEBP फोटो चुनें।")
                                    val response = JSONObject(NativeData.post(session, "functions/v1/admin-staff-accounts",
                                        JSONObject().put("action", "update_photo").put("staff_user_id", id)
                                            .put("photo_base64", Base64.encodeToString(bytes, Base64.NO_WRAP)).put("photo_mime", mime)))
                                    if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error"))
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = "Staff फोटो अपडेट हो गई।"; failed = false; selectedPhoto = null; load() }
                                } catch (e: Exception) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; notice = e.message ?: "फोटो अपडेट नहीं हुई"; failed = true }
                                }
                            }.start()
                        }
                    }, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("फोटो सुरक्षित करें") }
                }
            }
            OutlinedTextField(value = password, onValueChange = { password = it.take(72) }, modifier = Modifier.fillMaxWidth(), label = { Text("नया अस्थायी Password (8+ अक्षर)") }, singleLine = true)
            Button(onClick = {
                if (password.length < 8) { notice = "Password कम से कम 8 अक्षर का रखें।"; failed = true }
                else runAction(if (section == "staff") "functions/v1/admin-staff-accounts" else "functions/v1/admin-special-staff-accounts",
                    JSONObject().put("action", "reset").put(if (section == "staff") "staff_user_id" else "user_id", id).put("password", password),
                    if (section == "staff") "Staff Password Reset हो गया। अगले Login पर नया Password बदलना अनिवार्य है।" else "Special Staff Password Reset हो गया। अगले Login पर नया Password बदलना अनिवार्य है।")
            }, modifier = Modifier.fillMaxWidth(), enabled = !busy && password.length >= 8) { Text("Password Reset करें") }
        }
        if (notice.isNotBlank()) Text(notice, color = if (failed) Color(0xFFB42318) else Color(0xFF159447), fontSize = 11.sp)
    }
}
