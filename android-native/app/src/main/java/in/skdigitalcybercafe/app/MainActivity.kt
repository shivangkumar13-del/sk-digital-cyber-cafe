package com.skdigitalcybercafe.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val RoyalBlue = Color(0xFF1769D2)
private val Green = Color(0xFF138A4B)
private val Ink = Color(0xFF17324F)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SKDigitalApp() }
    }
}

@Composable
private fun SKDigitalApp() {
    var selectedRole by remember { mutableStateOf("Customer") }
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    MaterialTheme(colorScheme = lightColorScheme(primary = RoyalBlue, secondary = Green, background = Color(0xFFF5F9FF))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFFF5F9FF)) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier.size(108.dp).background(
                        Brush.linearGradient(listOf(Color(0xFF2C83EC), Color(0xFF104C9D))),
                        RoundedCornerShape(30.dp)
                    ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SK", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Black)
                        Text("DIGITAL", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("SK Digital Cyber Cafe", fontSize = 25.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                Text("सरकारी सेवाएँ • योजनाएँ • ऑनलाइन आवेदन", color = Color(0xFF60758C), fontSize = 13.sp)
                Spacer(Modifier.height(24.dp))

                Card(
                    Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
                ) {
                    Column(Modifier.padding(20.dp)) {
                        Text("अपना लॉगिन चुनें", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Ink)
                        Spacer(Modifier.height(12.dp))
                        listOf("Customer", "Staff", "Special Staff", "Admin").chunked(2).forEach { rowRoles ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                rowRoles.forEach { role ->
                                    val active = selectedRole == role
                                    OutlinedButton(
                                        onClick = { selectedRole = role },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(13.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (active) Color(0xFFEAF2FF) else Color.White,
                                            contentColor = if (active) RoyalBlue else Ink
                                        ),
                                        border = androidx.compose.foundation.BorderStroke(if (active) 2.dp else 1.dp, if (active) RoyalBlue else Color(0xFFDCE6F2))
                                    ) { Text(role, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        OutlinedTextField(
                            value = account, onValueChange = { account = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("मोबाइल / लॉगिन ID / ईमेल") },
                            singleLine = true, leadingIcon = { Icon(Icons.Default.Person, null) },
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = password, onValueChange = { password = it },
                            modifier = Modifier.fillMaxWidth(), label = { Text("पासवर्ड") },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            leadingIcon = { Icon(Icons.Default.Lock, null) },
                            shape = RoundedCornerShape(14.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Button(
                            onClick = { },
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(15.dp)
                        ) { Text("लॉगिन", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "यह Native ऐप का शुरुआती स्क्रीन है। लॉगिन को Supabase Auth और असली भूमिका-जाँच से जोड़ने के बाद ही उपयोग के लिए जारी किया जाएगा।",
                            color = Color(0xFF71849A), fontSize = 11.sp
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.VerifiedUser, null, tint = Green, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("सुरक्षित • सरल • हमेशा मुफ्त", color = Green, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                }
                Spacer(Modifier.height(24.dp))
                Text("SK DIGITAL CYBER CAFE", color = Color(0xFF8A9BAD), fontSize = 10.sp, letterSpacing = 2.sp)
            }
        }
    }
}
