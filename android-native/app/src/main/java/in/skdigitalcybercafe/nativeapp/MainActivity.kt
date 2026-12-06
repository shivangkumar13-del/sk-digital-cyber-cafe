package `in`.skdigitalcybercafe.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.util.Base64
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject

private val Blue = Color(0xFF2457C5)
private val Green = Color(0xFF159447)
private val Gold = Color(0xFFF2B84B)
private val Navy = Color(0xFF102A67)
private val Ink = Color(0xFF142544)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SKTheme { AppRoot() } }
    }
}

@Composable
private fun SKTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(primary = Blue, secondary = Green, background = Color(0xFFF4F7FF), surface = Color.White, onSurface = Ink),
        content = content
    )
}

@Composable
private fun SKAnimatedBrandMark(size: androidx.compose.ui.unit.Dp = 54.dp) {
    val transition = rememberInfiniteTransition()
    val pulse by transition.animateFloat(
        initialValue = 0.94f, targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse)
    )
    val tilt by transition.animateFloat(
        initialValue = -4f, targetValue = 4f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse)
    )
    Surface(
        shape = RoundedCornerShape(17.dp),
        color = Blue,
        shadowElevation = 12.dp,
        modifier = Modifier.size(size).graphicsLayer { scaleX = pulse; scaleY = pulse; rotationZ = tilt }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text("SK", color = Color.White, fontWeight = FontWeight.Black, fontSize = (size.value * 0.36f).sp)
        }
    }
}

@Composable
private fun SKAnimatedSparkle() {
    val transition = rememberInfiniteTransition()
    val rotation by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(7000, easing = androidx.compose.animation.core.LinearEasing))
    )
    val pulse by transition.animateFloat(
        initialValue = 0.72f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse)
    )
    Text("✦", color = Gold, fontSize = 34.sp, modifier = Modifier.graphicsLayer {
        rotationZ = rotation; scaleX = pulse; scaleY = pulse
    })
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val role = when (BuildConfig.APP_ROLE) {
        "staff" -> AppRole.STAFF
        "special_staff" -> AppRole.SPECIAL_STAFF
        "admin" -> AppRole.ADMIN
        else -> AppRole.MEMBER
    }
    var session by remember { mutableStateOf<AuthSession?>(null) }
    var checking by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        Thread {
            val restored = SkAuth.restore(context, role)
            (context as? android.app.Activity)?.runOnUiThread { session = restored; checking = false }
        }.start()
    }
    if (checking) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Blue) }
    } else if (session == null) {
        LoginScreen(role = role, onLogin = { identifier, password, onResult ->
            Thread {
                try {
                    val loggedIn = SkAuth.signIn(context, role, identifier, password)
                    if (role == AppRole.MEMBER) {
                        runCatching {
                            NativeData.patch(loggedIn, "rest/v1/customer_profiles?user_id=eq.${loggedIn.userId}&first_login_at=is.null",
                                JSONObject().put("first_login_at", java.time.Instant.now().toString()))
                        }
                    }
                    (context as? android.app.Activity)?.runOnUiThread { session = loggedIn; onResult(null) }
                } catch (error: Exception) {
                    (context as? android.app.Activity)?.runOnUiThread { onResult(error.message ?: "Login नहीं हो सका।") }
                }
            }.start()
        })
    } else if (session!!.mustChangePassword) {
        ForcePasswordChangeScreen(
            session = session!!,
            onComplete = { session = it },
            onLogout = {
                val old = session
                session = null
                Thread { SkAuth.signOut(context, old) }.start()
            }
        )
    } else {
        NativeHome(session = session!!, onLogout = {
            val old = session
            session = null
            Thread { SkAuth.signOut(context, old) }.start()
        })
    }
}


@Composable
private fun ForcePasswordChangeScreen(
    session: AuthSession,
    onComplete: (AuthSession) -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFFEAF1FF), Color(0xFFF8FAFF), Color(0xFFEAF8EF)))).padding(20.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp), elevation = CardDefaults.cardElevation(defaultElevation = 9.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Text("SK DIGITAL CYBER CAFE", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("PREMIUM GAMING EDITION 3.0", color = Color(0xFFB47A12), fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = 1.1.sp)
                Text("पहला Login • Password बदलें", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                Text("Admin ने अस्थायी Password दिया है। सुरक्षा के लिए आगे बढ़ने से पहले अपना नया Password बनाएँ।",
                    color = Color(0xFF65758B), fontSize = 12.sp)
                OutlinedTextField(value = password, onValueChange = { password = it; message = "" },
                    modifier = Modifier.fillMaxWidth(), label = { Text("नया Password (8–72 अक्षर)") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                OutlinedTextField(value = confirm, onValueChange = { confirm = it; message = "" },
                    modifier = Modifier.fillMaxWidth(), label = { Text("नया Password दोबारा लिखें") },
                    singleLine = true, visualTransformation = PasswordVisualTransformation())
                if (message.isNotBlank()) Text(message, color = Color(0xFFB42318), fontSize = 12.sp)
                Button(onClick = {
                    if (busy) return@Button
                    if (password.length !in 8..72) { message = "Password 8 से 72 अक्षरों का होना चाहिए।"; return@Button }
                    if (password != confirm) { message = "दोनों Password एक जैसे नहीं हैं।"; return@Button }
                    busy = true
                    Thread {
                        try {
                            val updated = SkAuth.changePassword(context, session, password)
                            android.os.Handler(android.os.Looper.getMainLooper()).post { busy = false; onComplete(updated) }
                        } catch (e: Exception) {
                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                busy = false; message = e.message ?: "Password अपडेट नहीं हुआ।"
                            }
                        }
                    }.start()
                }, modifier = Modifier.fillMaxWidth(), enabled = !busy, shape = RoundedCornerShape(13.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("Password सुरक्षित करें", fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onLogout, modifier = Modifier.fillMaxWidth(), enabled = !busy) { Text("Logout") }
            }
        }
    }
}

@Composable
private fun LoginScreen(role: AppRole, onLogin: (String, String, (String?) -> Unit) -> Unit) {
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val hint = when (role) {
        AppRole.MEMBER -> "Customer ID या Registered मोबाइल नंबर"
        AppRole.STAFF -> "Staff ID या Registered मोबाइल नंबर"
        AppRole.SPECIAL_STAFF -> "Special Staff ID (SKSP...)"
        AppRole.ADMIN -> "Admin Email"
    }
    Box(Modifier.fillMaxSize().background(Color(0xFFF3F7FE)).padding(22.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                SKAnimatedBrandMark(58.dp)
                Text("SK DIGITAL CYBER CAFE", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("${role.label} Login", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                Text("अपने अधिकृत Login ID और Password से प्रवेश करें।", color = Color(0xFF65758B), fontSize = 13.sp)
                OutlinedTextField(value = identifier, onValueChange = { identifier = it.trimStart(); message = "" },
                    modifier = Modifier.fillMaxWidth(), label = { Text(hint) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = if (role == AppRole.ADMIN) KeyboardType.Email else KeyboardType.Text))
                OutlinedTextField(value = password, onValueChange = { password = it; message = "" },
                    modifier = Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation())
                if (message.isNotBlank()) Text(message, color = Color(0xFFB42318), fontSize = 12.sp)
                Button(onClick = {
                    if (!busy) { busy = true; onLogin(identifier.trim(), password) { error -> busy = false; message = error.orEmpty() } }
                }, modifier = Modifier.fillMaxWidth(), enabled = !busy && identifier.isNotBlank() && password.isNotBlank(),
                    shape = RoundedCornerShape(13.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text("सुरक्षित Login करें", fontWeight = FontWeight.Bold)
                }
                Text("SK Digital • Secure Access", color = Green, fontSize = 11.sp)
            }
        }
    }
}

private data class NativeTab(val label: String, val resource: String, val titleKey: String, val subtitleKey: String)

private fun tabsFor(role: String): List<NativeTab> = when (role) {
    "admin" -> listOf(
        NativeTab("आवेदन", "@applications-admin", "", ""),
        NativeTab("कार्य सौंपें", "@work-admin", "", ""),
        NativeTab("ग्राहक", "@customers-admin", "", ""),
        NativeTab("डिजिटल रजिस्टर", "@register", "", ""),
        NativeTab("Customer ID Approval", "@customer-approvals", "", ""),
        NativeTab("Final Document Review", "@document-review", "", ""),
        NativeTab("सहायता चैट", "@chat-operator", "", ""),
        NativeTab("Wallet & भुगतान", "@wallet-admin", "", ""),
        NativeTab("टीम रिपोर्ट", "@reports-admin", "", ""),
        NativeTab("टीम", "@team-admin", "", ""),
        NativeTab("योजनाएँ", "@schemes-admin", "", ""),
        NativeTab("सेवाएँ", "@service-catalog", "", ""),
        NativeTab("ग्राहक ID बनाएँ", "", "", ""),
        NativeTab("Staff ID बनाएँ", "", "", ""),
        NativeTab("Special Staff ID बनाएँ", "", "", "")
    )
    "staff" -> listOf(
        NativeTab("मेरे कार्य", "work_assignments?select=id,status,instructions,created_at,applications(application_number,applicant_name,service,status)&staff_user_id=eq.", "status", "instructions"),
        NativeTab("कार्य अपडेट", "@work-staff", "", ""),
        NativeTab("मेरे ग्राहक", "customer_profiles?select=full_name,mobile,customer_login_id,account_status,created_at&created_by_staff_id=eq.", "full_name", "mobile"),
        NativeTab("ग्राहक चैट", "@chat-operator", "", ""),
        NativeTab("कमाई / खर्च", "@wallet-staff", "", ""),
        NativeTab("योजनाएँ", "public_schemes?select=title,category,summary,benefits,eligibility,official_url&active=eq.true&order=sort_order.asc&limit=100", "title", "category"),
        NativeTab("सेवाएँ", "services?select=name,description,active&active=eq.true&order=sort_order.asc&limit=100", "name", "description"),
        NativeTab("ग्राहक ID बनाएँ", "", "", "")
    )
    "special_staff" -> listOf(
        NativeTab("श्रम आवेदन", "special_staff_applications?select=applicant_name,applicant_mobile,scheme_name,status,staff_note,created_at,renewal_due_at&special_staff_user_id=eq.", "applicant_name", "scheme_name"),
        NativeTab("योजनाएँ", "public_schemes?select=title,category,summary,benefits,eligibility,official_url&active=eq.true&order=sort_order.asc&limit=100", "title", "category"),
        NativeTab("नया श्रम आवेदन", "", "", "")
    )
    else -> listOf(
        NativeTab("योजनाएँ", "public_schemes?select=title,category,summary,benefits,eligibility,documents,official_url&active=eq.true&order=sort_order.asc&limit=100", "title", "category"),
        NativeTab("मेरे आवेदन", "applications?select=application_number,service,status,created_at&customer_user_id=eq.", "service", "status"),
        NativeTab("दस्तावेज़", "@documents", "", ""),
        NativeTab("सेवाएँ", "services?select=name,description,active&active=eq.true&order=sort_order.asc&limit=100", "name", "description"),
        NativeTab("नया आवेदन", "", "", ""),
        NativeTab("सहायता चैट", "@chat", "", ""),
        NativeTab("Wallet / Coins", "@wallet-member", "", "")
    )
}

@Composable
private fun NativeHome(session: AuthSession, onLogout: () -> Unit) {
    val role = BuildConfig.APP_ROLE
    val tabs = remember(role) { tabsFor(role) }
    var selected by remember { mutableIntStateOf(0) }
    var settingsOpen by remember { mutableStateOf(false) }
    var adminDetailOpen by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var refreshedAt by remember { mutableStateOf("") }
    var dashboardStats by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    fun load() {
        loading = true
        error = ""
        val tab = tabs[selected]
        if (tab.resource.isBlank() || tab.resource.startsWith("@")) { rows = emptyList(); loading = false; return }
        val resource = if (tab.resource.endsWith("eq.")) tab.resource + session.userId else tab.resource
        Thread {
            try {
                val data = NativeData.rows(session, resource)
                val parsed = (0 until data.length()).mapNotNull { data.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    rows = parsed; loading = false
                    refreshedAt = java.text.SimpleDateFormat("dd-MM-yyyy HH:mm", java.util.Locale("en", "IN")).format(java.util.Date())
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { error = e.message ?: "डेटा लोड नहीं हुआ"; loading = false }
            }
        }.start()
    }
    LaunchedEffect(selected, session.userId) { load() }
    LaunchedEffect(session.userId, role) {
        Thread {
            val stats = runCatching {
                when (role) {
                    "admin" -> {
                        val apps = NativeData.rows(session, "applications?select=id&limit=1000").length()
                        val pending = NativeData.rows(session, "customer_profiles?select=user_id&account_status=eq.Pending&limit=1000").length()
                        val tasks = NativeData.rows(session, "work_assignments?select=id&status=in.(Assigned,In%20Progress)&limit=1000").length()
                        listOf("कुल आवेदन" to apps.toString(), "Pending ID" to pending.toString(), "चलते कार्य" to tasks.toString())
                    }
                    "staff" -> {
                        val tasks = NativeData.rows(session, "work_assignments?select=id&staff_user_id=eq.${session.userId}&limit=1000").length()
                        val customers = NativeData.rows(session, "customer_profiles?select=user_id&created_by_staff_id=eq.${session.userId}&limit=1000").length()
                        val claims = NativeData.rows(session, "staff_finance_requests?select=id&status=eq.pending&staff_user_id=eq.${session.userId}&limit=1000").length()
                        listOf("मेरे कार्य" to tasks.toString(), "मेरे ग्राहक" to customers.toString(), "Pending दावे" to claims.toString())
                    }
                    "special_staff" -> {
                        val apps = NativeData.rows(session, "special_staff_applications?select=id&special_staff_user_id=eq.${session.userId}&limit=1000").length()
                        val pending = NativeData.rows(session, "special_staff_applications?select=id&special_staff_user_id=eq.${session.userId}&status=eq.Pending%20Documents&limit=1000").length()
                        val done = NativeData.rows(session, "special_staff_applications?select=id&special_staff_user_id=eq.${session.userId}&status=eq.Completed&limit=1000").length()
                        listOf("कुल श्रम आवेदन" to apps.toString(), "दस्तावेज़ Pending" to pending.toString(), "पूर्ण कार्य" to done.toString())
                    }
                    else -> {
                        val apps = NativeData.rows(session, "applications?select=id&customer_user_id=eq.${session.userId}&limit=1000").length()
                        val schemes = NativeData.rows(session, "public_schemes?select=id&active=eq.true&limit=1000").length()
                        val walletData = JSONObject(NativeData.post(session, "functions/v1/native-wallet", JSONObject().put("action", "summary")))
                        val wallet = walletData.optString("balance", "0")
                        listOf("मेरे आवेदन" to apps.toString(), "उपलब्ध योजनाएँ" to schemes.toString(), "Wallet ₹" to wallet)
                    }
                }
            }.getOrDefault(emptyList())
            android.os.Handler(android.os.Looper.getMainLooper()).post { dashboardStats = stats }
        }.start()
    }

    val title = when (role) {
        "admin" -> "Admin Digital Dashboard"
        "staff" -> "Staff Digital Dashboard"
        "special_staff" -> "Shram Digital Dashboard"
        else -> "Member Digital Dashboard"
    }
    val mainActions = when (role) {
        "admin" -> listOf(
            "आवेदन", "कार्य सौंपें", "ग्राहक", "डिजिटल रजिस्टर",
            "Customer ID Approval", "Final Document Review", "सहायता चैट",
            "Wallet & भुगतान", "टीम रिपोर्ट", "टीम", "योजनाएँ", "सेवाएँ",
            "ग्राहक ID बनाएँ", "Staff ID बनाएँ", "Special Staff ID बनाएँ"
        )
        "staff" -> listOf(
            "मेरे कार्य", "कार्य अपडेट", "मेरे ग्राहक", "ग्राहक चैट",
            "कमाई / खर्च", "योजनाएँ", "सेवाएँ", "ग्राहक ID बनाएँ"
        )
        "special_staff" -> listOf("श्रम आवेदन", "योजनाएँ", "नया श्रम आवेदन")
        else -> listOf("योजनाएँ", "मेरे आवेदन", "नया आवेदन", "दस्तावेज़", "सहायता चैट", "Wallet / Coins")
    }
    val filtered = rows.filter { row ->
        val searchable = row.toString()
        val shramOnly = role == "special_staff" && tabs[selected].label == "योजनाएँ"
        val isShram = searchable.contains("श्रम", true) || searchable.contains("shram", true) || searchable.contains("labour", true)
        (!shramOnly || isShram) && (search.isBlank() || searchable.contains(search.trim(), true))
    }

    Scaffold(
        containerColor = Color(0xFFF4F7FF),
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(selected = !settingsOpen, onClick = { settingsOpen = false },
                    icon = { Icon(Icons.Default.Dashboard, contentDescription = "Dashboard") }, label = { Text("डैशबोर्ड") })
                NavigationBarItem(selected = settingsOpen, onClick = { settingsOpen = true; adminDetailOpen = false },
                    icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") }, label = { Text("सेटिंग्स") })
            }
        }
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding).padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SKAnimatedBrandMark(46.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("SK DIGITAL CYBER CAFE", color = Blue, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Text(title, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                }
                IconButton(onClick = onLogout) { Icon(Icons.Default.Logout, contentDescription = "Logout", tint = Blue) }
            }
            Spacer(Modifier.height(12.dp))
            AnimatedVisibility(visible = true, enter = fadeIn(tween(750)) + slideInVertically(tween(750)) { it / 3 }) {
                Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Box {
                        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Navy, Color(0xFF2457C5), Color(0xFF477DE0)))).padding(18.dp)) {
                            Text("✦  PREMIUM WORKSPACE  •  EDITION 3.0", color = Gold, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = .8.sp)
                            Spacer(Modifier.height(5.dp))
                            Text(if (settingsOpen) "सभी सुविधाएँ एक जगह" else "नमस्ते 👋", color = Color.White.copy(alpha = .9f))
                            Text(if (settingsOpen) "सेटिंग्स और सेवाएँ" else "आपका डिजिटल कार्यक्षेत्र", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                            Text("सुरक्षित भूमिका-आधारित पहुँच • लाइव Supabase", color = Color.White.copy(alpha = .9f), fontSize = 11.sp)
                        }
                        Box(Modifier.align(Alignment.TopEnd).padding(14.dp)) { SKAnimatedSparkle() }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            if (!settingsOpen && dashboardStats.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    dashboardStats.forEach { stat ->
                        Card(Modifier.weight(1f), shape = RoundedCornerShape(16.dp), elevation = CardDefaults.cardElevation(defaultElevation = 4.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(Modifier.fillMaxWidth().padding(9.dp)) {
                                Text(stat.second, color = Blue, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, maxLines = 1)
                                Text(stat.first, color = Color(0xFF65758B), fontSize = 9.sp, maxLines = 2)
                            }
                        }
                    }
                }
            }
            if (!settingsOpen && role != "admin") {
                NativeGamificationPanel(session = session)
            }
            Spacer(Modifier.height(8.dp))

            if (!settingsOpen) {
                Text("मुख्य सुविधाएँ", color = Ink, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("जिस काम की जरूरत हो, उसे खोलें। बाकी विकल्प सेटिंग्स में हैं।", color = Color(0xFF718096), fontSize = 12.sp)
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(mainActions) { label ->
                        val index = tabs.indexOfFirst { it.label == label }
                        AnimatedVisibility(visible = true, enter = fadeIn(tween(550)) + slideInVertically(tween(550)) { it / 4 }) {
                        Card(onClick = { if (index >= 0) { selected = index; settingsOpen = true; adminDetailOpen = role == "admin"; search = "" } },
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(19.dp), elevation = CardDefaults.cardElevation(defaultElevation = 7.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFEAF1FF), modifier = Modifier.size(46.dp)) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(when (label) {
                                            "आवेदन", "मेरे आवेदन", "मेरे कार्य", "श्रम आवेदन" -> Icons.Default.Assignment
                                            "ग्राहक" , "मेरे ग्राहक" -> Icons.Default.People
                                            "योजनाएँ" -> Icons.Default.Search
                                            "दस्तावेज़" -> Icons.Default.Folder
                                            "सहायता चैट" -> Icons.Default.Chat
                                            else -> Icons.Default.Apps
                                        }, contentDescription = label, tint = Blue)
                                    }
                                }
                                Spacer(Modifier.width(13.dp))
                                Text(label, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                Icon(Icons.Default.ChevronRight, contentDescription = "खोलें", tint = Blue)
                            }
                        }
                    }
                    }
                    item {
                        OutlinedButton(onClick = { settingsOpen = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Settings, contentDescription = null); Spacer(Modifier.width(8.dp)); Text("बाकी सभी सुविधाएँ / सेटिंग्स")
                        }
                    }
                }
            } else {
                if (role == "admin" && !adminDetailOpen) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Admin Control Center", color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text("हर विभाग खोलें; उसके अंदर अलग-अलग कार्य मिलेंगे।", color = Color(0xFF718096), fontSize = 11.sp)
                        }
                        TextButton(onClick = { settingsOpen = false }) { Text("डैशबोर्ड") }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(13.dp)
                    ) {
                        val groups = listOf(
                            "आवेदन और कार्य" to listOf("आवेदन", "कार्य सौंपें", "डिजिटल रजिस्टर", "Final Document Review"),
                            "ग्राहक और सहायता" to listOf("ग्राहक", "Customer ID Approval", "ग्राहक ID बनाएँ", "सहायता चैट"),
                            "टीम प्रबंधन" to listOf("टीम", "Staff ID बनाएँ", "Special Staff ID बनाएँ"),
                            "वित्त और भुगतान" to listOf("Wallet & भुगतान"),
                            "रिपोर्ट" to listOf("टीम रिपोर्ट"),
                            "सेवाएँ और योजनाएँ" to listOf("सेवाएँ", "योजनाएँ")
                        )
                        groups.forEach { group ->
                            Text(group.first, color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            group.second.forEach { label ->
                                val index = tabs.indexOfFirst { it.label == label }
                                if (index >= 0) {
                                    Card(
                                        onClick = { selected = index; adminDetailOpen = true; search = ""; error = "" },
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(containerColor = Color.White),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                    ) {
                                        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically) {
                                            Text(label, Modifier.weight(1f), color = Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                            Icon(Icons.Default.ChevronRight, contentDescription = "खोलें", tint = Blue)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (role == "admin") {
                            TextButton(onClick = { adminDetailOpen = false; search = "" }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("सभी विभाग")
                            }
                        } else {
                            Text("सेटिंग्स / सभी सुविधाएँ", Modifier.weight(1f), color = Ink, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            TextButton(onClick = { settingsOpen = false }) { Text("डैशबोर्ड") }
                        }
                        if (role == "admin") {
                            Spacer(Modifier.weight(1f))
                            Text(tabs[selected].label, color = Ink, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                    if (role != "admin") {
                        LazyRow(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            items(tabs) { tab ->
                                val idx = tabs.indexOf(tab)
                                Card(onClick = { selected = idx; search = "" }, shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = if (idx == selected) Color(0xFFEAF1FF) else Color.White)) {
                                    Text(tab.label, Modifier.padding(horizontal = 13.dp, vertical = 11.dp),
                                        color = if (idx == selected) Blue else Ink, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                if (tabs[selected].resource.startsWith("@")) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        when (tabs[selected].resource) {
                            "@applications-admin" -> NativeAdminApplicationsPanel(session = session)
                            "@documents" -> NativeDocumentsPanel(session = session)
                            "@register" -> NativeRegisterPanel(session = session)
                            "@service-catalog" -> NativeServiceCatalogPanel(session = session)
                            "@schemes-admin" -> NativeSchemesAdminPanel(session = session)
                            "@team-admin" -> NativeTeamAdminPanel(session = session)
                            "@customers-admin" -> NativeCustomersAdminPanel(session = session)
                            "@reports-admin" -> NativeAdminReportsPanel(session = session)
                            "@customer-approvals" -> NativeCustomerApprovalsPanel(session = session)
                            "@document-review" -> NativeDocumentReviewPanel(session = session)
                            "@chat-operator" -> NativeChatOperatorPanel(session = session, adminMode = role == "admin")
                            "@wallet-admin" -> NativeWalletPanel(session = session, mode = "admin")
                            "@wallet-staff" -> NativeWalletPanel(session = session, mode = "staff")
                            "@wallet-member" -> NativeWalletPanel(session = session, mode = "member")
                            "@work-admin", "@work-staff" -> NativeWorkflowsPanel(session = session, adminMode = tabs[selected].resource == "@work-admin")
                            "@chat" -> NativeChatPanel(session = session)
                            else -> NativeActionPanel(role = role, actionMode = tabs[selected].label, session = session)
                        }
                    }
                } else if (tabs[selected].resource.isBlank()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { NativeActionPanel(role = role, actionMode = tabs[selected].label, session = session) }
                } else {
                    Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        OutlinedTextField(value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                            singleLine = true, label = { Text("इस सूची में खोजें") }, leadingIcon = { Icon(Icons.Default.Search, null) })
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (refreshedAt.isNotBlank()) Text("अपडेट: $refreshedAt", Modifier.weight(1f), color = Color(0xFF718096), fontSize = 10.sp)
                            IconButton(onClick = { load() }, enabled = !loading) { Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Blue) }
                        }
                        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Blue)
                        if (error.isNotBlank()) Text(error, color = Color(0xFFB42318), fontSize = 12.sp)
                        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!loading && error.isBlank() && filtered.isEmpty()) {
                                item { Text(if (rows.isEmpty()) "अभी कोई रिकॉर्ड उपलब्ध नहीं है।" else "कोई मिलती-जुलती जानकारी नहीं मिली।", Modifier.padding(18.dp), color = Color(0xFF718096)) }
                            } else {
                                items(filtered) { row -> RecordCard(row = row, tab = tabs[selected]) }
                            }
                        }
                    }
                }
                }
            }        }
    }
}

@Composable
private fun RecordCard(row: JSONObject, tab: NativeTab) {
    val heading = row.optString(tab.titleKey).ifBlank {
        val app = row.optJSONObject("applications")
        app?.optString("applicant_name").orEmpty().ifBlank { "SK Digital रिकॉर्ड" }
    }
    val sub = row.optString(tab.subtitleKey).ifBlank {
        val app = row.optJSONObject("applications")
        app?.optString("service").orEmpty()
    }
    val status = row.optString("status").ifBlank { row.optString("account_status") }
    val number = row.optString("application_number")
    Card(shape = RoundedCornerShape(19.dp), elevation = CardDefaults.cardElevation(defaultElevation = 3.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (number.isNotBlank()) "आवेदन संख्या: $number" else heading, color = Blue, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (number.isNotBlank()) Text(heading, color = Ink, fontWeight = FontWeight.SemiBold)
            if (sub.isNotBlank()) Text(sub, color = Color(0xFF5F6F86), fontSize = 13.sp)
            val details = listOf("mobile", "customer_login_id", "staff_code", "summary", "benefits", "eligibility", "documents", "instructions", "staff_note", "description")
                .map { key -> row.optString(key).takeIf { it.isNotBlank() && it != "null" } }
                .filterNotNull().take(3)
            details.forEach { Text(it, color = Color(0xFF65758B), fontSize = 12.sp) }
            if (status.isNotBlank()) {
                Surface(color = Color(0xFFEAF1FF), shape = RoundedCornerShape(50)) {
                    Text(status, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = Blue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}


@Composable
private fun NativeActionPanel(role: String, actionMode: String, session: AuthSession) {
    val context = LocalContext.current
    var photoUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { photoUri = it }
    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var service by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    val member = role == "member"
    val shramApplication = role == "special_staff"
    val createStaff = role == "admin" && actionMode == "Staff ID बनाएँ"
    val createSpecialStaff = role == "admin" && actionMode == "Special Staff ID बनाएँ"
    val title = when {
        member -> "नया आवेदन जमा करें"
        shramApplication -> "नया श्रम विभाग आवेदन"
        createStaff -> "नया Staff Account बनाएँ"
        createSpecialStaff -> "नया Special Staff Account बनाएँ"
        else -> "नया Customer Login बनाएँ"
    }
    Column(Modifier.fillMaxSize().padding(top = 12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, color = Ink, fontWeight = FontWeight.Bold, fontSize = 19.sp)
        Text(
            when {
                member -> "यह आवेदन आपके Active Customer खाते से जुड़ेगा। सर्वर पर आवेदन सीमा और अनुमति जाँची जाती है।"
                shramApplication -> "यह आवेदन आपके Special Staff खाते से Shram विभाग कार्य सूची में जाएगा।"
                createStaff -> "यह Staff ID Admin द्वारा बनेगी। पहले Login पर Password बदलना अनिवार्य रहेगा।"
                createSpecialStaff -> "यह Special Staff ID केवल Shram विभाग के काम के लिए बनेगी। पहले Login पर Password बदलना अनिवार्य रहेगा।"
                else -> "Staff द्वारा बनाई गई Customer ID Admin approval के बाद Active होगी। Admin द्वारा बनाई गई ID तुरंत Active होगी।"
            },
            color = Color(0xFF65758B), fontSize = 12.sp
        )
        OutlinedTextField(value = name, onValueChange = { name = it; result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text(when { member -> "आवेदक का नाम"; shramApplication -> "श्रमिक का नाम"; createStaff -> "Staff का पूरा नाम"; createSpecialStaff -> "Special Staff का पूरा नाम"; else -> "Customer का पूरा नाम" }) }, singleLine = true)
        OutlinedTextField(value = mobile, onValueChange = { mobile = it.filter(Char::isDigit).take(10); result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text("10 अंकों का मोबाइल नंबर") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
        OutlinedTextField(value = address, onValueChange = { address = it; result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text("पूरा पता") }, minLines = 2)
        if (createStaff) {
            OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
                Text(if (photoUri == null) "Staff Profile Photo चुनें (वैकल्पिक)" else "Staff Photo चुनी गई • बदलें")
            }
        }
        if (member) {
            OutlinedTextField(value = service, onValueChange = { service = it; result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text("सेवा / योजना का नाम") }, singleLine = true)
            OutlinedTextField(value = note, onValueChange = { note = it; result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text("अतिरिक्त जानकारी (वैकल्पिक)") }, minLines = 2)
        } else if (shramApplication) {
            OutlinedTextField(value = service, onValueChange = { service = it; result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text("श्रम योजना का नाम") }, singleLine = true)
            OutlinedTextField(value = note, onValueChange = { note = it; result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text("दस्तावेज़ / विशेष जानकारी") }, minLines = 2)
        } else {
            OutlinedTextField(value = password, onValueChange = { password = it; result = "" }, modifier = Modifier.fillMaxWidth(), label = { Text("अस्थायी Password (कम से कम 8 अक्षर)") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        }
        if (result.isNotBlank()) {
            Surface(color = if (result.startsWith("सफल")) Color(0xFFEAF8EF) else Color(0xFFFFF1F0), shape = RoundedCornerShape(12.dp)) {
                Text(result, Modifier.padding(12.dp), color = if (result.startsWith("सफल")) Green else Color(0xFFB42318), fontSize = 12.sp)
            }
        }
        Button(
            onClick = {
                if (busy) return@Button
                if (name.trim().length < 2 || !mobile.matches(Regex("[6-9][0-9]{9}")) || address.length > 500) {
                    result = "नाम, सही मोबाइल नंबर और पता जाँचें।"
                    return@Button
                }
                if (member && service.trim().length < 2) { result = "सेवा / योजना का नाम भरें।"; return@Button }
                if (shramApplication && service.trim().length < 2) { result = "श्रम योजना का नाम भरें।"; return@Button }
                if (!member && !shramApplication && password.length < 8) { result = "Password कम से कम 8 अक्षर का रखें।"; return@Button }
                busy = true
                result = ""
                Thread {
                    try {
                        val payload = JSONObject()
                        val success = when {
                            member -> {
                                payload.put("p_applicant_name", name.trim()).put("p_mobile", mobile)
                                    .put("p_service", service.trim()).put("p_address", address.trim()).put("p_message", note.trim())
                                val number = NativeData.post(session, "rest/v1/rpc/submit_application", payload)
                                "सफल: आवेदन जमा हुआ। आवेदन संख्या $number"
                            }
                            shramApplication -> {
                                payload.put("special_staff_user_id", session.userId).put("source_type", "self_application")
                                    .put("service_category", "shram").put("applicant_name", name.trim())
                                    .put("applicant_mobile", mobile).put("applicant_address", address.trim())
                                    .put("scheme_name", service.trim()).put("staff_note", note.trim())
                                    .put("status", "Pending Documents")
                                NativeData.post(session, "rest/v1/special_staff_applications", payload)
                                "सफल: श्रम आवेदन Admin कार्य सूची में भेज दिया गया।"
                            }
                            createStaff -> {
                                payload.put("action", "create").put("full_name", name.trim()).put("mobile", mobile).put("password", password)
                                photoUri?.let { uri ->
                                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                        ?: throw IllegalStateException("Staff Photo पढ़ी नहीं जा सकी।")
                                    if (bytes.size > 2 * 1024 * 1024) throw IllegalStateException("Staff Photo 2 MB से छोटी रखें।")
                                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                                    if (mime !in listOf("image/jpeg", "image/png", "image/webp")) throw IllegalStateException("JPG, PNG या WEBP फोटो चुनें।")
                                    payload.put("photo_base64", Base64.encodeToString(bytes, Base64.NO_WRAP)).put("photo_mime", mime)
                                }
                                val response = NativeData.post(session, "functions/v1/admin-staff-accounts", payload)
                                val data = JSONObject(response)
                                "सफल: Staff ID ${data.optString("staff_id")} • Mobile: $mobile"
                            }
                            createSpecialStaff -> {
                                payload.put("action", "create").put("full_name", name.trim()).put("mobile", mobile).put("password", password)
                                val response = NativeData.post(session, "functions/v1/admin-special-staff-accounts", payload)
                                val data = JSONObject(response)
                                "सफल: Special Staff ID ${data.optString("special_staff_code")} • Mobile: $mobile"
                            }
                            else -> {
                                payload.put("action", "create").put("full_name", name.trim()).put("mobile", mobile)
                                    .put("address", address.trim()).put("password", password)
                                val response = NativeData.post(session, "functions/v1/staff-customer-accounts", payload)
                                val data = JSONObject(response)
                                "सफल: Customer ID ${data.optString("login_id", mobile)} • स्थिति: ${data.optString("account_status", "Pending")}"
                            }
                        }
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            result = success
                            busy = false
                            if (member || shramApplication) { name = ""; mobile = ""; address = ""; service = ""; note = "" }
                            else { name = ""; mobile = ""; address = ""; password = "" }
                        }
                    } catch (e: Exception) {
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            result = e.message ?: "अनुरोध पूरा नहीं हुआ।"
                            busy = false
                        }
                    }
                }.start()
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
            shape = RoundedCornerShape(13.dp)
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(when { member -> "आवेदन जमा करें"; shramApplication -> "श्रम आवेदन भेजें"; createStaff -> "Staff ID बनाएँ"; createSpecialStaff -> "Special Staff ID बनाएँ"; else -> "Customer ID बनाएँ" })
        }
    }
}


@Composable
private fun NativeChatPanel(session: AuthSession) {
    var referredName by remember { mutableStateOf("") }
    var referredMobile by remember { mutableStateOf("") }
    var showReferralForm by remember { mutableStateOf(false) }
    var referralBusy by remember { mutableStateOf(false) }
    var referralNotice by remember { mutableStateOf("") }
    var threadId by remember { mutableStateOf("") }
    var messages by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var draft by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }

    fun readMessages(id: String) {
        if (id.isBlank()) return
        loading = true
        Thread {
            try {
                val response = JSONObject(NativeData.post(session, "functions/v1/customer-chat",
                    JSONObject().put("action", "customer_general_read").put("thread_id", id)))
                val array = response.optJSONArray("messages") ?: JSONArray()
                val list = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { messages = list; loading = false; error = "" }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { error = e.message ?: "Chat लोड नहीं हुई"; loading = false }
            }
        }.start()
    }

    LaunchedEffect(session.userId) {
        loading = true
        Thread {
            try {
                val response = JSONObject(NativeData.post(session, "functions/v1/customer-chat",
                    JSONObject().put("action", "customer_general_start")))
                val id = response.optJSONObject("thread")?.optString("id").orEmpty()
                if (id.isBlank()) throw IllegalStateException(response.optString("error").ifBlank { "Chat शुरू नहीं हो सकी।" })
                android.os.Handler(android.os.Looper.getMainLooper()).post { threadId = id; loading = false }
                val read = JSONObject(NativeData.post(session, "functions/v1/customer-chat",
                    JSONObject().put("action", "customer_general_read").put("thread_id", id)))
                val array = read.optJSONArray("messages") ?: JSONArray()
                val list = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
                android.os.Handler(android.os.Looper.getMainLooper()).post { messages = list; error = "" }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post { error = e.message ?: "Chat शुरू नहीं हो सकी"; loading = false }
            }
        }.start()
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SK Digital सहायता चैट", color = Ink, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("आपका संदेश Admin / Staff सहायता टीम तक जाएगा।", color = Color(0xFF65758B), fontSize = 11.sp)
            }
            IconButton(onClick = { readMessages(threadId) }, enabled = threadId.isNotBlank() && !loading) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh chat", tint = Blue)
            }
        }
        OutlinedButton(onClick = { showReferralForm = !showReferralForm }, modifier = Modifier.fillMaxWidth()) {
            Text(if (showReferralForm) "नया Customer ID अनुरोध बंद करें" else "नया Customer ID बनवाएँ • Referral")
        }
        if (showReferralForm) {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("नए Customer की जानकारी", color = Ink, fontWeight = FontWeight.Bold)
                    OutlinedTextField(value = referredName, onValueChange = { referredName = it.take(100) }, modifier = Modifier.fillMaxWidth(), label = { Text("नए Customer का नाम") }, singleLine = true)
                    OutlinedTextField(value = referredMobile, onValueChange = { referredMobile = it.filter(Char::isDigit).take(10) }, modifier = Modifier.fillMaxWidth(), label = { Text("नया मोबाइल नंबर") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    Text("नया Customer पहली सफल Login करेगा, तब आपको ₹20 Referral Bonus मिलेगा।", color = Green, fontSize = 11.sp)
                    if (referralNotice.isNotBlank()) Text(referralNotice, color = if (referralNotice.startsWith("सफल")) Green else Color(0xFFB42318), fontSize = 11.sp)
                    Button(onClick = {
                        val cleanName = referredName.trim()
                        val cleanMobile = referredMobile.trim()
                        if (cleanName.length < 2 || !cleanMobile.matches(Regex("[6-9][0-9]{9}"))) referralNotice = "नाम और सही 10 अंकों का मोबाइल भरें।"
                        else if (!referralBusy) {
                            referralBusy = true; referralNotice = "ID अनुरोध भेजा जा रहा है…"
                            Thread {
                                try {
                                    val response = JSONObject(NativeData.post(session, "functions/v1/customer-chat",
                                        JSONObject().put("action", "customer_start").put("referred_name", cleanName).put("referred_mobile", cleanMobile)))
                                    if (!response.optBoolean("success")) throw IllegalStateException(response.optString("error").ifBlank { "अनुरोध नहीं बना।" })
                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                        referralNotice = "सफल: ID अनुरोध Admin/Staff को भेज दिया गया।"; referredName = ""; referredMobile = ""; referralBusy = false
                                    }
                                } catch (e: Exception) {
                                    android.os.Handler(android.os.Looper.getMainLooper()).post { referralNotice = e.message ?: "अनुरोध नहीं भेजा गया"; referralBusy = false }
                                }
                            }.start()
                        }
                    }, modifier = Modifier.fillMaxWidth(), enabled = !referralBusy) { Text(if (referralBusy) "भेजा जा रहा है…" else "ID अनुरोध भेजें") }
                }
            }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Blue)
        if (error.isNotBlank()) Text(error, color = Color(0xFFB42318), fontSize = 12.sp)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(messages) { message ->
                val mine = message.optString("sender_role") == "customer"
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = if (mine) Color(0xFFEAF1FF) else Color.White),
                        modifier = Modifier.widthIn(max = 300.dp)
                    ) {
                        Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(message.optString("sender_name").ifBlank { if (mine) "आप" else "SK Digital Team" }, color = Blue, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                            Text(message.optString("message"), color = Ink, fontSize = 13.sp)
                            Text(message.optString("created_at").take(16).replace("T", " "), color = Color(0xFF7B8798), fontSize = 9.sp)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = draft, onValueChange = { draft = it.take(4000) }, modifier = Modifier.weight(1f),
                label = { Text("अपना संदेश लिखें") }, maxLines = 3)
            IconButton(
                onClick = {
                    val message = draft.trim()
                    if (message.isNotBlank() && threadId.isNotBlank() && !sending) {
                        sending = true
                        Thread {
                            try {
                                NativeData.post(session, "functions/v1/customer-chat",
                                    JSONObject().put("action", "customer_general_send").put("thread_id", threadId).put("message", message))
                                android.os.Handler(android.os.Looper.getMainLooper()).post { draft = ""; sending = false; readMessages(threadId) }
                            } catch (e: Exception) {
                                android.os.Handler(android.os.Looper.getMainLooper()).post { error = e.message ?: "संदेश नहीं भेजा गया"; sending = false }
                            }
                        }.start()
                    }
                },
                enabled = draft.isNotBlank() && threadId.isNotBlank() && !sending
            ) { Icon(Icons.Default.Send, contentDescription = "Send", tint = Blue) }
        }
    }
}
