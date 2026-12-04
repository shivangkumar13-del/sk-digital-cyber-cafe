package com.skdigitalcybercafe.app

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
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
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

private val Blue = Color(0xFF1769D2)
private val Green = Color(0xFF138A4B)
private val Ink = Color(0xFF17324F)
private val Pale = Color(0xFFF5F9FF)
private const val BASE = BuildConfig.SUPABASE_URL
private const val API_KEY = BuildConfig.SUPABASE_ANON_KEY

data class SkSession(val access: String, val refresh: String, val uid: String, val role: String, val name: String)
data class Section(val title: String, val rows: List<JSONObject>, val empty: String)

private object SecureSession {
    private fun prefs(c: Context) = EncryptedSharedPreferences.create(
        c, "sk_native_session",
        MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    fun save(c: Context, s: SkSession) { prefs(c).edit().putString("a",s.access).putString("r",s.refresh).putString("u",s.uid).putString("role",s.role).putString("name",s.name).apply() }
    fun get(c: Context): SkSession? { val p=prefs(c); val a=p.getString("a",null)?:return null; val r=p.getString("r",null)?:return null; val u=p.getString("u",null)?:return null; return SkSession(a,r,u,p.getString("role","Customer")?:"Customer",p.getString("name","Customer")?:"Customer") }
    fun clear(c: Context) { prefs(c).edit().clear().apply() }
}

private object SkApi {
    private val client = OkHttpClient.Builder().connectTimeout(20,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).build()
    private val media = "application/json; charset=utf-8".toMediaType()
    private data class Result(val code:Int,val body:String)
    private fun raw(path:String, method:String="GET", token:String?=null, body:JSONObject?=null):Result {
        val b=Request.Builder().url(BASE.trimEnd('/')+path).addHeader("apikey",API_KEY).addHeader("Accept","application/json")
        if(!token.isNullOrBlank()) b.addHeader("Authorization","Bearer $token")
        val rb=body?.toString()?.toRequestBody(media)
        when(method) { "POST"->b.post(rb?: "{}".toRequestBody(media)); "PATCH"->b.patch(rb?: "{}".toRequestBody(media)); "PUT"->b.put(rb?: "{}".toRequestBody(media)); "DELETE"->b.delete(); else->b.get() }
        client.newCall(b.build()).execute().use { return Result(it.code,it.body?.string().orEmpty()) }
    }
    private fun err(body:String, fallback:String):String = try { val j=JSONObject(body); j.optString("message").ifBlank { j.optString("msg").ifBlank { j.optString("error_description").ifBlank { j.optString("error").ifBlank { fallback } } } } } catch(_:Exception){fallback}
    suspend fun signIn(email:String,password:String):JSONObject=withContext(Dispatchers.IO) {
        val r=raw("/auth/v1/token?grant_type=password","POST",body=JSONObject().put("email",email).put("password",password))
        if(r.code !in 200..299) throw IOException(err(r.body,"Login ID या Password सही नहीं है।")); JSONObject(r.body)
    }
    private suspend fun staffSignIn(id:String,password:String):JSONObject=withContext(Dispatchers.IO) {
        val r=raw("/functions/v1/staff-mobile-login","POST",body=JSONObject().put("identifier",id).put("password",password))
        if(r.code !in 200..299) throw IOException(err(r.body,"Staff Login नहीं हुआ।"))
        JSONObject(r.body).optJSONObject("session")?:throw IOException("Staff session नहीं मिली।")
    }
    suspend fun user(token:String):JSONObject=withContext(Dispatchers.IO) {
        val r=raw("/auth/v1/user","GET",token); if(r.code !in 200..299) throw IOException(err(r.body,"Login session जाँची नहीं जा सकी।")); JSONObject(r.body)
    }
    private suspend fun verify(role:String,uid:String,token:String):String=withContext(Dispatchers.IO) {
        val (table,fields)=when(role) {
            "Admin"->"admin_users" to "display_name,active"
            "Staff"->"staff_profiles" to "staff_name,active"
            "Special Staff"->"special_staff_profiles" to "full_name,active"
            else->"customer_profiles" to "full_name,account_status"
        }
        val r=raw("/rest/v1/$table?select=$fields&user_id=eq.$uid&limit=1","GET",token)
        if(r.code !in 200..299) throw IOException(err(r.body,"Account की भूमिका सत्यापित नहीं हुई।"))
        val a=JSONArray(r.body); if(a.length()==0) throw IOException("यह Login चुने गए $role खाते से जुड़ा नहीं है।")
        val p=a.getJSONObject(0)
        if(role=="Customer") { if(p.optString("account_status")!="Active") throw IOException("आपकी Customer ID Active नहीं है। Admin Approval / सहायता लें।") }
        else if(!p.optBoolean("active",false)) throw IOException("यह ID Active नहीं है। Admin से संपर्क करें।")
        when(role) { "Admin"->p.optString("display_name").ifBlank{"Admin"}; "Staff"->p.optString("staff_name").ifBlank{"Staff"}; else->p.optString("full_name").ifBlank{role} }
    }
    suspend fun login(c:Context,role:String,id:String,password:String):SkSession {
        if(API_KEY.isBlank()) throw IOException("Supabase public key सेट नहीं है।")
        if(id.isBlank()||password.isBlank()) throw IOException("Login ID और Password भरें।")
        val auth=when(role) {
            "Staff"->staffSignIn(id.trim(),password)
            "Special Staff"->{val code=id.trim().uppercase(); if(!code.matches(Regex("SKSP[A-Z0-9]{6,12}"))) throw IOException("सही Special Staff ID भरें।"); signIn(code.lowercase()+"@special.skdigital.test",password)}
            "Customer"->{val v=id.trim(); val email=when { v.matches(Regex("[6-9][0-9]{9}"))->v+"@skdigital.test"; v.uppercase().matches(Regex("SKC[A-Z2-9]{8}"))->v.lowercase()+"@skdigital.test"; else->throw IOException("सही Customer ID या 10 अंकों का मोबाइल डालें।") }; signIn(email,password)}
            else->{if(!id.contains("@")) throw IOException("Admin Email ID भरें।"); signIn(id.trim().lowercase(),password)}
        }
        val access=auth.optString("access_token"); val refresh=auth.optString("refresh_token")
        if(access.isBlank()||refresh.isBlank()) throw IOException("Secure Login session नहीं मिली।")
        val u=user(access); val uid=u.optString("id"); val name=verify(role,uid,access)
        return SkSession(access,refresh,uid,role,name).also { SecureSession.save(c,it) }
    }
    private suspend fun refresh(c:Context,s:SkSession):SkSession?=withContext(Dispatchers.IO) {
        try { val r=raw("/auth/v1/token?grant_type=refresh_token","POST",body=JSONObject().put("refresh_token",s.refresh)); if(r.code !in 200..299)return@withContext null; val j=JSONObject(r.body); val n=s.copy(access=j.optString("access_token"),refresh=j.optString("refresh_token",s.refresh)); if(n.access.isBlank())null else n.also{SecureSession.save(c,it)} } catch(_:Exception){null}
    }
    private suspend fun authorized(c:Context,path:String):String=withContext(Dispatchers.IO) {
        var s=SecureSession.get(c)?:throw IOException("कृपया Login करें।")
        var r=raw(path,"GET",s.access)
        if(r.code==401) { s=refresh(c,s)?:run{SecureSession.clear(c);throw IOException("Login session समाप्त है। दोबारा Login करें।")}; r=raw(path,"GET",s.access) }
        if(r.code !in 200..299) throw IOException(err(r.body,"डेटा लोड नहीं हुआ।")); r.body
    }
    suspend fun restore(c:Context):SkSession? {
        val s=SecureSession.get(c)?:return null
        val n=refresh(c,s)?:run{SecureSession.clear(c);return null}
        val u=user(n.access); val name=verify(n.role,u.optString("id"),n.access)
        return n.copy(uid=u.optString("id"),name=name).also{SecureSession.save(c,it)}
    }
    private suspend fun rows(c:Context,path:String):List<JSONObject> { val a=JSONArray(authorized(c,"/rest/v1/$path")); return (0 until a.length()).map{a.getJSONObject(it)} }
    suspend fun sections(c:Context,s:SkSession,tab:String):List<Section> {
        val id=s.uid
        val specs:List<Triple<String,String,String>> = when(s.role) {
            "Customer"->when(tab) {
                "योजनाएँ"->listOf(Triple("सरकारी योजनाएँ","public_schemes?select=title,category,summary,benefits,eligibility,official_url&active=eq.true&order=featured.desc,sort_order.asc&limit=30","योजनाएँ अभी उपलब्ध नहीं हैं।"))
                "सूचनाएँ"->listOf(Triple("मेरी सूचनाएँ","user_notifications?select=title,body,created_at,read_at&recipient_user_id=eq.$id&order=created_at.desc&limit=30","कोई नई सूचना नहीं है।"))
                else->listOf(Triple("मेरे आवेदन","applications?select=application_number,applicant_name,service,status,created_at,message&customer_user_id=eq.$id&order=created_at.desc&limit=50","अभी कोई आवेदन नहीं है।"))
            }
            "Staff"->when(tab) {
                "मेरे काम"->listOf(Triple("मेरे बनाए आवेदन","applications?select=application_number,applicant_name,mobile,service,status,created_at&staff_user_id=eq.$id&order=created_at.desc&limit=40","अभी कोई आवेदन नहीं है।"))
                "टीम संदेश"->listOf(Triple("काम के संदेश","work_inbox_items?select=subject,customer_name,customer_mobile,status,details,created_at&recipient_user_id=eq.$id&order=created_at.desc&limit=40","कोई नया संदेश नहीं है।"))
                else->listOf(Triple("मुझे दिए गए काम","work_assignments?select=id,application_id,scheme_title,status,instructions,deadline,created_at&staff_user_id=eq.$id&order=created_at.desc&limit=50","अभी कोई काम Assign नहीं हुआ है।"))
            }
            "Special Staff"->when(tab) {
                "दस्तावेज़ अनुरोध"->listOf(Triple("दस्तावेज़ अनुरोध","application_document_requests?select=id,requested_document,request_note,status,created_at,special_staff_application_id&requested_by_role=eq.admin&order=created_at.desc&limit=40","कोई दस्तावेज़ अनुरोध नहीं है।"))
                else->listOf(Triple("मेरे श्रमिक आवेदन","special_staff_applications?select=id,applicant_name,applicant_mobile,scheme_name,status,created_at,renewal_due_at,staff_note&special_staff_user_id=eq.$id&order=created_at.desc&limit=50","अभी कोई आवेदन नहीं है।"))
            }
            else->when(tab) {
                "Guest Requests"->listOf(Triple("Guest / Customer Requests","public_service_requests?select=request_number,full_name,mobile,service_name,status,created_at,customer_verified&order=created_at.desc&limit=60","कोई नया Request नहीं है।"))
                "Staff"->listOf(Triple("Staff Team","staff_profiles?select=staff_name,staff_code,mobile,active&order=created_at.desc&limit=60","Staff सूची खाली है।"),Triple("Special Staff Team","special_staff_profiles?select=full_name,special_staff_code,mobile,active&order=created_at.desc&limit=60","Special Staff सूची खाली है।"))
                "योजनाएँ"->listOf(Triple("योजना सूची","public_schemes?select=title,category,active,featured&order=sort_order.asc&limit=60","योजनाएँ उपलब्ध नहीं हैं।"))
                else->listOf(Triple("सभी आवेदन","applications?select=application_number,applicant_name,mobile,service,status,created_at&order=created_at.desc&limit=60","अभी कोई आवेदन नहीं है।"),Triple("श्रमिक आवेदन","special_staff_applications?select=applicant_name,applicant_mobile,scheme_name,status,created_at&order=created_at.desc&limit=30","अभी कोई श्रमिक आवेदन नहीं है।"))
            }
        }
        return specs.map { (title,path,empty) -> Section(title,try{rows(c,path)}catch(e:Exception){listOf(JSONObject().put("_error",e.message?:"डेटा लोड नहीं हुआ।"))},empty) }
    }
}

class MainActivity:ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState); setContent{ SKApp(this) }}
}

@Composable
private fun SKApp(context:Context) {
    var role by remember{mutableStateOf("Customer")}
    var id by remember{mutableStateOf("")}
    var password by remember{mutableStateOf("")}
    var session by remember{mutableStateOf<SkSession?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("")}
    var tab by remember{mutableStateOf("मेरे आवेदन")}
    var sections by remember{mutableStateOf<List<Section>>(emptyList())}
    var loading by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    MaterialTheme(colorScheme=lightColorScheme(primary=Blue,secondary=Green,background=Pale)) {
        Surface(Modifier.fillMaxSize(),color=Pale) {
            LaunchedEffect(Unit){busy=true;try{session=SkApi.restore(context)}catch(_:Exception){SecureSession.clear(context)};busy=false}
            LaunchedEffect(session?.uid,tab){val s=session?:return@LaunchedEffect;loading=true;try{sections=SkApi.sections(context,s,tab);message=""}catch(e:Exception){message=e.message?:"डेटा लोड नहीं हुआ।"};loading=false}
            if(session==null) Login(role,id,password,busy,message,{role=it},{id=it},{password=it}) {
                busy=true;message=""
                scope.launch { try {session=SkApi.login(context,role,id,password);tab=when(role){"Customer"->"मेरे आवेदन";"Staff"->"मेरे Assignments";"Special Staff"->"मेरे आवेदन";else->"Applications"};password=""}catch(e:Exception){message=e.message?:"Login नहीं हुआ।"}finally{busy=false} }
            } else Dashboard(session!!,tab,sections,loading,message,{tab=it},{
                session?.let { s -> loading=true;scope.launch{try{sections=SkApi.sections(context,s,tab);message=""}catch(e:Exception){message=e.message?:"Refresh नहीं हुआ।"}finally{loading=false}} }
            }) { SecureSession.clear(context);session=null;sections=emptyList();id="";password="";tab="मेरे आवेदन";message="" }
        }
    }
}

@Composable
private fun Login(role:String,id:String,password:String,busy:Boolean,message:String,onRole:(String)->Unit,onId:(String)->Unit,onPassword:(String)->Unit,onLogin:()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Spacer(Modifier.height(10.dp))
        Box(Modifier.size(104.dp).background(Brush.linearGradient(listOf(Color(0xFF2C83EC),Color(0xFF104C9D))),RoundedCornerShape(28.dp)),contentAlignment=Alignment.Center){
            Column(horizontalAlignment=Alignment.CenterHorizontally){Text("SK",color=Color.White,fontSize=36.sp,fontWeight=FontWeight.Black);Text("DIGITAL",color=Color.White,fontSize=10.sp,fontWeight=FontWeight.Bold,letterSpacing=2.sp)}
        }
        Spacer(Modifier.height(14.dp));Text("SK Digital Cyber Cafe",fontSize=24.sp,fontWeight=FontWeight.ExtraBold,color=Ink)
        Text("सरकारी सेवाएँ • योजनाएँ • ऑनलाइन आवेदन",color=Color(0xFF60758C),fontSize=13.sp)
        Spacer(Modifier.height(22.dp))
        Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp),colors=CardDefaults.cardColors(containerColor=Color.White),elevation=CardDefaults.cardElevation(5.dp)){
            Column(Modifier.padding(18.dp)){
                Text("अपना लॉगिन चुनें",fontSize=19.sp,fontWeight=FontWeight.Bold,color=Ink);Spacer(Modifier.height(12.dp))
                listOf("Customer","Staff","Special Staff","Admin").chunked(2).forEach{r->Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){r.forEach{v->val active=role==v;OutlinedButton(onClick={onRole(v)},modifier=Modifier.weight(1f),shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.outlinedButtonColors(containerColor=if(active)Color(0xFFEAF2FF) else Color.White,contentColor=if(active)Blue else Ink),border=androidx.compose.foundation.BorderStroke(if(active)2.dp else 1.dp,if(active)Blue else Color(0xFFDCE6F2))){Text(v,fontSize=12.sp)}}}}
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(id,onId,modifier=Modifier.fillMaxWidth(),label={Text(when(role){"Customer"->"Customer ID / मोबाइल";"Staff"->"Staff ID / मोबाइल";"Special Staff"->"Special Staff ID";else->"Admin Email ID"})},singleLine=true,leadingIcon={Icon(Icons.Default.Person,null)},shape=RoundedCornerShape(13.dp))
                Spacer(Modifier.height(9.dp))
                OutlinedTextField(password,onPassword,modifier=Modifier.fillMaxWidth(),label={Text("पासवर्ड")},singleLine=true,visualTransformation=PasswordVisualTransformation(),leadingIcon={Icon(Icons.Default.Lock,null)},shape=RoundedCornerShape(13.dp))
                Spacer(Modifier.height(14.dp))
                Button(onClick=onLogin,enabled=!busy,modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(14.dp)){if(busy)CircularProgressIndicator(Modifier.size(19.dp),color=Color.White,strokeWidth=2.dp) else Text("Secure Login",fontWeight=FontWeight.Bold,fontSize=16.sp)}
                if(message.isNotBlank()){Spacer(Modifier.height(10.dp));Text(message,color=Color(0xFFB3261E),fontSize=12.sp)}
                Spacer(Modifier.height(8.dp));Text("आपकी ID और भूमिका सुरक्षित रूप से सत्यापित होती है।",color=Color(0xFF71849A),fontSize=11.sp)
            }
        }
        Spacer(Modifier.height(18.dp));Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.VerifiedUser,null,tint=Green,modifier=Modifier.size(17.dp));Spacer(Modifier.width(6.dp));Text("सुरक्षित • सरल • हमेशा मुफ्त",color=Green,fontWeight=FontWeight.SemiBold,fontSize=13.sp)}
    }
}

private fun tabs(role:String)=when(role){"Customer"->listOf("मेरे आवेदन","योजनाएँ","सूचनाएँ");"Staff"->listOf("मेरे Assignments","मेरे काम","टीम संदेश");"Special Staff"->listOf("मेरे आवेदन","दस्तावेज़ अनुरोध");else->listOf("Applications","Guest Requests","Staff","योजनाएँ")}

@Composable
private fun Dashboard(s:SkSession,tab:String,sections:List<Section>,loading:Boolean,message:String,onTab:(String)->Unit,onRefresh:()->Unit,onLogout:()->Unit) {
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Blue,Color(0xFF2C83EC)))).padding(16.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text("SK Digital Cyber Cafe",color=Color.White,fontWeight=FontWeight.ExtraBold,fontSize=17.sp);Text(s.role+" • "+s.name,color=Color(0xFFEAF2FF),fontSize=12.sp)}
            IconButton(onClick=onRefresh){Icon(Icons.Default.Refresh,null,tint=Color.White)}
            TextButton(onClick=onLogout){Text("Logout",color=Color.White,fontWeight=FontWeight.Bold)}
        }
        Text(when(s.role){"Customer"->"नमस्ते "+s.name+"!";"Staff"->"आपके काम और Assignments";"Special Staff"->"श्रम विभाग कार्य पोर्टल";else->"Admin Control Dashboard"},Modifier.padding(start=17.dp,top=17.dp,bottom=10.dp),color=Ink,fontWeight=FontWeight.Bold,fontSize=19.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){tabs(s.role).forEach{FilterChip(selected=tab==it,onClick={onTab(it)},label={Text(it,fontSize=11.sp)},colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Color(0xFFDCEAFF),selectedLabelColor=Blue))}}
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=7.dp),color=Blue)
        if(message.isNotBlank())Text(message,Modifier.padding(14.dp),color=Color(0xFFB3261E),fontSize=12.sp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(15.dp)){
            sections.forEach{section->
                Text(section.title,color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.height(8.dp))
                if(section.rows.isEmpty())Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color.White)){Text(section.empty,Modifier.padding(15.dp),color=Color(0xFF71849A),fontSize=13.sp)}
                section.rows.forEach{item->
                    if(item.has("_error"))Card(Modifier.fillMaxWidth().padding(bottom=8.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFFFFF4F2))){Text(item.optString("_error"),Modifier.padding(13.dp),color=Color(0xFFB3261E),fontSize=12.sp)}
                    else{
                        val heading=listOf("title","scheme_title","applicant_name","full_name","subject","service","service_name","request_number","staff_name","customer_name","scheme_name").firstNotNullOfOrNull{key->item.optString(key).takeIf{it.isNotBlank()}}?:"रिकॉर्ड"
                        val detail=listOf("application_number","mobile","applicant_mobile","category","instructions","summary","customer_mobile","special_staff_code","staff_code").mapNotNull{key->item.optString(key).takeIf{it.isNotBlank()}}.joinToString(" • ")
                        val status=item.optString("status").ifBlank{item.optString("account_status").ifBlank{if(item.has("active"))if(item.optBoolean("active"))"Active" else "Inactive" else ""}}
                        Card(Modifier.fillMaxWidth().padding(bottom=8.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(15.dp),elevation=CardDefaults.cardElevation(1.dp)){
                            Column(Modifier.padding(13.dp)){
                                Row(verticalAlignment=Alignment.CenterVertically){Text(heading,Modifier.weight(1f),color=Ink,fontWeight=FontWeight.Bold,fontSize=13.sp);if(status.isNotBlank())Surface(color=if(status.contains("complete",true)||status=="Active")Color(0xFFE3F5E9) else Color(0xFFFFF3DB),shape=RoundedCornerShape(30.dp)){Text(status,Modifier.padding(horizontal=8.dp,vertical=4.dp),fontSize=10.sp,color=if(status=="Active"||status.contains("complete",true))Green else Color(0xFF8A5A00))}}
                                if(detail.isNotBlank()){Spacer(Modifier.height(5.dp));Text(detail,color=Color(0xFF60758C),fontSize=11.sp)}
                                val body=item.optString("body").ifBlank{item.optString("benefits").ifBlank{item.optString("details").ifBlank{item.optString("staff_note")}}}
                                if(body.isNotBlank()){Spacer(Modifier.height(5.dp));Text(body,color=Color(0xFF536A80),fontSize=12.sp,maxLines=3)}
                            }
                        }
                    }
                }
                Spacer(Modifier.height(15.dp))
            }
            if(sections.isEmpty()&&!loading)Text("Refresh दबाकर डेटा दोबारा लोड करें।",color=Color(0xFF71849A))
            Text("सभी सेवाएँ हमेशा मुफ्त • SK Digital Cyber Cafe",Modifier.fillMaxWidth().padding(vertical=15.dp),color=Green,fontSize=12.sp)
        }
    }
}
