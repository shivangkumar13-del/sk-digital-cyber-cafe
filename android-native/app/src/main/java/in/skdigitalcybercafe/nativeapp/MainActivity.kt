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
        setContent { SKTheme { NativeHome() } }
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
private fun NativeHome() {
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
                Icon(Icons.Default.NotificationsNone, contentDescription = "Notifications", tint = Blue)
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
