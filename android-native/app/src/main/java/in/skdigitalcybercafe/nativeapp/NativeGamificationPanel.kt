package `in`.skdigitalcybercafe.nativeapp

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

private val GameNavy = Color(0xFF102A67)
private val GameBlue = Color(0xFF2457C5)
private val GameGold = Color(0xFFF2B84B)

@Composable
fun NativeGamificationPanel(session: AuthSession) {
    var summary by remember(session.userId) { mutableStateOf<JSONObject?>(null) }
    var error by remember(session.userId) { mutableStateOf("") }
    var loading by remember(session.userId) { mutableStateOf(true) }

    LaunchedEffect(session.userId) {
        Thread {
            try {
                val result = JSONObject(NativeData.post(session, "rest/v1/rpc/get_gamification_summary", JSONObject()))
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    summary = result
                    loading = false
                }
            } catch (e: Exception) {
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    error = e.message ?: "Gaming progress अभी लोड नहीं हुआ।"
                    loading = false
                }
            }
        }.start()
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
    ) {
        Column(
            Modifier.background(Brush.linearGradient(listOf(GameNavy, GameBlue, Color(0xFF477DE0))))
                .fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("🏆  PLAYER PROGRESS", color = GameGold, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, letterSpacing = 1.sp)
                    Text("आपका Gaming Rank", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                }
                if (summary != null) {
                    Surface(color = GameGold, shape = RoundedCornerShape(14.dp)) {
                        Text(summary!!.optString("rank", "Rookie").uppercase(), Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            color = GameNavy, fontWeight = FontWeight.Black, fontSize = 10.sp)
                    }
                }
            }
            if (loading) {
                LinearProgressIndicator(Modifier.fillMaxWidth(), color = GameGold, trackColor = Color.White.copy(alpha = .25f))
            } else if (summary != null) {
                val data = summary!!
                val xp = data.optInt("xp", 0)
                val level = data.optInt("level", 1)
                val next = data.optInt("next_level_xp", 500).coerceAtLeast(1)
                val progress = ((xp % 500).toFloat() / 500f).coerceIn(0f, 1f)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GameStat("LEVEL", level.toString(), Modifier.weight(1f))
                    GameStat("XP SCORE", xp.toString(), Modifier.weight(1f))
                    GameStat("COMPLETED", data.optInt("completed").toString(), Modifier.weight(1f))
                    GameStat("ACTIVE", data.optInt("active").toString(), Modifier.weight(1f))
                }
                Text("Level $level  •  अगला Level: $next XP", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                LinearProgressIndicator(progress = progress, modifier = Modifier.fillMaxWidth().height(7.dp),
                    color = GameGold, trackColor = Color.White.copy(alpha = .28f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🎯 DAILY MISSION", color = GameGold, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${data.optInt("mission_progress")}/${data.optInt("mission_target", 1)} आज", color = Color.White, fontSize = 11.sp)
                }
                Text(
                    when (data.optString("role")) {
                        "member" -> "आज कम-से-कम 1 आवेदन दर्ज करें।"
                        "staff" -> "आज कम-से-कम 1 सौंपा गया कार्य पूरा करें।"
                        "special_staff" -> "आज कम-से-कम 1 श्रम आवेदन पूरा करें।"
                        else -> "आज टीम का कम-से-कम 1 कार्य पूरा करवाएँ।"
                    },
                    color = Color.White.copy(alpha = .92f), fontSize = 11.sp
                )
                val badges = data.optJSONArray("badges")
                if (badges != null && badges.length() > 0) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        for (i in 0 until badges.length()) {
                            Surface(color = Color.White.copy(alpha = .16f), shape = RoundedCornerShape(20.dp)) {
                                Text("✦ ${badges.optString(i)}", Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    Text("पहला काम पूरा करके अपना पहला Badge हासिल करें।", color = Color.White.copy(alpha = .85f), fontSize = 10.sp)
                }
                Text("XP केवल Progress Score है; यह Wallet Coin या नकद राशि नहीं है।", color = Color.White.copy(alpha = .78f), fontSize = 9.sp)
            } else {
                Text(error.ifBlank { "Gaming progress उपलब्ध नहीं है।" }, color = Color.White, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun GameStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Color.White.copy(alpha = .13f), RoundedCornerShape(12.dp)).padding(9.dp)) {
        Text(value, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, maxLines = 1)
        Text(label, color = Color.White.copy(alpha = .82f), fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}
