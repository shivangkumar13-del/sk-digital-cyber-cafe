package `in`.skdigitalcybercafe.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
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

private val Blue = Color(0xFF2457C5)
private val Green = Color(0xFF159447)
private val Ink = Color(0xFF172B4D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SKTheme { AppRoot() } }
    }
}

@Composable
private fun SKTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Blue,
            secondary = Green,
            background = Color(0xFFF7F9FE),
            surface = Color.White,
            onSurface = Ink
        ),
        content = content
    )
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
            (context as? android.app.Activity)?.runOnUiThread {
                session = restored
                checking = false
            }
        }.start()
    }
    if (checking) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Blue) }
    } else if (session == null) {
        LoginScreen(role = role, onLogin = { identifier, password, onResult ->
            Thread {
                try {
                    val loggedIn = SkAuth.signIn(context, role, identifier, password)
                    (context as? android.app.Activity)?.runOnUiThread { session = loggedIn; onResult(null) }
                } catch (error: Exception) {
                    (context as? android.app.Activity)?.runOnUiThread { onResult(error.message ?: "Login नहीं हो सका।") }
                }
            }.start()
        })
    } else {
        NativeHome(onLogout = {
            val old = session
            session = null
            Thread { SkAuth.signOut(context, old) }.start()
        })
    }
}

@Composable
private fun LoginScreen(role: AppRole, onLogin: (String, String, (String?) -> Unit) -> Unit) {
    var identifier by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val hint = when (role) {
        AppRole.MEMBER -> "Member ID या Registered मोबाइल नंबर"
        AppRole.STAFF -> "Staff ID या Registered मोबाइल नंबर"
        AppRole.SPECIAL_STAFF -> "Special Staff ID (SKSP...)"
        AppRole.ADMIN -> "Admin Email या Registered मोबाइल नंबर"
    }
    Box(Modifier.fillMaxSize().background(Color(0xFFF3F7FE)).padding(22.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Surface(shape = RoundedCornerShape(16.dp), color = Blue, modifier = Modifier.size(54.dp)) {
                    Box(contentAlignment = Alignment.Center) { Text("SK", color = Color.White, fontWeight = FontWeight.Black, fontSize = 20.sp) }
                }
                Text("SK DIGITAL CYBER CAFE", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("\${role.label} Login", color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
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
                Text("SK Digital • Secure Member & Team Access", color = Green, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun NativeHome(onLogout: () -> Unit) {
    val role = BuildConfig.APP_ROLE
    val (title, subtitle, tabs) = when (role) {
        "staff" -> Triple("Staff Dashboard", "आपके काम और ग्राहक सहायता", listOf("Home", "Tasks", "Chat", "Profile"))
        "special_staff" -> Triple("Special Staff", "श्रम विभाग कार्य केंद्र", listOf("Home", "Shram", "Queue", "Profile"))
        "admin" -> Triple("Owner Command Center", "सभी ऐप का केंद्रीय नियंत्रण", listOf("Home", "Work", "Finance", "Security", "Profile"))
        else -> Triple("SK Digital", "सरकारी सेवाएँ • आवेदन • सहायता", listOf("Home", "योजनाएँ", "आवेदन", "Wallet", "Chat", "Profile"))
    }
    var selected by remember { mutableIntStateOf(0) }

    Scaffold(
        containerColor = Color(0xFFF7F9FE),
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { index, tab ->
                    val icon = when (tab) {
                        "Home" -> Icons.Default.Home
                        "Tasks", "Work", "आवेदन" -> Icons.Default.Assignment
                        "Chat" -> Icons.Default.Chat
                        "Wallet", "Finance" -> Icons.Default.AccountBalanceWallet
                        "Shram", "Queue" -> Icons.Default.Folder
                        "Security" -> Icons.Default.Security
                        else -> Icons.Default.Person
                    }
                    NavigationBarItem(
                        selected = selected == index,
                        onClick = { selected = index },
                        icon = { Icon(icon, contentDescription = tab) },
                        label = { Text(tab, fontSize = 10.sp) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(16.dp), color = Blue, modifier = Modifier.size(48.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("SK", color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("SK DIGITAL CYBER CAFE", color = Blue, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Text(title, color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                }
                IconButton(onClick = onLogout) { Icon(Icons.Default.Logout, contentDescription = "Logout", tint = Blue) }
            }

            Card(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    Modifier.background(Brush.linearGradient(listOf(Blue, Color(0xFF477DE0), Green)))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("नमस्ते 👋", color = Color.White.copy(alpha = 0.9f))
                    Text(subtitle, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                    Text("आपका काम, हमारी जिम्मेदारी!", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
                }
            }

            Text(
                when (role) {
                    "admin" -> "Command Center"
                    "staff" -> "आज का कार्य"
                    "special_staff" -> "श्रम विभाग कार्य"
                    else -> "आपकी सेवाएँ"
                },
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Ink
            )

            val cards = when (role) {
                "admin" -> listOf("कुल ग्राहक" to Icons.Default.People, "लंबित आवेदन" to Icons.Default.PendingActions, "भुगतान जाँच" to Icons.Default.Payments, "सुरक्षा ऑडिट" to Icons.Default.Security)
                "staff" -> listOf("मेरे कार्य" to Icons.Default.Assignment, "ग्राहक" to Icons.Default.People, "चैट" to Icons.Default.Chat, "उपस्थिति" to Icons.Default.AccessTime)
                "special_staff" -> listOf("श्रम आवेदन" to Icons.Default.Work, "नई Queue" to Icons.Default.Inbox, "Renewal" to Icons.Default.Event, "ग्राहक" to Icons.Default.People)
                else -> listOf("योजना खोजें" to Icons.Default.Search, "नया आवेदन" to Icons.Default.Description, "मेरा Wallet" to Icons.Default.AccountBalanceWallet, "सहायता चैट" to Icons.Default.Chat)
            }

            cards.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (label, icon) ->
                        Card(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = Color.White)
                        ) {
                            Column(
                                Modifier.fillMaxWidth().padding(15.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Icon(icon, contentDescription = null, tint = Blue, modifier = Modifier.size(27.dp))
                                Text(label, color = Ink, fontWeight = FontWeight.SemiBold)
                                Text("जल्द उपलब्ध", color = Green, fontSize = 11.sp)
                            }
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }

            Surface(color = Color(0xFFEAF1FF), shape = RoundedCornerShape(14.dp)) {
                Text(
                    "Native app foundation • " + role.uppercase(),
                    Modifier.padding(13.dp),
                    color = Blue,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
