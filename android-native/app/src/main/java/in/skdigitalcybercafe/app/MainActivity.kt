package com.skdigitalcybercafe.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.Base64
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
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
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private val Blue = Color(0xFF1769D2)
private val Green = Color(0xFF138A4B)
private val Ink = Color(0xFF17324F)
private val Pale = Color(0xFFF5F9FF)
private const val BASE = BuildConfig.SUPABASE_URL
private const val API_KEY = BuildConfig.SUPABASE_ANON_KEY

data class SkSession(val access: String, val refresh: String, val uid: String, val role: String, val name: String, val mustChangePassword:Boolean=false)
data class Section(val title: String, val rows: List<JSONObject>, val empty: String)

private object SecureSession {
    private fun prefs(c: Context) = EncryptedSharedPreferences.create(
        c, "sk_native_session",
        MasterKey.Builder(c).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )
    fun save(c: Context, s: SkSession) { prefs(c).edit().putString("a",s.access).putString("r",s.refresh).putString("u",s.uid).putString("role",s.role).putString("name",s.name).putBoolean("m",s.mustChangePassword).apply() }
    fun get(c: Context): SkSession? { val p=prefs(c); val a=p.getString("a",null)?:return null; val r=p.getString("r",null)?:return null; val u=p.getString("u",null)?:return null; return SkSession(a,r,u,p.getString("role","Customer")?:"Customer",p.getString("name","Customer")?:"Customer",p.getBoolean("m",false)) }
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
        if(role=="Customer") { val status=p.optString("account_status").trim(); if(!status.equals("Active",ignoreCase=true)) throw IOException("आपकी Customer ID Active नहीं है। वर्तमान स्थिति: "+status.ifBlank{"Unknown"}+". Admin Approval / सहायता लें।") }
        else if(!p.optBoolean("active",false)) throw IOException("यह ID Active नहीं है। Admin से संपर्क करें।")
        when(role) { "Admin"->p.optString("display_name").ifBlank{"Admin"}; "Staff"->p.optString("staff_name").ifBlank{"Staff"}; else->p.optString("full_name").ifBlank{role} }
    }
    suspend fun guestRequest(name:String,mobile:String,type:String,service:String,details:String):JSONObject=withContext(Dispatchers.IO) {
        val body=JSONObject().put("p_full_name",name).put("p_mobile",mobile).put("p_request_type",type).put("p_service_name",service).put("p_details",details)
        val r=raw("/rest/v1/rpc/submit_public_service_request","POST",body=body)
        if(r.code !in 200..299) throw IOException(err(r.body,"अनुरोध जमा नहीं हुआ।"))
        JSONObject(r.body)
    }
    private suspend fun uploadDocumentBytes(s:SkSession,applicationId:String,fileName:String,mime:String,bytes:ByteArray,documentType:String="Customer Document"):String=withContext(Dispatchers.IO) {
        if(bytes.isEmpty()||bytes.size>5*1024*1024) throw IOException("फाइल खाली है या 5 MB से बड़ी है।")
        if(mime !in listOf("application/pdf","image/jpeg","image/png")) throw IOException("केवल PDF, JPG या PNG फाइल स्वीकार है।")
        val multipart=MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("application_id",applicationId)
            .addFormDataPart("document_type",documentType)
            .addFormDataPart("notes","Android App upload")
            .addFormDataPart("file",fileName,bytes.toRequestBody(mime.toMediaType()))
            .build()
        val request=Request.Builder().url(BASE.trimEnd('/')+"/functions/v1/customer-documents")
            .addHeader("apikey",API_KEY).addHeader("Authorization","Bearer ${s.access}")
            .post(multipart).build()
        client.newCall(request).execute().use {
            val response=it.body?.string().orEmpty()
            if(it.code !in 200..299) throw IOException(err(response,"दस्तावेज़ अपलोड नहीं हुआ।"))
            val result=JSONObject(response)
            if(!result.optBoolean("success",false)) throw IOException(result.optString("error","दस्तावेज़ अपलोड नहीं हुआ।"))
            result.optString("message").ifBlank{"दस्तावेज़ सफलतापूर्वक जमा हो गया।"}
        }
    }
    suspend fun uploadStaffFinalDocument(c:Context,s:SkSession,applicationId:String,assignmentId:String,uri:Uri):String=withContext(Dispatchers.IO) {
        if(s.role!="Staff") throw IOException("यह सुविधा केवल Staff के लिए है।")
        val mime=c.contentResolver.getType(uri) ?: throw IOException("PDF, JPG या PNG फाइल चुनें।")
        if(mime !in listOf("application/pdf","image/jpeg","image/png")) throw IOException("केवल PDF, JPG या PNG स्वीकार हैं।")
        val bytes=c.contentResolver.openInputStream(uri)?.use{it.readBytes()} ?: throw IOException("फाइल पढ़ी नहीं जा सकी।")
        if(bytes.isEmpty()||bytes.size>5*1024*1024) throw IOException("फाइल खाली है या 5 MB से बड़ी है।")
        val ext=when(mime){"application/pdf"->"pdf";"image/png"->"png";else->"jpg"}
        val fileName="staff_final_${System.currentTimeMillis()}.$ext"
        val path="$applicationId/staff/$assignmentId/$fileName"
        val upload=Request.Builder().url(BASE.trimEnd('/')+"/storage/v1/object/application-documents/"+path.split("/").joinToString("/") { java.net.URLEncoder.encode(it,"UTF-8") })
            .addHeader("apikey",API_KEY).addHeader("Authorization","Bearer ${s.access}")
            .addHeader("Content-Type",mime).addHeader("x-upsert","false")
            .post(bytes.toRequestBody(mime.toMediaType())).build()
        client.newCall(upload).execute().use { if(it.code !in 200..299) throw IOException(err(it.body?.string().orEmpty(),"Final document upload नहीं हुआ।")) }
        val meta=JSONObject().put("application_id",applicationId).put("assignment_id",assignmentId)
            .put("uploaded_by",s.uid).put("uploader_role","staff").put("file_name",fileName)
            .put("file_path",path).put("mime_type",mime).put("file_size",bytes.size)
            .put("document_type","Final Document").put("notes","Staff final file uploaded from Android app")
        val save=raw("/rest/v1/application_documents","POST",s.access,meta)
        if(save.code !in 200..299) throw IOException(err(save.body,"फाइल Storage में पहुँची, लेकिन आवेदन में दर्ज नहीं हुई। Admin से संपर्क करें।"))
        fileName
    }
    suspend fun uploadLockerDocument(c:Context,s:SkSession,uri:Uri):String=withContext(Dispatchers.IO) {
        if(s.role!="Customer") throw IOException("Document Locker केवल Customer के लिए है।")
        val mime=c.contentResolver.getType(uri) ?: throw IOException("PDF, JPG या PNG फाइल चुनें।")
        if(mime !in listOf("application/pdf","image/jpeg","image/png")) throw IOException("केवल PDF, JPG और PNG स्वीकार हैं।")
        val bytes=c.contentResolver.openInputStream(uri)?.use{it.readBytes()} ?: throw IOException("फाइल पढ़ी नहीं जा सकी।")
        if(bytes.isEmpty()||bytes.size>5*1024*1024) throw IOException("फाइल खाली है या 5 MB से बड़ी है।")
        val ext=when(mime){"application/pdf"->"pdf";"image/png"->"png";else->"jpg"}
        val fileName="document_${System.currentTimeMillis()}.$ext"
        val path="${s.uid}/$fileName"
        val encoded=path.split("/").joinToString("/") { java.net.URLEncoder.encode(it,"UTF-8") }
        val upload=Request.Builder().url(BASE.trimEnd('/')+"/storage/v1/object/customer-document-locker/"+encoded)
            .addHeader("apikey",API_KEY).addHeader("Authorization","Bearer ${s.access}")
            .addHeader("Content-Type",mime).addHeader("x-upsert","false")
            .post(bytes.toRequestBody(mime.toMediaType())).build()
        client.newCall(upload).execute().use { if(it.code !in 200..299) throw IOException(err(it.body?.string().orEmpty(),"Document Locker में अपलोड नहीं हुआ।")) }
        val meta=JSONObject().put("customer_user_id",s.uid).put("file_name",fileName)
            .put("file_path",path).put("mime_type",mime).put("file_size",bytes.size).put("document_type","Customer Document")
        val save=raw("/rest/v1/customer_document_locker","POST",s.access,meta)
        if(save.code !in 200..299) {
            val del=Request.Builder().url(BASE.trimEnd('/')+"/storage/v1/object/customer-document-locker/"+encoded)
                .addHeader("apikey",API_KEY).addHeader("Authorization","Bearer ${s.access}").delete().build()
            client.newCall(del).execute().close()
            throw IOException(err(save.body,"फाइल अपलोड हुई, लेकिन Locker में रिकॉर्ड सेव नहीं हुआ।"))
        }
        "दस्तावेज़ Locker में सुरक्षित हो गया।"
    }
    suspend fun lockerDocumentSignedUrl(s:SkSession,path:String):String=withContext(Dispatchers.IO) {
        val encoded=path.split("/").joinToString("/") { java.net.URLEncoder.encode(it,"UTF-8") }
        val r=raw("/storage/v1/object/sign/customer-document-locker/"+encoded,"POST",s.access,JSONObject().put("expiresIn",600))
        if(r.code !in 200..299) throw IOException(err(r.body,"दस्तावेज़ का सुरक्षित लिंक नहीं बन पाया।"))
        val signed=JSONObject(r.body).optString("signedURL")
        if(signed.isBlank()) throw IOException("दस्तावेज़ का सुरक्षित लिंक नहीं मिला।")
        if(signed.startsWith("http")) signed else BASE.trimEnd('/')+"/storage/v1"+(if(signed.startsWith("/"))signed else "/$signed")
    }
    suspend fun deleteLockerDocument(s:SkSession,id:String,path:String)=withContext(Dispatchers.IO) {
        if(s.role!="Customer") throw IOException("केवल Customer अपना दस्तावेज़ हटा सकता है।")
        val encoded=path.split("/").joinToString("/") { java.net.URLEncoder.encode(it,"UTF-8") }
        val del=Request.Builder().url(BASE.trimEnd('/')+"/storage/v1/object/customer-document-locker/"+encoded)
            .addHeader("apikey",API_KEY).addHeader("Authorization","Bearer ${s.access}").delete().build()
        client.newCall(del).execute().use { if(it.code !in 200..299) throw IOException(err(it.body?.string().orEmpty(),"फाइल हटाई नहीं जा सकी।")) }
        val r=raw("/rest/v1/customer_document_locker?id=eq.$id","DELETE",s.access)
        if(r.code !in 200..299) throw IOException(err(r.body,"फाइल हट गई, लेकिन रिकॉर्ड हटाने में समस्या आई।"))
    }
    suspend fun uploadCustomerDocument(c:Context,s:SkSession,applicationId:String,uri:Uri,documentType:String="Customer Document"):String=withContext(Dispatchers.IO) {
        val mime=c.contentResolver.getType(uri) ?: throw IOException("केवल PDF, JPG या PNG फाइल चुनें।")
        val bytes=c.contentResolver.openInputStream(uri)?.use{it.readBytes()} ?: throw IOException("फाइल पढ़ी नहीं जा सकी।")
        val ext=when(mime){"application/pdf"->"pdf";"image/png"->"png";"image/jpeg"->"jpg";else->throw IOException("केवल PDF, JPG या PNG फाइल स्वीकार है।")}
        uploadDocumentBytes(s,applicationId,"customer_${System.currentTimeMillis()}.$ext",mime,bytes,documentType)
    }
    suspend fun uploadCameraDocument(s:SkSession,applicationId:String,bitmap:Bitmap):String=withContext(Dispatchers.IO) {
        val out=ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG,88,out)
        uploadDocumentBytes(s,applicationId,"camera_${System.currentTimeMillis()}.jpg","image/jpeg",out.toByteArray())
    }
    private suspend fun customerChatAction(s:SkSession,body:JSONObject):JSONObject=withContext(Dispatchers.IO) {
        val r=raw("/functions/v1/customer-chat","POST",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"Chat सेवा उपलब्ध नहीं है।"))
        val result=JSONObject(r.body)
        if(!result.optBoolean("success",false)) throw IOException(result.optString("error","Chat अनुरोध पूरा नहीं हुआ।"))
        result
    }
    suspend fun customerChatStart(s:SkSession):JSONObject {
        val result=customerChatAction(s,JSONObject().put("action","customer_general_start"))
        return result.optJSONObject("thread") ?: throw IOException("Chat Thread नहीं मिली।")
    }
    suspend fun customerChatRead(s:SkSession,threadId:String):List<JSONObject> {
        val result=customerChatAction(s,JSONObject().put("action","customer_general_read").put("thread_id",threadId))
        val a=result.optJSONArray("messages")?:JSONArray()
        return (0 until a.length()).map{a.getJSONObject(it)}
    }
    suspend fun customerChatSend(s:SkSession,threadId:String,message:String) {
        customerChatAction(s,JSONObject().put("action","customer_general_send").put("thread_id",threadId).put("message",message))
    }
    suspend fun operatorChatMessages(c:Context,threadId:String):List<JSONObject> =
        rows(c,"customer_chat_messages?select=id,thread_id,sender_role,sender_name,message,created_at&thread_id=eq.$threadId&order=created_at.asc&limit=200")
    suspend fun operatorChatSend(s:SkSession,threadId:String,message:String)=withContext(Dispatchers.IO) {
        val body=JSONObject().put("thread_id",threadId).put("sender_user_id",s.uid).put("sender_role",s.role.lowercase())
            .put("sender_name",s.name).put("message",message.trim())
        val r=raw("/rest/v1/customer_chat_messages","POST",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"संदेश नहीं भेजा जा सका।"))
    }
    suspend fun updateStaffPhoto(c:Context,s:SkSession,staffUserId:String,uri:Uri):String=withContext(Dispatchers.IO) {
        if(s.role!="Admin") throw IOException("केवल Admin फोटो बदल सकता है।")
        val mime=c.contentResolver.getType(uri) ?: throw IOException("JPG, PNG या WEBP फोटो चुनें।")
        if(mime !in listOf("image/jpeg","image/png","image/webp")) throw IOException("JPG, PNG या WEBP फोटो ही स्वीकार है।")
        val bytes=c.contentResolver.openInputStream(uri)?.use{it.readBytes()} ?: throw IOException("फोटो पढ़ी नहीं जा सकी।")
        if(bytes.isEmpty()||bytes.size>2*1024*1024) throw IOException("फोटो 2 MB से छोटी रखें।")
        val body=JSONObject().put("action","update_photo").put("staff_user_id",staffUserId)
            .put("photo_mime",mime).put("photo_base64",Base64.encodeToString(bytes,Base64.NO_WRAP))
        val r=raw("/functions/v1/admin-staff-accounts","POST",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"Staff फोटो अपडेट नहीं हुई।"))
        val result=JSONObject(r.body)
        if(!result.optBoolean("success",false)) throw IOException(result.optString("error","Staff फोटो अपडेट नहीं हुई।"))
        "Staff की प्रोफाइल फोटो अपडेट हो गई।"
    }
    suspend fun createCustomerAccount(s:SkSession,name:String,mobile:String,address:String,password:String):JSONObject=withContext(Dispatchers.IO) {
        if(s.role !in listOf("Admin","Staff")) throw IOException("केवल Admin या Staff Customer ID बना सकते हैं।")
        if(name.trim().length<2 || !mobile.matches(Regex("^[6-9]\\d{9}$")) || password.length !in 8..72) throw IOException("नाम, सही मोबाइल और 8+ अक्षर का Password भरें।")
        val body=JSONObject().put("action","create").put("full_name",name.trim()).put("mobile",mobile)
            .put("address",address.trim()).put("password",password)
        val r=raw("/functions/v1/staff-customer-accounts","POST",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"Customer ID नहीं बनी।"))
        val result=JSONObject(r.body)
        if(!result.optBoolean("success",false)) throw IOException(result.optString("error","Customer ID नहीं बनी।"))
        result
    }
    suspend fun createTeamAccount(s:SkSession,name:String,mobile:String,password:String,special:Boolean):JSONObject=withContext(Dispatchers.IO) {
        val fn=if(special)"admin-special-staff-accounts" else "admin-staff-accounts"
        val body=JSONObject().put("action","create").put("full_name",name.trim()).put("mobile",mobile).put("password",password)
        val r=raw("/functions/v1/$fn","POST",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"Team ID नहीं बन पाई।"))
        val result=JSONObject(r.body)
        if(!result.optBoolean("success",false)) throw IOException(result.optString("error","Team ID नहीं बन पाई।"))
        result
    }
    suspend fun changePassword(s:SkSession,password:String)=withContext(Dispatchers.IO) {
        if(password.length !in 8..72) throw IOException("नया Password 8 से 72 अक्षरों का रखें।")
        val body=JSONObject().put("password",password).put("data",JSONObject().put("must_change_password",false))
        val r=raw("/auth/v1/user","PUT",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"Password बदल नहीं पाया।"))
    }
    suspend fun submitSpecialStaffApplication(s:SkSession,name:String,mobile:String,address:String,scheme:String,details:String)=withContext(Dispatchers.IO) {
        if(s.role!="Special Staff") throw IOException("यह सुविधा केवल Special Staff के लिए है।")
        val body=JSONObject().put("special_staff_user_id",s.uid).put("source_type","self_application")
            .put("service_category","shram").put("applicant_name",name.trim()).put("applicant_mobile",mobile.trim())
            .put("applicant_address",address.trim()).put("scheme_name",scheme.trim())
            .put("applicant_details",JSONObject().put("details",details.trim()))
            .put("staff_note","Android app से जमा")
            .put("status","Pending Documents")
        val r=raw("/rest/v1/special_staff_applications","POST",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"श्रमिक आवेदन जमा नहीं हुआ।"))
    }
    suspend fun uploadSpecialStaffApplicationDocument(c:Context,s:SkSession,applicationId:String,uri:Uri):String=withContext(Dispatchers.IO) {
        if(s.role!="Special Staff") throw IOException("यह सुविधा केवल Special Staff के लिए है।")
        val mime=c.contentResolver.getType(uri) ?: throw IOException("PDF, JPG, PNG या WEBP फाइल चुनें।")
        if(mime !in listOf("application/pdf","image/jpeg","image/png","image/webp")) throw IOException("केवल PDF, JPG, PNG या WEBP फाइल स्वीकार है।")
        val bytes=c.contentResolver.openInputStream(uri)?.use{it.readBytes()} ?: throw IOException("फाइल पढ़ी नहीं जा सकी।")
        if(bytes.isEmpty()||bytes.size>15*1024*1024) throw IOException("फाइल खाली है या 15 MB से बड़ी है।")
        val ext=when(mime){"application/pdf"->"pdf";"image/png"->"png";"image/webp"->"webp";else->"jpg"}
        val fileName="document_${System.currentTimeMillis()}.$ext"
        val path="${s.uid}/$applicationId/${java.util.UUID.randomUUID()}-$fileName"
        val encoded=path.split("/").joinToString("/") { java.net.URLEncoder.encode(it,"UTF-8") }
        val request=Request.Builder().url(BASE.trimEnd('/')+"/storage/v1/object/special-staff-documents/"+encoded)
            .addHeader("apikey",API_KEY).addHeader("Authorization","Bearer ${s.access}")
            .addHeader("Content-Type",mime).addHeader("x-upsert","false")
            .post(bytes.toRequestBody(mime.toMediaType())).build()
        client.newCall(request).execute().use { if(it.code !in 200..299) throw IOException(err(it.body?.string().orEmpty(),"दस्तावेज़ अपलोड नहीं हुआ।")) }
        val meta=JSONObject().put("application_id",applicationId).put("uploaded_by",s.uid)
            .put("file_name",fileName).put("file_path",path).put("mime_type",mime)
            .put("file_size",bytes.size).put("document_type","Applicant Document")
        val save=raw("/rest/v1/special_staff_application_documents","POST",s.access,meta)
        if(save.code !in 200..299) throw IOException(err(save.body,"फाइल Storage में पहुँची, लेकिन आवेदन में दर्ज नहीं हुई। Admin से संपर्क करें।"))
        fileName
    }
    suspend fun submitSpecialStaffApplicationToAdmin(s:SkSession,applicationId:String)=withContext(Dispatchers.IO) {
        if(s.role!="Special Staff") throw IOException("यह सुविधा केवल Special Staff के लिए है।")
        val check=raw("/rest/v1/special_staff_application_documents?select=id&application_id=eq.$applicationId&limit=1","GET",s.access)
        if(check.code !in 200..299||JSONArray(check.body).length()==0) throw IOException("पहले कम से कम एक दस्तावेज़ अपलोड करें।")
        val patch=JSONObject().put("status","Submitted to Admin").put("submitted_at",java.time.Instant.now().toString())
        val r=raw("/rest/v1/special_staff_applications?id=eq.$applicationId","PATCH",s.access,patch)
        if(r.code !in 200..299) throw IOException(err(r.body,"आवेदन Admin को नहीं भेजा जा सका।"))
    }
    suspend fun createApplicationRegisterPdf(c:Context,s:SkSession,applicationId:String):File=withContext(Dispatchers.IO) {
        if(s.role!="Admin") throw IOException("Digital Register PDF केवल Admin बना सकता है।")
        val appResult=raw("/rest/v1/applications?select=application_number,applicant_name,mobile,service,address,message,status,created_at&id=eq.$applicationId&limit=1","GET",s.access)
        if(appResult.code !in 200..299) throw IOException(err(appResult.body,"आवेदन विवरण नहीं मिला।"))
        val appArray=JSONArray(appResult.body)
        if(appArray.length()==0) throw IOException("आवेदन रिकॉर्ड नहीं मिला।")
        val app=appArray.getJSONObject(0)
        val docResult=raw("/rest/v1/application_documents?select=id,file_name,file_path,mime_type,file_size,document_type,uploader_role,status,created_at&application_id=eq.$applicationId&order=created_at.asc&limit=100","GET",s.access)
        if(docResult.code !in 200..299) throw IOException(err(docResult.body,"आवेदन के दस्तावेज़ नहीं मिले।"))
        val docs=JSONArray(docResult.body)
        val pdf=PdfDocument()
        var pageNumber=1
        val titlePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.rgb(20,65,120);textSize=21f;typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD)}
        val bodyPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.BLACK;textSize=13f}
        val smallPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.DKGRAY;textSize=10f}
        fun newPage():PdfDocument.Page {
            val info=PdfDocument.PageInfo.Builder(595,842,pageNumber++).create()
            val page=pdf.startPage(info)
            page.canvas.drawColor(android.graphics.Color.WHITE)
            return page
        }
        fun addBitmapPage(bitmap:Bitmap,label:String) {
            val page=newPage()
            val canvas=page.canvas
            canvas.drawText(label.take(80),28f,38f,titlePaint)
            val maxW=539f;val maxH=770f
            val scale=minOf(maxW/bitmap.width.toFloat(),maxH/bitmap.height.toFloat())
            val w=bitmap.width*scale;val h=bitmap.height*scale
            val left=(595f-w)/2f;val top=55f+(770f-h)/2f
            canvas.drawBitmap(bitmap,null,android.graphics.RectF(left,top,left+w,top+h),Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            pdf.finishPage(page)
        }
        try {
            val cover=newPage()
            val canvas=cover.canvas
            canvas.drawText("SK DIGITAL CYBER CAFE",28f,42f,titlePaint)
            canvas.drawText("DIGITAL REGISTER • APPLICATION FILE",28f,66f,bodyPaint)
            var y=105f
            val fields=listOf(
                "आवेदन संख्या: "+app.optString("application_number"),
                "आवेदक का नाम: "+app.optString("applicant_name"),
                "मोबाइल: "+app.optString("mobile"),
                "सेवा / योजना: "+app.optString("service"),
                "स्थिति: "+app.optString("status"),
                "पता: "+app.optString("address"),
                "आवेदन दिनांक: "+app.optString("created_at"),
                "विवरण: "+app.optString("message"),
                "कुल दस्तावेज़: "+docs.length()
            )
            for(line in fields) {
                var remaining=line
                while(remaining.isNotBlank()) {
                    var cut=remaining.length
                    while(cut>1&&bodyPaint.measureText(remaining.substring(0,cut))>535f) cut--
                    canvas.drawText(remaining.substring(0,cut),28f,y,bodyPaint)
                    y+=22f
                    remaining=remaining.substring(cut).trimStart()
                }
            }
            y+=12f
            canvas.drawText("जमा दस्तावेज़ों की सूची",28f,y,titlePaint);y+=28f
            for(index in 0 until docs.length()) {
                val d=docs.getJSONObject(index)
                val label="${index+1}. ${d.optString("file_name")} • ${d.optString("document_type")} • ${d.optString("uploader_role")} • ${d.optString("status")}"
                canvas.drawText(label.take(95),32f,y,smallPaint);y+=17f
                if(y>800f) break
            }
            pdf.finishPage(cover)
            for(index in 0 until docs.length()) {
                val d=docs.getJSONObject(index)
                val path=d.optString("file_path")
                if(path.isBlank()) continue
                val signedResult=raw("/storage/v1/object/sign/application-documents/"+path.split("/").joinToString("/") { java.net.URLEncoder.encode(it,"UTF-8") },"POST",s.access,JSONObject().put("expiresIn",600))
                if(signedResult.code !in 200..299) continue
                val signed=JSONObject(signedResult.body).optString("signedURL")
                if(signed.isBlank()) continue
                val url=if(signed.startsWith("http"))signed else BASE.trimEnd('/')+"/storage/v1"+(if(signed.startsWith("/"))signed else "/$signed")
                val response=client.newCall(Request.Builder().url(url).get().build()).execute()
                val bytes=response.use{if(it.code !in 200..299)null else it.body?.bytes()}
                if(bytes==null||bytes.isEmpty()) continue
                val label="दस्तावेज़ ${index+1}: "+d.optString("file_name")
                if(d.optString("mime_type")=="application/pdf") {
                    val temp=File(c.cacheDir,"register_doc_${System.currentTimeMillis()}_$index.pdf")
                    temp.writeBytes(bytes)
                    val descriptor=ParcelFileDescriptor.open(temp,ParcelFileDescriptor.MODE_READ_ONLY)
                    val renderer=PdfRenderer(descriptor)
                    try {
                        for(pageIndex in 0 until renderer.pageCount) {
                            val source=renderer.openPage(pageIndex)
                            val width=1100
                            val height=(width.toFloat()*source.height/source.width).toInt().coerceAtLeast(1)
                            val bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
                            source.render(bitmap,null,null,PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            source.close()
                            addBitmapPage(bitmap,label+" • Page "+(pageIndex+1))
                            bitmap.recycle()
                        }
                    } finally { renderer.close();descriptor.close();temp.delete() }
                } else {
                    val bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.size) ?: continue
                    addBitmapPage(bitmap,label)
                    bitmap.recycle()
                }
            }
            val directory=File(c.cacheDir,"reports")
            if(!directory.exists()) directory.mkdirs()
            val out=File(directory,"SK-Digital-Application-${app.optString("application_number")}.pdf")
            FileOutputStream(out).use{pdf.writeTo(it)}
            out
        } finally { pdf.close() }
    }
    suspend fun specialStaffDocumentSignedUrl(s:SkSession,path:String):String=withContext(Dispatchers.IO) {
        val encoded=path.split("/").joinToString("/") { java.net.URLEncoder.encode(it,"UTF-8") }
        val r=raw("/storage/v1/object/sign/special-staff-documents/"+encoded,"POST",s.access,JSONObject().put("expiresIn",600))
        if(r.code !in 200..299) throw IOException(err(r.body,"दस्तावेज़ का लिंक नहीं बन पाया।"))
        val signed=JSONObject(r.body).optString("signedURL")
        if(signed.isBlank()) throw IOException("दस्तावेज़ का सुरक्षित लिंक नहीं मिला।")
        if(signed.startsWith("http")) signed else BASE.trimEnd('/')+"/storage/v1"+(if(signed.startsWith("/"))signed else "/$signed")
    }
    suspend fun approveCustomer(s:SkSession,customerId:String)=withContext(Dispatchers.IO) {
        val r=raw("/rest/v1/rpc/admin_approve_staff_customer_id","POST",s.access,JSONObject().put("p_customer_user_id",customerId))
        if(r.code !in 200..299) throw IOException(err(r.body,"Customer ID approve नहीं हुई।"))
    }
    suspend fun requiredDocuments(c:Context,s:SkSession,service:String):List<JSONObject> = withContext(Dispatchers.IO) {
        fun encode(v:String)=java.net.URLEncoder.encode(v,"UTF-8")
        val path="/rest/v1/application_required_documents?select=document_name,is_required,sort_order&service_name=eq.${encode(service)}&active=eq.true&order=sort_order.asc"
        val response=authorized(c,path)
        var items=JSONArray(response)
        if(items.length()==0) {
            val schemePath="/rest/v1/public_schemes?select=documents&title=ilike.*${encode(service)}*&limit=1"
            val schemes=JSONArray(authorized(c,schemePath))
            val raw=schemes.optJSONObject(0)?.optString("documents").orEmpty()
            raw.split(Regex("[\\n,;]+")).map{it.trim().trimStart('-','•','*').trim()}.filter{it.isNotBlank()}.forEachIndexed{index,name->
                items.put(JSONObject().put("document_name",name).put("is_required",true).put("sort_order",index))
            }
        }
        if(items.length()==0) listOf(
            JSONObject().put("document_name","आधार कार्ड").put("is_required",true),
            JSONObject().put("document_name","पासपोर्ट साइज फोटो").put("is_required",true),
            JSONObject().put("document_name","पता / निवास प्रमाण").put("is_required",true)
        ) else (0 until items.length()).map{items.getJSONObject(it)}
    }
    suspend fun submitCustomerApplication(s:SkSession,name:String,mobile:String,service:String,address:String,details:String):JSONObject=withContext(Dispatchers.IO) {
        val body=JSONObject().put("p_applicant_name",name).put("p_mobile",mobile).put("p_service",service).put("p_address",address).put("p_message",details)
        val r=raw("/rest/v1/rpc/submit_direct_application","POST",s.access,body)
        if(r.code !in 200..299) throw IOException(err(r.body,"आवेदन जमा नहीं हुआ।"))
        val result=JSONObject(r.body)
        if(!result.optBoolean("success",false)||result.optString("application_id").isBlank()) throw IOException(result.optString("message").ifBlank{"आवेदन जमा नहीं हुआ।"})
        result
    }
    suspend fun login(c:Context,role:String,id:String,password:String):SkSession {
        if(API_KEY.isBlank()) throw IOException("Supabase public key सेट नहीं है।")
        if(id.isBlank()||password.isBlank()) throw IOException("Login ID और Password भरें।")
        val auth=when(role) {
            "Staff"->staffSignIn(id.trim(),password)
            "Special Staff"->{val code=id.trim().uppercase(); if(!code.matches(Regex("SKSP[A-Z0-9]{6,12}"))) throw IOException("सही Special Staff ID भरें।"); signIn(code.lowercase()+"@special.skdigital.test",password)}
            "Customer"->{val v=id.trim(); if(!v.matches(Regex("[6-9][0-9]{9}"))) throw IOException("Customer Login के लिए वही 10 अंकों का मोबाइल नंबर डालें जो ID बनाते समय दिया गया था।"); signIn(v+"@skdigital.test",password)}
            else->{if(!id.contains("@")) throw IOException("Admin Email ID भरें।"); signIn(id.trim().lowercase(),password)}
        }
        val access=auth.optString("access_token"); val refresh=auth.optString("refresh_token")
        if(access.isBlank()||refresh.isBlank()) throw IOException("Secure Login session नहीं मिली।")
        val u=user(access); val uid=u.optString("id"); val name=try { verify(role,uid,access) } catch(e:Exception) { if(role=="Customer") throw IOException("Customer Profile जाँच में समस्या: "+(e.message?:e.javaClass.simpleName),e) else throw e }
        if(role=="Customer") {
            // The Customer profile and Active status have already been verified above.
            // First-login bookkeeping (timestamp/referral side effects) is ancillary and
            // must not prevent an otherwise valid, active customer from entering the app.
            try { raw("/rest/v1/rpc/complete_customer_first_login","POST",access,JSONObject()) }
            catch (_: Exception) { /* retry on a later login; do not block authentication */ }
        }
        val mustChange=u.optJSONObject("user_metadata")?.optBoolean("must_change_password",false)?:false
        return SkSession(access,refresh,uid,role,name,mustChange).also { SecureSession.save(c,it) }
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
        val mustChange=u.optJSONObject("user_metadata")?.optBoolean("must_change_password",false)?:false
        return n.copy(uid=u.optString("id"),name=name,mustChangePassword=mustChange).also{SecureSession.save(c,it)}
    }
    private suspend fun rows(c:Context,path:String):List<JSONObject> { val a=JSONArray(authorized(c,"/rest/v1/$path")); return (0 until a.length()).map{a.getJSONObject(it)} }
    suspend fun submitStaffSchemeProposal(s:SkSession,body:JSONObject)=withContext(Dispatchers.IO) {
        if(s.role!="Staff") throw IOException("केवल Staff प्रस्ताव भेज सकता है।")
        val payload=JSONObject(body.toString()).put("staff_user_id",s.uid).put("status","Pending")
        val r=raw("/rest/v1/staff_scheme_proposals","POST",s.access,payload)
        if(r.code !in 200..299) throw IOException(err(r.body,"योजना प्रस्ताव जमा नहीं हुआ।"))
    }
    suspend fun reviewStaffSchemeProposal(s:SkSession,id:String,decision:String,note:String)=withContext(Dispatchers.IO) {
        if(s.role!="Admin") throw IOException("केवल Admin प्रस्ताव जाँच सकता है।")
        val payload=JSONObject().put("p_proposal_id",id).put("p_decision",decision).put("p_admin_note",note)
        val r=raw("/rest/v1/rpc/admin_review_staff_scheme_proposal","POST",s.access,payload)
        if(r.code !in 200..299) throw IOException(err(r.body,"प्रस्ताव पर निर्णय सेव नहीं हुआ।"))
    }
    suspend fun adminSaveRecord(s:SkSession,table:String,id:String,body:JSONObject,action:String)=withContext(Dispatchers.IO) {
        if(s.role!="Admin") throw IOException("केवल Admin यह बदलाव कर सकता है।")
        if(table !in listOf("services","public_schemes")) throw IOException("यह रिकॉर्ड संपादित नहीं किया जा सकता।")
        if(action !in listOf("create","update","delete")) throw IOException("कार्रवाई सही नहीं है।")
        if(action!="create"&&id.isBlank()) throw IOException("रिकॉर्ड ID नहीं मिली।")
        val path=when(action) {
            "create"->"/rest/v1/$table"
            "update"->"/rest/v1/$table?id=eq.$id"
            else->"/rest/v1/$table?id=eq.$id"
        }
        val method=when(action){"create"->"POST";"update"->"PATCH";else->"DELETE"}
        val r=raw(path,method,s.access,if(action=="delete")null else body)
        if(r.code !in 200..299) throw IOException(err(r.body,"रिकॉर्ड सेव नहीं हुआ।"))
    }
    suspend fun adminSetActive(s:SkSession,table:String,id:String,active:Boolean)=withContext(Dispatchers.IO) {
        if(s.role!="Admin") throw IOException("केवल Admin यह बदलाव कर सकता है।")
        if(table !in listOf("services","public_schemes") || id.isBlank()) throw IOException("रिकॉर्ड की जानकारी सही नहीं है।")
        val r=raw("/rest/v1/$table?id=eq.$id","PATCH",s.access,JSONObject().put("active",active))
        if(r.code !in 200..299) throw IOException(err(r.body,"स्थिति अपडेट नहीं हुई।"))
    }
    suspend fun adminSetApplicationFee(s:SkSession,amount:Int)=withContext(Dispatchers.IO) {
        if(s.role!="Admin") throw IOException("केवल Admin शुल्क बदल सकता है।")
        if(amount !in 0..100000) throw IOException("शुल्क 0 से 100000 रुपये के बीच रखें।")
        val value=JSONObject().put("amount",amount).put("currency","INR").put("enabled",true)
            .put("government_fees_separate",true)
            .put("note","SK Digital service fee per customer application; government charges excluded")
        val r=raw("/rest/v1/site_settings?setting_key=eq.application_service_fee","PATCH",s.access,
            JSONObject().put("setting_value",value).put("updated_at",java.time.Instant.now().toString()))
        if(r.code !in 200..299) throw IOException(err(r.body,"आवेदन सेवा शुल्क सेव नहीं हुआ।"))
    }
    suspend fun sections(c:Context,s:SkSession,tab:String):List<Section> {
        val id=s.uid
        val specs:List<Triple<String,String,String>> = when(s.role) {
            "Customer"->when(tab) {
                "Document Locker"->listOf(Triple("मेरे सुरक्षित दस्तावेज़","customer_document_locker?select=id,file_name,file_path,mime_type,file_size,document_type,created_at&customer_user_id=eq.$id&order=created_at.desc&limit=100","Locker में अभी कोई दस्तावेज़ नहीं है।"))
                "योजनाएँ"->listOf(Triple("सरकारी योजनाएँ","public_schemes?select=title,category,summary,description,benefits,eligibility,documents,application_steps,official_url&active=eq.true&order=featured.desc,sort_order.asc&limit=100","योजनाएँ अभी उपलब्ध नहीं हैं।"))
                "परिवार"->listOf(Triple("मेरे Family Profiles","customer_family_profiles?select=id,full_name,relationship,date_of_birth,created_at&customer_user_id=eq.$id&order=created_at.asc&limit=50","अभी कोई Family Profile नहीं है। वेबसाइट के Customer Account से परिवार के सदस्य जोड़ सकते हैं।"))
                "सहायता चैट"->listOf(Triple("मेरी Chat Requests","customer_chat_threads?select=id,customer_name,customer_mobile,status,last_message_at,created_at&customer_user_id=eq.$id&order=last_message_at.desc&limit=20","अभी कोई Chat Request नहीं है।"))
                "सूचनाएँ"->listOf(Triple("मेरी सूचनाएँ","user_notifications?select=title,body,created_at,read_at&recipient_user_id=eq.$id&order=created_at.desc&limit=30","कोई नई सूचना नहीं है।"))
                else->listOf(Triple("मेरे आवेदन","applications?select=id,application_number,applicant_name,service,status,created_at,message&customer_user_id=eq.$id&order=created_at.desc&limit=50","अभी कोई आवेदन नहीं है।"))
            }
            "Staff"->when(tab) {
                "Customer ID"->emptyList()
                "मेरे काम"->listOf(Triple("मेरे बनाए आवेदन","applications?select=id,application_number,applicant_name,mobile,service,address,message,status,created_at&staff_user_id=eq.$id&order=created_at.desc&limit=40","अभी कोई आवेदन नहीं है।"))
                "Customer Chat"->listOf(Triple("Customer Chat Threads","customer_chat_threads?select=id,customer_name,customer_mobile,status,assigned_staff_id,last_message_at,created_at&order=last_message_at.desc&limit=100","अभी कोई Chat Request नहीं है।"))
                "टीम संदेश"->listOf(Triple("काम के संदेश","work_inbox_items?select=subject,customer_name,customer_mobile,status,details,created_at&recipient_user_id=eq.$id&order=created_at.desc&limit=40","कोई नया संदेश नहीं है।"))
                "योजना प्रस्ताव"->listOf(Triple("मेरे योजना प्रस्ताव","staff_scheme_proposals?select=id,title,category,summary,status,admin_note,created_at,reviewed_at&staff_user_id=eq.$id&order=created_at.desc&limit=50","अभी कोई योजना प्रस्ताव नहीं भेजा गया है।"))
                else->listOf(Triple("मुझे दिए गए काम","work_assignments?select=id,application_id,scheme_title,status,instructions,deadline,created_at&staff_user_id=eq.$id&order=created_at.desc&limit=50","अभी कोई काम Assign नहीं हुआ है।"))
            }
            "Special Staff"->when(tab) {
                "दस्तावेज़ अनुरोध"->listOf(Triple("दस्तावेज़ अनुरोध","application_document_requests?select=id,requested_document,request_note,status,created_at,special_staff_application_id&requested_by_role=eq.admin&order=created_at.desc&limit=40","कोई दस्तावेज़ अनुरोध नहीं है।"))
                else->listOf(Triple("मेरे श्रमिक आवेदन","special_staff_applications?select=id,applicant_name,applicant_mobile,scheme_name,status,created_at,renewal_due_at,staff_note,special_staff_application_documents(id,file_name,file_path,mime_type,document_type,created_at)&special_staff_user_id=eq.$id&order=created_at.desc&limit=50","अभी कोई आवेदन नहीं है।"))
            }
            else->when(tab) {
                "Control Room"->listOf(
                    Triple("आवेदन स्थिति","applications?select=id,application_number,applicant_name,mobile,service,address,message,status,created_at&order=created_at.desc&limit=30","अभी कोई आवेदन नहीं है।"),
                    Triple("Customer Accounts","customer_profiles?select=user_id,customer_number,full_name,mobile,account_status,created_at&order=created_at.desc&limit=30","Customer सूची खाली है।"),
                    Triple("Staff Team","staff_profiles?select=user_id,staff_name,staff_code,mobile,active&order=created_at.desc&limit=30","Staff सूची खाली है।"),
                    Triple("Special Staff Team","special_staff_profiles?select=user_id,full_name,special_staff_code,mobile,active&order=created_at.desc&limit=30","Special Staff सूची खाली है।"),
                    Triple("नए अनुरोध","public_service_requests?select=request_number,full_name,mobile,service_name,status,created_at&order=created_at.desc&limit=20","कोई नया Request नहीं है।")
                )
                "Scheme Proposals"->listOf(Triple("Staff के योजना प्रस्ताव","staff_scheme_proposals?select=id,staff_user_id,title,category,summary,description,benefits,eligibility,documents,application_steps,official_url,status,admin_note,created_at&order=created_at.asc&limit=100","कोई योजना प्रस्ताव नहीं है।"))
                "Services"->listOf(Triple("सेवा प्रबंधन — वर्तमान सूची","services?select=id,name,description,active,sort_order&order=sort_order.asc,created_at.asc&limit=100","सेवा सूची खाली है।"))
                "Settings"->listOf(Triple("Admin Settings — सुरक्षित कॉन्फ़िगरेशन","site_settings?select=setting_key,setting_value,updated_at&order=setting_key.asc&limit=100","कोई Site Setting नहीं मिली।"))
                "Guest Requests"->listOf(Triple("Guest / Customer Requests","public_service_requests?select=request_number,full_name,mobile,service_name,status,created_at,customer_verified&order=created_at.desc&limit=60","कोई नया Request नहीं है।"))
                "Customer Chat"->listOf(Triple("Customer Chat Threads","customer_chat_threads?select=id,customer_name,customer_mobile,status,assigned_staff_id,last_message_at,created_at&order=last_message_at.desc&limit=100","अभी कोई Chat Request नहीं है।"))
                "Customers"->listOf(Triple("Customer Accounts","customer_profiles?select=user_id,customer_number,full_name,mobile,account_status,created_at&order=created_at.desc&limit=100","Customer सूची खाली है।"))
                "Digital Register"->listOf(Triple("Digital Customer & Work Register","applications?select=id,application_number,applicant_name,mobile,service,address,status,created_at&order=created_at.desc&limit=200","Digital Register में अभी कोई आवेदन नहीं है।"))
                "Team Tasks"->listOf(Triple("टीम Assignments","work_assignments?select=id,application_id,staff_user_id,scheme_title,status,instructions,deadline,created_at&order=created_at.desc&limit=100","अभी कोई Team Task नहीं है।"))
                "Special Staff"->listOf(Triple("Special Staff Team","special_staff_profiles?select=user_id,full_name,special_staff_code,mobile,active&order=created_at.desc&limit=100","Special Staff सूची खाली है।"))
                "Documents"->listOf(Triple("आवेदन दस्तावेज़","application_documents?select=id,application_id,file_name,document_type,uploader_role,status,created_at&order=created_at.desc&limit=100","अभी कोई आवेदन दस्तावेज़ नहीं है।"))
                "Staff"->listOf(Triple("Staff Team","staff_profiles?select=user_id,staff_name,staff_code,mobile,active&order=created_at.desc&limit=60","Staff सूची खाली है।"),Triple("Special Staff Team","special_staff_profiles?select=user_id,full_name,special_staff_code,mobile,active&order=created_at.desc&limit=60","Special Staff सूची खाली है।"))
                "योजनाएँ"->listOf(Triple("योजना सूची","public_schemes?select=id,title,category,summary,description,benefits,eligibility,documents,application_steps,official_url,image_url,active,featured,sort_order&order=sort_order.asc&limit=60","योजनाएँ उपलब्ध नहीं हैं。"))
                "Shram Applications"->listOf(Triple("Special Staff श्रमिक आवेदन","special_staff_applications?select=id,applicant_name,applicant_mobile,applicant_address,scheme_name,status,created_at,renewal_due_at,staff_note,special_staff_application_documents(id,file_name,file_path,mime_type,document_type,created_at)&order=created_at.desc&limit=100","अभी कोई श्रमिक आवेदन नहीं है।"))
                else->listOf(Triple("सभी आवेदन","applications?select=id,application_number,applicant_name,mobile,service,address,message,status,created_at&order=created_at.desc&limit=60","अभी कोई आवेदन नहीं है।"),Triple("श्रमिक आवेदन","special_staff_applications?select=applicant_name,applicant_mobile,scheme_name,status,created_at&order=created_at.desc&limit=30","अभी कोई श्रमिक आवेदन नहीं है।"))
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
    var requiredDocs by remember{mutableStateOf<List<JSONObject>>(emptyList())}
    var chatThread by remember{mutableStateOf<JSONObject?>(null)}
    var chatRows by remember{mutableStateOf<List<JSONObject>>(emptyList())}
    var loading by remember{mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var updateInfo by remember { mutableStateOf<AppUpdate?>(null) }
    var updateBusy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { updateInfo = try { AppUpdater.check(context) } catch (_: Exception) { null } }
    MaterialTheme(colorScheme=lightColorScheme(primary=Blue,secondary=Green,background=Pale)) {
        Surface(Modifier.fillMaxSize(),color=Pale) {
            updateInfo?.let { availableUpdate ->
                AlertDialog(
                    onDismissRequest={ if(!updateBusy) updateInfo=null },
                    title={Text("SK Digital का नया अपडेट उपलब्ध है",fontWeight=FontWeight.Bold,color=Ink)},
                    text={Text("नया संस्करण ${availableUpdate.versionName} उपलब्ध है। ऐप को सुरक्षित और बेहतर रखने के लिए अपडेट करें।",color=Color(0xFF536A80))},
                    confirmButton={
                        TextButton(enabled=!updateBusy,onClick={
                            updateBusy=true
                            scope.launch {
                                try { AppUpdater.downloadAndInstall(context,availableUpdate); updateInfo=null }
                                catch(e:Exception) { message=e.message?: "अपडेट शुरू नहीं हो सका।"; updateBusy=false }
                            }
                        }) { Text(if(updateBusy)"डाउनलोड हो रहा है…" else "अपडेट करें") }
                    },
                    dismissButton={TextButton(enabled=!updateBusy,onClick={updateInfo=null}){Text("बाद में")}}
                )
            }
            LaunchedEffect(Unit){busy=true;try{session=SkApi.restore(context)}catch(_:Exception){SecureSession.clear(context)};busy=false}
            LaunchedEffect(session?.uid,session?.mustChangePassword,tab){
                val s=session?:return@LaunchedEffect
                if(s.mustChangePassword)return@LaunchedEffect
                loading=true
                try {
                    if(s.role=="Customer"&&tab=="सहायता चैट") {
                        val thread=SkApi.customerChatStart(s)
                        chatThread=thread
                        chatRows=SkApi.customerChatRead(s,thread.optString("id"))
                        sections=emptyList()
                    } else {
                        if(tab!="Customer Chat"){chatThread=null;chatRows=emptyList()}
                        sections=SkApi.sections(context,s,tab)
                    }
                    message=""
                } catch(e:Exception){message=e.message?:"डेटा लोड नहीं हुआ।"}
                finally{loading=false}
            }
            if(session==null) Login(role,id,password,busy,message,{role=it},{id=it},{password=it},{
                name,mobile,type,service,details ->
                busy=true;message=""
                scope.launch { try { val result=SkApi.guestRequest(name,mobile,type,service,details);message="अनुरोध जमा हो गया। Request No: "+result.optString("request_number"); }catch(e:Exception){message=e.message?:"अनुरोध जमा नहीं हुआ।"}finally{busy=false} }
            }) {
                busy=true;message=""
                scope.launch { try {session=SkApi.login(context,role,id,password);tab=when(role){"Customer"->"मेरे आवेदन";"Staff"->"मेरे Assignments";"Special Staff"->"मेरे आवेदन";else->"Applications"};password=""}catch(e:Exception){message=e.message?:"Login नहीं हुआ।"}finally{busy=false} }
            } else if(session!!.mustChangePassword) ForcePasswordChange(session!!,busy,message,{newPassword ->
                val s=session ?: return@ForcePasswordChange
                busy=true;message=""
                scope.launch { try { SkApi.changePassword(s,newPassword);session=s.copy(mustChangePassword=false);SecureSession.save(context,session!!);message="Password सफलतापूर्वक बदल गया।" }catch(e:Exception){message=e.message?:"Password नहीं बदला।"}finally{busy=false} }
            }) { SecureSession.clear(context);session=null;sections=emptyList();chatThread=null;chatRows=emptyList();id="";password="";tab="मेरे आवेदन";message="" }
            else Dashboard(session!!,tab,sections,requiredDocs,chatThread,chatRows,loading,message,{tab=it},{
                session?.let { s -> loading=true;scope.launch{try{
                    if(s.role=="Customer"&&tab=="सहायता चैट"){val t=SkApi.customerChatStart(s);chatThread=t;chatRows=SkApi.customerChatRead(s,t.optString("id"))}
                    else if(tab=="Customer Chat"&&chatThread!=null)chatRows=SkApi.operatorChatMessages(context,chatThread!!.optString("id"))
                    else sections=SkApi.sections(context,s,tab)
                    message=""
                }catch(e:Exception){message=e.message?:"Refresh नहीं हुआ।"}finally{loading=false}} }
            },{serviceName ->
                val s=session ?: return@Dashboard
                scope.launch { try { requiredDocs=SkApi.requiredDocuments(context,s,serviceName) } catch(e:Exception) { requiredDocs=emptyList(); message=e.message?:"दस्तावेज सूची लोड नहीं हुई।" } }
            },{name,mobile,service,address,details,documents ->
                val s=session ?: return@Dashboard
                busy=true;message=""
                scope.launch { 
                    var created=false
                    try {
                        val result=SkApi.submitCustomerApplication(s,name,mobile,service,address,details)
                        created=true
                        val appId=result.optString("application_id")
                        val number=result.optString("application_number")
                        var uploaded=0
                        for((docType,uri) in documents) {
                            SkApi.uploadCustomerDocument(context,s,appId,uri,docType)
                            uploaded++
                        }
                        message="आवेदन जमा हो गया। आवेदन संख्या: $number। दस्तावेज़: $uploaded जमा।"
                        tab="मेरे आवेदन"
                        sections=SkApi.sections(context,s,tab)
                    } catch(e:Exception) {
                        message=if(created) "आवेदन जमा हो गया है, लेकिन दस्तावेज़ अपलोड अधूरा है: ${e.message ?: "अपलोड विफल"}। मेरे आवेदन में जाकर दस्तावेज़ फिर अपलोड करें।" else e.message?:"आवेदन जमा नहीं हुआ।"
                        if(created) { tab="मेरे आवेदन"; sections=SkApi.sections(context,s,tab) }
                    } finally { busy=false }
                }
            },{threadId,chatText ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try {
                    if(s.role=="Customer") SkApi.customerChatSend(s,threadId,chatText) else SkApi.operatorChatSend(s,threadId,chatText)
                    chatRows=if(s.role=="Customer")SkApi.customerChatRead(s,threadId) else SkApi.operatorChatMessages(context,threadId)
                    message="संदेश भेज दिया गया।"
                }catch(e:Exception){message=e.message?:"संदेश नहीं भेजा गया।"}finally{busy=false} }
            },{thread ->
                val s=session ?: return@Dashboard
                chatThread=thread
                busy=true
                scope.launch { try { chatRows=SkApi.operatorChatMessages(context,thread.optString("id"));message="" }catch(e:Exception){message=e.message?:"Chat लोड नहीं हुई।"}finally{busy=false} }
            },{teamName,teamMobile,teamPassword,special ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try {
                    val result=SkApi.createTeamAccount(s,teamName,teamMobile,teamPassword,special)
                    val code=if(special)result.optString("special_staff_code") else result.optString("staff_id")
                    message=(if(special)"Special Staff ID बनी: " else "Staff ID बनी: ")+code
                    sections=SkApi.sections(context,s,tab)
                }catch(e:Exception){message=e.message?:"Team ID नहीं बनी।"}finally{busy=false} }
            },{applicationId,uri ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { val name=SkApi.uploadCustomerDocument(context,s,applicationId,uri);message="दस्तावेज़ सुरक्षित अपलोड हुआ: $name";sections=SkApi.sections(context,s,tab) }catch(e:Exception){message=e.message?:"दस्तावेज़ अपलोड नहीं हुआ।"}finally{busy=false} }
            },{applicationId,bitmap ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { val name=SkApi.uploadCameraDocument(s,applicationId,bitmap);message="कैमरा फोटो सुरक्षित अपलोड हुई: $name";sections=SkApi.sections(context,s,tab) }catch(e:Exception){message=e.message?:"फोटो अपलोड नहीं हुई।"}finally{busy=false} }
            },{customerId ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { SkApi.approveCustomer(s,customerId);sections=SkApi.sections(context,s,tab);message="Customer ID Active कर दी गई।" }catch(e:Exception){message=e.message?:"Approval नहीं हुआ।"}finally{busy=false} }
            },{applicationId,assignmentId,uri ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { val file=SkApi.uploadStaffFinalDocument(context,s,applicationId,assignmentId,uri);sections=SkApi.sections(context,s,tab);message="Final document जमा हुआ: "+file }catch(e:Exception){message=e.message?:"Final document जमा नहीं हुआ।"}finally{busy=false} }
            },{name,mobile,address,scheme,details ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { SkApi.submitSpecialStaffApplication(s,name,mobile,address,scheme,details);sections=SkApi.sections(context,s,tab);message="श्रमिक आवेदन Admin को भेज दिया गया।" }catch(e:Exception){message=e.message?:"आवेदन जमा नहीं हुआ।"}finally{busy=false} }
            },{staffId,uri ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { message=SkApi.updateStaffPhoto(context,s,staffId,uri);sections=SkApi.sections(context,s,tab) }catch(e:Exception){message=e.message?:"Staff फोटो अपडेट नहीं हुई।"}finally{busy=false} }
            },{applicationId,uri ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { val name=SkApi.uploadSpecialStaffApplicationDocument(context,s,applicationId,uri);sections=SkApi.sections(context,s,tab);message="दस्तावेज़ अपलोड हुआ: "+name }catch(e:Exception){message=e.message?:"दस्तावेज़ अपलोड नहीं हुआ।"}finally{busy=false} }
            },{applicationId ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { SkApi.submitSpecialStaffApplicationToAdmin(s,applicationId);sections=SkApi.sections(context,s,tab);message="श्रमिक आवेदन और दस्तावेज़ Admin को भेज दिए गए।" }catch(e:Exception){message=e.message?:"Admin को आवेदन नहीं भेजा गया।"}finally{busy=false} }
            },{path ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { val url=SkApi.specialStaffDocumentSignedUrl(s,path);context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }catch(e:Exception){message=e.message?:"दस्तावेज़ नहीं खुला।"}finally{busy=false} }
            },{uri ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { message=SkApi.uploadLockerDocument(context,s,uri);sections=SkApi.sections(context,s,tab) }catch(e:Exception){message=e.message?:"Document Locker upload नहीं हुआ।"}finally{busy=false} }
            },{path ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { val url=SkApi.lockerDocumentSignedUrl(s,path);context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }catch(e:Exception){message=e.message?:"दस्तावेज़ नहीं खुला।"}finally{busy=false} }
            },{recordId,path ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { SkApi.deleteLockerDocument(s,recordId,path);sections=SkApi.sections(context,s,tab);message="दस्तावेज़ Locker से हटा दिया गया।" }catch(e:Exception){message=e.message?:"दस्तावेज़ नहीं हटाया गया।"}finally{busy=false} }
            },{applicationId ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try {
                    val file=SkApi.createApplicationRegisterPdf(context,s,applicationId)
                    val uri=FileProvider.getUriForFile(context,context.packageName+".fileprovider",file)
                    val view=Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    context.startActivity(Intent.createChooser(view,"PDF खोलें या Print करें"))
                    message="आवेदन और उपलब्ध दस्तावेज़ों की PDF तैयार है। PDF Viewer में Print चुनें।"
                }catch(e:Exception){message=e.message?:"Digital Register PDF नहीं बनी।"}finally{busy=false} }
            },{table,recordId,active ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { SkApi.adminSetActive(s,table,recordId,active);sections=SkApi.sections(context,s,tab);message="रिकॉर्ड की स्थिति अपडेट हो गई।" }catch(e:Exception){message=e.message?:"स्थिति अपडेट नहीं हुई।"}finally{busy=false} }
            },{amount ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try { SkApi.adminSetApplicationFee(s,amount);sections=SkApi.sections(context,s,tab);message="₹$amount सेवा शुल्क सेव हो गया। सरकारी शुल्क अलग रहेगा।" }catch(e:Exception){message=e.message?:"शुल्क सेव नहीं हुआ।"}finally{busy=false} }
            },{table,recordId,body,action ->
                val s=session ?: return@Dashboard
                busy=true
                scope.launch { try {
                    if(table=="staff_scheme_proposals"&&action=="create") {
                        SkApi.submitStaffSchemeProposal(s,body)
                        message="योजना प्रस्ताव Admin को भेज दिया गया है।"
                    } else if(table=="staff_scheme_proposals"&&(action=="approve"||action=="reject")) {
                        SkApi.reviewStaffSchemeProposal(s,recordId,if(action=="approve")"Approved" else "Rejected",body.optString("admin_note"))
                        message=if(action=="approve")"योजना Approve होकर प्रकाशित हो गई।" else "योजना प्रस्ताव Reject कर दिया गया।"
                    } else {
                        SkApi.adminSaveRecord(s,table,recordId,body,action)
                        message=when(action){"create"->"नया रिकॉर्ड जोड़ दिया गया।";"update"->"रिकॉर्ड अपडेट हो गया।";else->"रिकॉर्ड हटा दिया गया।"}
                    }
                    sections=SkApi.sections(context,s,tab)
                }catch(e:Exception){message=e.message?:"रिकॉर्ड सेव नहीं हुआ।"}finally{busy=false} }
            },{customerNameValue,customerMobileValue,customerAddressValue,customerPasswordValue ->
                val s=session ?: return@Dashboard
                busy=true;message=""
                scope.launch { try {
                    val result=SkApi.createCustomerAccount(s,customerNameValue,customerMobileValue,customerAddressValue,customerPasswordValue)
                    val login=result.optString("login_id",customerMobileValue)
                    val status=result.optString("account_status","Pending")
                    val shareText="SK Digital Cyber Cafe Customer Login\nनाम: $customerNameValue\nLogin ID: $login\nPassword: $customerPasswordValue\nस्थिति: $status"
                    message="Customer ID बन गई। Login ID: $login • स्थिति: $status"
                    sections=SkApi.sections(context,s,tab)
                    val send=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,shareText)
                    context.startActivity(Intent.createChooser(send,"Customer Login विवरण Share करें"))
                }catch(e:Exception){message=e.message?:"Customer ID नहीं बनी।"}finally{busy=false} }
            },busy) { SecureSession.clear(context);session=null;sections=emptyList();id="";password="";tab="मेरे आवेदन";message="" }
        }
    }
}

@Composable
private fun ForcePasswordChange(s:SkSession,busy:Boolean,message:String,onChange:(String)->Unit,onLogout:()->Unit) {
    var newPassword by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
        Text("पहली Login पर Password बदलें",fontSize=22.sp,fontWeight=FontWeight.ExtraBold,color=Ink)
        Spacer(Modifier.height(8.dp))
        Text(s.role+" • "+s.name,color=Color(0xFF60758C),fontSize=13.sp)
        Spacer(Modifier.height(18.dp))
        Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(18.dp)){
            Column(Modifier.padding(16.dp)){
                Text("आपकी सुरक्षा के लिए अस्थायी Password बदलना जरूरी है।",color=Ink,fontSize=13.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(newPassword,{newPassword=it},modifier=Modifier.fillMaxWidth(),label={Text("नया Password")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                OutlinedTextField(confirm,{confirm=it},modifier=Modifier.fillMaxWidth(),label={Text("नया Password दोबारा लिखें")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                if(message.isNotBlank()) Text(message,color=Color(0xFFB3261E),fontSize=12.sp)
                Spacer(Modifier.height(12.dp))
                Button(onClick={onChange(newPassword)},enabled=!busy&&newPassword.length>=8&&newPassword==confirm,modifier=Modifier.fillMaxWidth()){Text(if(busy)"बदल रहा है…" else "Password बदलें")}
            }
        }
        TextButton(onClick=onLogout){Text("Logout")}
    }
}

@Composable
private fun Login(role:String,id:String,password:String,busy:Boolean,message:String,onRole:(String)->Unit,onId:(String)->Unit,onPassword:(String)->Unit,onGuestSubmit:(String,String,String,String,String)->Unit,onLogin:()->Unit) {
    var guestOpen by remember { mutableStateOf(false) }
    var guestType by remember { mutableStateOf("work") }
    var guestName by remember { mutableStateOf("") }
    var guestMobile by remember { mutableStateOf("") }
    var guestService by remember { mutableStateOf("") }
    var guestDetails by remember { mutableStateOf("") }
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
                OutlinedTextField(id,onId,modifier=Modifier.fillMaxWidth(),label={Text(when(role){"Customer"->"10 अंकों का मोबाइल नंबर";"Staff"->"Staff ID / मोबाइल";"Special Staff"->"Special Staff ID";else->"Admin Email ID"})},singleLine=true,leadingIcon={Icon(Icons.Default.Person,null)},shape=RoundedCornerShape(13.dp))
                Spacer(Modifier.height(9.dp))
                OutlinedTextField(password,onPassword,modifier=Modifier.fillMaxWidth(),label={Text("पासवर्ड")},singleLine=true,visualTransformation=PasswordVisualTransformation(),leadingIcon={Icon(Icons.Default.Lock,null)},shape=RoundedCornerShape(13.dp))
                Spacer(Modifier.height(14.dp))
                Button(onClick=onLogin,enabled=!busy,modifier=Modifier.fillMaxWidth().height(52.dp),shape=RoundedCornerShape(14.dp)){if(busy)CircularProgressIndicator(Modifier.size(19.dp),color=Color.White,strokeWidth=2.dp) else Text("Secure Login",fontWeight=FontWeight.Bold,fontSize=16.sp)}
                if(message.isNotBlank()){Spacer(Modifier.height(10.dp));Text(message,color=Color(0xFFB3261E),fontSize=12.sp)}
                Spacer(Modifier.height(8.dp));Text("आपकी ID और भूमिका सुरक्षित रूप से सत्यापित होती है।",color=Color(0xFF71849A),fontSize=11.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
        OutlinedButton(onClick={guestOpen=!guestOpen},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(13.dp)){Text(if(guestOpen)"Guest Request बंद करें" else "बिना ID के काम / शिकायत भेजें")}
        if(guestOpen) Card(Modifier.fillMaxWidth().padding(top=10.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(18.dp)){
            Column(Modifier.padding(15.dp)){
                Text("Guest Request",fontWeight=FontWeight.Bold,color=Ink,fontSize=18.sp)
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){FilterChip(selected=guestType=="work",onClick={guestType="work"},label={Text("नया काम")});FilterChip(selected=guestType=="complaint",onClick={guestType="complaint"},label={Text("शिकायत")})}
                OutlinedTextField(guestName,{guestName=it},modifier=Modifier.fillMaxWidth(),label={Text("पूरा नाम")},singleLine=true)
                OutlinedTextField(guestMobile,{guestMobile=it.filter(Char::isDigit).take(10)},modifier=Modifier.fillMaxWidth(),label={Text("10 अंकों का मोबाइल")},singleLine=true)
                OutlinedTextField(guestService,{guestService=it},modifier=Modifier.fillMaxWidth(),label={Text(if(guestType=="complaint")"शिकायत का विषय" else "योजना / सेवा का नाम")},singleLine=true)
                OutlinedTextField(guestDetails,{guestDetails=it},modifier=Modifier.fillMaxWidth(),label={Text("काम / शिकायत की पूरी जानकारी")},minLines=3)
                Text(if(guestType=="work")"बिना Customer ID के प्रति मोबाइल अधिकतम 5 काम के आवेदन।" else "शिकायत इस 5 आवेदन की सीमा में नहीं गिनी जाती।",fontSize=11.sp,color=Color(0xFF60758C))
                Button(onClick={onGuestSubmit(guestName,guestMobile,guestType,guestService,guestDetails)},enabled=!busy&&guestName.trim().length>=2&&guestMobile.length==10&&guestDetails.trim().length>=5,modifier=Modifier.fillMaxWidth()){Text(if(busy)"भेजा जा रहा है…" else "अनुरोध जमा करें")}
            }
        }
        Spacer(Modifier.height(18.dp));Row(verticalAlignment=Alignment.CenterVertically){Icon(Icons.Default.VerifiedUser,null,tint=Green,modifier=Modifier.size(17.dp));Spacer(Modifier.width(6.dp));Text("सुरक्षित • सरल • पारदर्शी सेवा",color=Green,fontWeight=FontWeight.SemiBold,fontSize=13.sp)}
    }
}

private suspend fun adminStorageRequest(s:SkSession,body:JSONObject):JSONObject=withContext(Dispatchers.IO) {
    if(s.role!="Admin") throw IOException("केवल Admin Storage प्रबंधित कर सकता है।")
    val request=Request.Builder().url(BASE.trimEnd('/')+"/functions/v1/admin-storage-manager")
        .addHeader("apikey",API_KEY).addHeader("Authorization","Bearer ${s.access}")
        .post(body.toString().toRequestBody("application/json".toMediaType())).build()
    client.newCall(request).execute().use { response ->
        val text=response.body?.string().orEmpty()
        if(response.code !in 200..299) throw IOException(err(text,"Storage अनुरोध पूरा नहीं हुआ।"))
        val result=JSONObject(text)
        if(!result.optBoolean("success",false)) throw IOException(result.optString("error","Storage अनुरोध पूरा नहीं हुआ۔"))
        result
    }
}

private fun tabs(role:String)=when(role){"Customer"->listOf("मेरे आवेदन","योजनाएँ","परिवार","Document Locker","सूचनाएँ","सहायता चैट","प्रोफाइल");"Staff"->listOf("Customer ID","मेरे Assignments","मेरे काम","योजना प्रस्ताव","Customer Chat","टीम संदेश","प्रोफाइल");"Special Staff"->listOf("मेरे आवेदन","दस्तावेज़ अनुरोध","प्रोफाइल");else->listOf("Control Room","Applications","Digital Register","Team Tasks","Documents","Storage Management","Shram Applications","Guest Requests","Customer Chat","Customers","Staff","Special Staff","Scheme Proposals","Services","योजनाएँ","Settings","प्रोफाइल")}

@Composable
private fun Dashboard(s:SkSession,tab:String,sections:List<Section>,requiredDocs:List<JSONObject>,chatThread:JSONObject?,chatRows:List<JSONObject>,loading:Boolean,message:String,onTab:(String)->Unit,onRefresh:()->Unit,onLoadRequiredDocs:(String)->Unit,onSubmitApplication:(String,String,String,String,String,Map<String,Uri>)->Unit,onSendChat:(String,String)->Unit,onSelectChat:(JSONObject)->Unit,onCreateTeam:(String,String,String,Boolean)->Unit,onUploadDocument:(String,Uri)->Unit,onCameraDocument:(String,Bitmap)->Unit,onApproveCustomer:(String)->Unit,onStaffFinalUpload:(String,String,Uri)->Unit,onSubmitSpecialApplication:(String,String,String,String,String)->Unit,onUpdateStaffPhoto:(String,Uri)->Unit,onSpecialDocUpload:(String,Uri)->Unit,onSubmitSpecialToAdmin:(String)->Unit,onOpenSpecialDoc:(String)->Unit,onLockerUpload:(Uri)->Unit,onLockerOpen:(String)->Unit,onLockerDelete:(String,String)->Unit,onExportApplicationPdf:(String)->Unit,onAdminToggleActive:(String,String,Boolean)->Unit,onAdminSaveFee:(Int)->Unit,onAdminRecord:(String,String,JSONObject,String)->Unit,onCreateCustomerAccount:(String,String,String,String)->Unit,busy:Boolean,onLogout:()->Unit) {
    val storageScope= rememberCoroutineScope()
    val storageBuckets=listOf("application-documents","application-document-requests","customer-document-locker","customer-coin-payment-slips","special-staff-documents","staff-avatars")
    var storageBucket by remember { mutableStateOf("application-documents") }
    var storagePath by remember { mutableStateOf("") }
    var storageEntries by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var storageMessage by remember { mutableStateOf("") }
    var storageBusy by remember { mutableStateOf(false) }
    var storageDeleteTarget by remember { mutableStateOf<JSONObject?>(null) }
    fun loadStorage(bucket:String=storageBucket,path:String=storagePath) {
        storageBusy=true; storageMessage=""
        storageScope.launch {
            try {
                val result=adminStorageRequest(s,JSONObject().put("action","list").put("bucket",bucket).put("path",path))
                storageBucket=bucket;storagePath=path
                val arr=result.optJSONArray("entries")?:JSONArray()
                storageEntries=(0 until arr.length()).map{arr.getJSONObject(it)}
                storageMessage=if(result.optBoolean("has_more"))"पहले 100 परिणाम दिख रहे हैं।" else ""
            } catch(e:Exception) { storageMessage=e.message?: "Storage सूची नहीं खुली।";storageEntries=emptyList() }
            finally { storageBusy=false }
        }
    }
    LaunchedEffect(tab,s.role) { if(s.role=="Admin"&&tab=="Storage Management") loadStorage() }
    var showApplication by remember { mutableStateOf(false) }
    var applicationFormError by remember { mutableStateOf("") }
    var schemeQuery by remember { mutableStateOf("") }
    var selectedDocumentType by remember { mutableStateOf("") }
    var selectedDocumentUris by remember { mutableStateOf<Map<String,Uri>>(emptyMap()) }
    var linkedMobileValues by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
    val requiredDocumentPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&selectedDocumentType.isNotBlank()) selectedDocumentUris=selectedDocumentUris+(selectedDocumentType to uri)
    }
    val latestApplicationId=sections.firstOrNull{it.title=="मेरे आवेदन"}?.rows?.firstOrNull()?.optString("id").orEmpty()
    val documentPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null&&latestApplicationId.isNotBlank())onUploadDocument(latestApplicationId,uri)}
    val cameraPicker=rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()){bitmap->if(bitmap!=null&&latestApplicationId.isNotBlank())onCameraDocument(latestApplicationId,bitmap)}
    var selectedStaffApplicationId by remember { mutableStateOf("") }
    var selectedStaffAssignmentId by remember { mutableStateOf("") }
    val staffFinalPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&selectedStaffApplicationId.isNotBlank()&&selectedStaffAssignmentId.isNotBlank())
            onStaffFinalUpload(selectedStaffApplicationId,selectedStaffAssignmentId,uri)
    }
    var selectedPhotoStaffId by remember { mutableStateOf("") }
    val staffPhotoPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&selectedPhotoStaffId.isNotBlank()) onUpdateStaffPhoto(selectedPhotoStaffId,uri)
    }
    var selectedSpecialApplicationId by remember { mutableStateOf("") }
    val specialDocumentPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->
        if(uri!=null&&selectedSpecialApplicationId.isNotBlank()) onSpecialDocUpload(selectedSpecialApplicationId,uri)
    }
    val lockerPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)onLockerUpload(uri)}
    var chatText by remember { mutableStateOf("") }
    var teamRole by remember { mutableStateOf("Staff") }
    var teamName by remember { mutableStateOf("") }
    var teamMobile by remember { mutableStateOf("") }
    var teamPassword by remember { mutableStateOf("") }
    var customerName by remember { mutableStateOf("") }
    var customerMobile by remember { mutableStateOf("") }
    var customerAddress by remember { mutableStateOf("") }
    var customerPassword by remember { mutableStateOf("") }
    var applicant by remember { mutableStateOf(s.name) }
    var applicantMobile by remember { mutableStateOf("") }
    var applicantService by remember { mutableStateOf("") }
    var applicantAddress by remember { mutableStateOf("") }
    var applicantDetails by remember { mutableStateOf("") }
    LaunchedEffect(applicantService) {
        selectedDocumentUris=emptyMap()
        linkedMobileValues=emptyMap()
        if(s.role=="Customer"&&applicantService.isNotBlank()) onLoadRequiredDocs(applicantService.trim())
    }
    var specialApplicant by remember { mutableStateOf("") }
    var specialMobile by remember { mutableStateOf("") }
    var specialAddress by remember { mutableStateOf("") }
    var specialScheme by remember { mutableStateOf("श्रम विभाग आवेदन") }
    var specialDetails by remember { mutableStateOf("") }
    var proposalTitle by remember { mutableStateOf("") }
    var proposalCategory by remember { mutableStateOf("सरकारी योजना") }
    var proposalSummary by remember { mutableStateOf("") }
    var proposalDescription by remember { mutableStateOf("") }
    var proposalBenefits by remember { mutableStateOf("") }
    var proposalEligibility by remember { mutableStateOf("") }
    var proposalDocuments by remember { mutableStateOf("") }
    var proposalSteps by remember { mutableStateOf("") }
    var proposalAdminNote by remember { mutableStateOf("") }
    var showSpecialForm by remember { mutableStateOf(false) }
    var adminFeeText by remember { mutableStateOf("50") }
    var adminFeeCurrent by remember { mutableStateOf<Int?>(null) }
    var adminRecordTitle by remember { mutableStateOf("") }
    var adminRecordDescription by remember { mutableStateOf("") }
    var adminRecordCategory by remember { mutableStateOf("") }
    var adminRecordSummary by remember { mutableStateOf("") }
    var adminRecordBenefits by remember { mutableStateOf("") }
    var adminRecordEligibility by remember { mutableStateOf("") }
    var adminRecordDocuments by remember { mutableStateOf("") }
    var adminRecordSteps by remember { mutableStateOf("") }
    var adminEditingId by remember { mutableStateOf("") }
    var adminEditingActive by remember { mutableStateOf(true) }
    var adminEditingFeatured by remember { mutableStateOf(false) }
    var adminEditingSortOrder by remember { mutableStateOf(1000) }
    var adminDeleteTarget by remember { mutableStateOf<Pair<String,String>?>(null) }
    LaunchedEffect(tab,sections) {
        if(s.role=="Admin" && tab=="Settings") {
            val setting=sections.flatMap { it.rows }.firstOrNull { it.optString("setting_key")=="application_service_fee" }
            val value=setting?.optJSONObject("setting_value")
            val amount=value?.optInt("amount",-1) ?: -1
            if(amount>=0) { adminFeeCurrent=amount; adminFeeText=amount.toString() }
        }
    }
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Blue,Color(0xFF2C83EC)))).padding(16.dp),verticalAlignment=Alignment.CenterVertically){
            Column(Modifier.weight(1f)){Text("SK Digital Cyber Cafe",color=Color.White,fontWeight=FontWeight.ExtraBold,fontSize=17.sp);Text(s.role+" • "+s.name+"  |  Digital Seva",color=Color(0xFFEAF2FF),fontSize=12.sp)}
            IconButton(onClick=onRefresh){Icon(Icons.Default.Refresh,null,tint=Color.White)}
            TextButton(onClick=onLogout){Text("Logout",color=Color.White,fontWeight=FontWeight.Bold)}
        }
        Text(when(s.role){"Customer"->"नमस्ते "+s.name+"!";"Staff"->"आपके काम और Assignments";"Special Staff"->"श्रम विभाग कार्य पोर्टल";else->"Admin Control Dashboard"},Modifier.padding(start=17.dp,top=17.dp,bottom=10.dp),color=Ink,fontWeight=FontWeight.Bold,fontSize=19.sp)
        Column(Modifier.fillMaxWidth().padding(horizontal=12.dp, vertical=4.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            tabs(s.role).chunked(3).forEach { group ->
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    group.forEach { item ->
                        val glyph=when(item) {
                            "मेरे आवेदन","Applications"->"📄";"Document Locker","Documents"->"🗂️";"योजनाएँ","Scheme Proposals"->"🏛️"
                            "सूचनाएँ","Homepage Notice"->"🔔";"सहायता चैट","Customer Chat"->"💬";"प्रोफाइल"->"👤"
                            "Customer ID","Customers"->"🪪";"मेरे Assignments","Team Tasks"->"📋";"मेरे काम"->"🧰"
                            "टीम संदेश","Staff"->"👥";"Control Room"->"📊";"Shram Applications"->"🛠️"
                            "Guest Requests"->"📝";"Services"->"🧾";"Storage Management"->"🗄️";"Settings"->"⚙️";"Guest Requests"->"📝"
                            else->"📌"
                        }
                        Card(Modifier.weight(1f).clickable { onTab(item) },colors=CardDefaults.cardColors(containerColor=if(tab==item)Color(0xFFE2EEFF) else Color.White),border=androidx.compose.foundation.BorderStroke(1.dp,if(tab==item)Blue else Color(0xFFE1EAF5)),shape=RoundedCornerShape(13.dp)) {
                            Column(Modifier.fillMaxWidth().padding(vertical=9.dp,horizontal=4.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                                Text(glyph,fontSize=20.sp)
                                Text(item,fontSize=10.sp,fontWeight=FontWeight.SemiBold,color=if(tab==item)Blue else Ink,maxLines=1)
                            }
                        }
                    }
                    repeat(3-group.size){Spacer(Modifier.weight(1f))}
                }
            }
        }
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=7.dp),color=Blue)
        if(message.isNotBlank())Text(message,Modifier.padding(14.dp),color=Color(0xFFB3261E),fontSize=12.sp)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(15.dp)){
            if(s.role=="Admin"&&tab=="Storage Management") {
                Card(Modifier.fillMaxWidth().padding(bottom=12.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)) {
                    Column(Modifier.padding(14.dp)) {
                        Text("Admin Storage Management",fontWeight=FontWeight.Bold,color=Ink,fontSize=18.sp)
                        Text("Private buckets की फाइलें देखें। केवल चुनी हुई, किसी रिकॉर्ड से असंबद्ध फाइल हटाई जा सकती है।",fontSize=11.sp,color=Color(0xFF60758C))
                        Spacer(Modifier.height(10.dp))
                        storageBuckets.forEach { bucket ->
                            OutlinedButton(onClick={loadStorage(bucket,"")},enabled=!storageBusy,modifier=Modifier.fillMaxWidth()) {
                                Text((if(storageBucket==bucket)"✓ " else "")+bucket)
                            }
                        }
                        if(storagePath.isNotBlank()) {
                            OutlinedButton(onClick={loadStorage(storageBucket,storagePath.substringBeforeLast("/", ""))},enabled=!storageBusy,modifier=Modifier.fillMaxWidth()){Text("← पीछे जाएँ")}
                        }
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("Path: /"+storagePath,Modifier.weight(1f),fontSize=11.sp,color=Color(0xFF60758C))
                            TextButton(onClick={loadStorage()},enabled=!storageBusy){Text("Refresh")}
                        }
                        if(storageBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                        if(storageMessage.isNotBlank()) Text(storageMessage,color=if(storageMessage.contains("नहीं")||storageMessage.contains("Error"))Color(0xFFB3261E) else Blue,fontSize=12.sp)
                        if(storageEntries.isEmpty()&&!storageBusy) Text("इस स्थान पर कोई फाइल या Folder नहीं मिला।",color=Color(0xFF71849A),fontSize=12.sp)
                        storageEntries.forEach { entry ->
                            val name=entry.optString("name")
                            val path=entry.optString("path")
                            val folder=entry.optBoolean("is_folder")
                            Card(Modifier.fillMaxWidth().padding(top=6.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFFF7FAFE)),shape=RoundedCornerShape(10.dp)) {
                                Column(Modifier.padding(10.dp)) {
                                    Text((if(folder)"📁 " else "📄 ")+name,color=Ink,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                                    if(!folder) {
                                        Text("आकार: "+entry.optLong("size")+" bytes",color=Color(0xFF60758C),fontSize=10.sp)
                                        OutlinedButton(onClick={storageDeleteTarget=JSONObject().put("bucket",storageBucket).put("path",path)},enabled=!storageBusy,modifier=Modifier.fillMaxWidth()){Text("चुनी हुई फाइल हटाएँ",color=Color(0xFFB3261E))}
                                    } else {
                                        OutlinedButton(onClick={loadStorage(storageBucket,path)},enabled=!storageBusy,modifier=Modifier.fillMaxWidth()){Text("Folder खोलें")}
                                    }
                                }
                            }
                        }
                        Text("सुरक्षा: आवेदन/ग्राहक रिकॉर्ड से जुड़ी फाइलें इस स्क्रीन से नहीं हटेंगी। पहले Backup लें।",color=Color(0xFF8A5A00),fontSize=11.sp)
                    }
                }
                if(storageDeleteTarget!=null) AlertDialog(
                    onDismissRequest={storageDeleteTarget=null},
                    title={Text("फाइल स्थायी रूप से हटाएँ?")},
                    text={Text("फाइल: "+storageDeleteTarget!!.optString("path")+"\nBucket: "+storageDeleteTarget!!.optString("bucket")+"\n\nयह कार्रवाई वापस नहीं होगी। पुष्टि के बाद ही हटेगी।")},
                    confirmButton={TextButton(onClick={
                        val target=storageDeleteTarget;storageDeleteTarget=null
                        if(target!=null) storageScope.launch {
                            storageBusy=true
                            try {
                                adminStorageRequest(s,JSONObject().put("action","delete").put("bucket",target.optString("bucket")).put("path",target.optString("path")).put("confirm",target.optString("bucket")+"/"+target.optString("path")))
                                storageMessage="चुनी हुई फाइल हटा दी गई।";loadStorage()
                            } catch(e:Exception){storageMessage=e.message?:"फाइल नहीं हटाई गई。"}
                            finally {storageBusy=false}
                        }
                    }){Text("हाँ, हटाएँ",color=Color(0xFFB3261E))}},
                    dismissButton={TextButton(onClick={storageDeleteTarget=null}){Text("रद्द करें")}}
                )
            }
            if(s.role=="Customer"&&tab=="Document Locker") Card(Modifier.fillMaxWidth().padding(bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)){
                Column(Modifier.padding(14.dp)){
                    Text("आपका सुरक्षित Document Locker",fontWeight=FontWeight.Bold,color=Ink,fontSize=17.sp)
                    Text("अपने जरूरी PDF और फोटो यहाँ रखें। दस्तावेज़ केवल आपके Login और अधिकृत Admin को उपलब्ध होंगे। अधिकतम 5 MB प्रति फाइल।",fontSize=11.sp,color=Color(0xFF60758C))
                    Button(onClick={lockerPicker.launch(arrayOf("application/pdf","image/jpeg","image/png"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("दस्तावेज़ अपलोड करें")}
                }
            }
            if(s.role=="Staff"&&tab=="योजना प्रस्ताव") Card(Modifier.fillMaxWidth().padding(bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)){
                Column(Modifier.padding(14.dp)){
                    Text("नई सरकारी योजना का प्रस्ताव",fontWeight=FontWeight.Bold,color=Ink,fontSize=17.sp)
                    Text("Staff का प्रस्ताव Admin की मंजूरी के बाद ही Customer को दिखेगा।",fontSize=11.sp,color=Color(0xFF60758C))
                    OutlinedTextField(proposalTitle,{proposalTitle=it},modifier=Modifier.fillMaxWidth(),label={Text("योजना का नाम")},singleLine=true)
                    OutlinedTextField(proposalCategory,{proposalCategory=it},modifier=Modifier.fillMaxWidth(),label={Text("श्रेणी")},singleLine=true)
                    OutlinedTextField(proposalSummary,{proposalSummary=it},modifier=Modifier.fillMaxWidth(),label={Text("संक्षिप्त जानकारी")},minLines=2)
                    OutlinedTextField(proposalDescription,{proposalDescription=it},modifier=Modifier.fillMaxWidth(),label={Text("पूरी जानकारी")},minLines=2)
                    OutlinedTextField(proposalBenefits,{proposalBenefits=it},modifier=Modifier.fillMaxWidth(),label={Text("लाभ")},minLines=2)
                    OutlinedTextField(proposalEligibility,{proposalEligibility=it},modifier=Modifier.fillMaxWidth(),label={Text("पात्रता")},minLines=2)
                    OutlinedTextField(proposalDocuments,{proposalDocuments=it},modifier=Modifier.fillMaxWidth(),label={Text("जरूरी दस्तावेज़")},minLines=2)
                    OutlinedTextField(proposalSteps,{proposalSteps=it},modifier=Modifier.fillMaxWidth(),label={Text("आवेदन प्रक्रिया")},minLines=2)
                    Button(onClick={
                        val body=JSONObject().put("title",proposalTitle.trim()).put("category",proposalCategory.trim()).put("summary",proposalSummary.trim()).put("description",proposalDescription.trim()).put("benefits",proposalBenefits.trim()).put("eligibility",proposalEligibility.trim()).put("documents",proposalDocuments.trim()).put("application_steps",proposalSteps.trim())
                        onAdminRecord("staff_scheme_proposals","",body,"create")
                    },enabled=!busy&&proposalTitle.trim().length>=2&&proposalCategory.trim().length>=2,modifier=Modifier.fillMaxWidth()){Text(if(busy)"जमा हो रहा है…" else "Admin को प्रस्ताव भेजें")}
                }
            }
            if(s.role=="Admin"&&tab=="Scheme Proposals") OutlinedTextField(proposalAdminNote,{proposalAdminNote=it},modifier=Modifier.fillMaxWidth().padding(bottom=10.dp),label={Text("Admin टिप्पणी (वैकल्पिक)")},minLines=2)
            if(s.role=="Special Staff"&&tab=="मेरे आवेदन") {
                Button(onClick={showSpecialForm=!showSpecialForm},modifier=Modifier.fillMaxWidth()){Text(if(showSpecialForm)"आवेदन फॉर्म बंद करें" else "+ नया श्रमिक आवेदन")}
                if(showSpecialForm) Card(Modifier.fillMaxWidth().padding(top=10.dp,bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(16.dp)){
                    Column(Modifier.padding(14.dp)){
                        Text("श्रम विभाग आवेदन",fontWeight=FontWeight.Bold,color=Ink,fontSize=17.sp)
                        OutlinedTextField(specialApplicant,{specialApplicant=it},modifier=Modifier.fillMaxWidth(),label={Text("आवेदक का पूरा नाम")},singleLine=true)
                        OutlinedTextField(specialMobile,{specialMobile=it.filter(Char::isDigit).take(10)},modifier=Modifier.fillMaxWidth(),label={Text("10 अंकों का मोबाइल")},singleLine=true)
                        OutlinedTextField(specialAddress,{specialAddress=it},modifier=Modifier.fillMaxWidth(),label={Text("पूरा पता")},minLines=2)
                        OutlinedTextField(specialScheme,{specialScheme=it},modifier=Modifier.fillMaxWidth(),label={Text("योजना / आवेदन का नाम")},singleLine=true)
                        OutlinedTextField(specialDetails,{specialDetails=it},modifier=Modifier.fillMaxWidth(),label={Text("अतिरिक्त जानकारी")},minLines=2)
                        Button(onClick={onSubmitSpecialApplication(specialApplicant,specialMobile,specialAddress,specialScheme,specialDetails)},enabled=!busy&&specialApplicant.trim().length>=2&&specialMobile.length==10&&specialScheme.trim().length>=2,modifier=Modifier.fillMaxWidth()){Text(if(busy)"जमा हो रहा है…" else "आवेदन Admin को भेजें")}
                        Text("आवेदन पहले Pending Documents में रहेगा। दस्तावेज़ जमा करने और Admin की जाँच के बाद आगे बढ़ेगा।",fontSize=11.sp,color=Color(0xFF60758C))
                    }
                }
            }
            if(tab=="प्रोफाइल") Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(20.dp),elevation=CardDefaults.cardElevation(2.dp)){
                Column(Modifier.fillMaxWidth().padding(20.dp),horizontalAlignment=Alignment.CenterHorizontally){
                    Box(Modifier.size(82.dp).background(Brush.linearGradient(listOf(Blue,Color(0xFF62A5F4))),RoundedCornerShape(24.dp)),contentAlignment=Alignment.Center){
                        val initials=s.name.trim().split(Regex("\\s+")).take(2).mapNotNull{it.firstOrNull()?.uppercaseChar()}.joinToString("")
                        Text(initials,color=Color.White,fontWeight=FontWeight.ExtraBold,fontSize=28.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(s.name,color=Ink,fontWeight=FontWeight.ExtraBold,fontSize=20.sp)
                    Text(s.role,color=Blue,fontWeight=FontWeight.SemiBold,fontSize=13.sp)
                    Spacer(Modifier.height(18.dp))
                    HorizontalDivider(color=Color(0xFFE5EDF6))
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Account Role",color=Color(0xFF71849A),fontSize=12.sp);Text(s.role,color=Ink,fontWeight=FontWeight.SemiBold,fontSize=12.sp)}
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("Account Name",color=Color(0xFF71849A),fontSize=12.sp);Text(s.name,color=Ink,fontWeight=FontWeight.SemiBold,fontSize=12.sp)}
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("User ID",color=Color(0xFF71849A),fontSize=12.sp);Text(s.uid.take(8)+"…",color=Ink,fontWeight=FontWeight.SemiBold,fontSize=12.sp)}
                    Spacer(Modifier.height(16.dp))
                    Surface(color=Color(0xFFEAF7EF),shape=RoundedCornerShape(12.dp),modifier=Modifier.fillMaxWidth()){
                        Text("आपका Login सुरक्षित session में सेव है। App बंद करने पर दोबारा Login की जरूरत सामान्यतः नहीं होगी।",Modifier.padding(12.dp),color=Green,fontSize=12.sp)
                    }
                    Spacer(Modifier.height(14.dp))
                    Text("SK Digital Cyber Cafe • Android App v3.0.0 Beta 1",color=Color(0xFF71849A),fontSize=11.sp)
                }
            }
            if(tab=="सहायता चैट"||tab=="Customer Chat") {
                Text("Customer और टीम के बीच संदेश",color=Ink,fontWeight=FontWeight.Bold,fontSize=16.sp)
                if(chatThread==null) Text(if(s.role=="Customer")"Chat तैयार की जा रही है…" else "बातचीत देखने के लिए नीचे किसी Customer की Chat Request चुनें।",color=Blue,fontSize=12.sp)
                else Text("बातचीत: "+chatThread.optString("customer_name")+" • "+chatThread.optString("customer_mobile"),color=Blue,fontSize=12.sp)
                chatRows.forEach { msg ->
                    Card(Modifier.fillMaxWidth().padding(vertical=4.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(12.dp)){
                        Column(Modifier.padding(11.dp)){
                            Text(msg.optString("sender_name").ifBlank{msg.optString("sender_role")},fontWeight=FontWeight.Bold,color=Ink,fontSize=12.sp)
                            Text(msg.optString("message"),color=Color(0xFF536A80),fontSize=13.sp)
                        }
                    }
                }
                OutlinedTextField(chatText,{chatText=it},modifier=Modifier.fillMaxWidth(),label={Text("अपना संदेश लिखें")},minLines=2)
                Button(onClick={onSendChat(chatThread?.optString("id").orEmpty(),chatText)},enabled=!busy&&chatThread!=null&&chatText.trim().isNotEmpty(),modifier=Modifier.fillMaxWidth()){Text(if(busy)"भेजा जा रहा है…" else "संदेश भेजें")}
                Spacer(Modifier.height(12.dp))
            }
            if((s.role=="Admin"&&tab=="Customers")||(s.role=="Staff"&&tab=="Customer ID")) Card(Modifier.fillMaxWidth().padding(bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)){
                Column(Modifier.padding(14.dp)) {
                    Text("नई Customer ID बनाएँ",fontWeight=FontWeight.Bold,color=Ink,fontSize=17.sp)
                    Text(if(s.role=="Admin")"Admin द्वारा बनाई गई ID तुरंत Active होगी।" else "Staff द्वारा बनाई गई ID Admin Approval के बाद Active होगी।",fontSize=11.sp,color=Color(0xFF60758C))
                    OutlinedTextField(customerName,{customerName=it},modifier=Modifier.fillMaxWidth(),label={Text("ग्राहक का पूरा नाम")},singleLine=true)
                    OutlinedTextField(customerMobile,{customerMobile=it.filter(Char::isDigit).take(10)},modifier=Modifier.fillMaxWidth(),label={Text("10 अंकों का मोबाइल नंबर")},singleLine=true)
                    OutlinedTextField(customerAddress,{customerAddress=it},modifier=Modifier.fillMaxWidth(),label={Text("पूरा पता (वैकल्पिक)")},minLines=2)
                    OutlinedTextField(customerPassword,{customerPassword=it},modifier=Modifier.fillMaxWidth(),label={Text("अस्थायी Password (कम से कम 8 अक्षर)")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                    Button(onClick={onCreateCustomerAccount(customerName,customerMobile,customerAddress,customerPassword)},enabled=!busy&&customerName.trim().length>=2&&customerMobile.length==10&&customerPassword.length>=8,modifier=Modifier.fillMaxWidth()){Text(if(busy)"Customer ID बनाई जा रही है…" else "Customer ID बनाएँ")}
                    Text("Login ID मोबाइल नंबर होगा। Password ग्राहक को सुरक्षित तरीके से दें।",fontSize=11.sp,color=Color(0xFF60758C))
                }
            }
            if(s.role=="Admin"&&tab=="Staff") Card(Modifier.fillMaxWidth().padding(bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)){
                Column(Modifier.padding(14.dp)){
                    Text("नई Team ID बनाएँ",fontWeight=FontWeight.Bold,color=Ink,fontSize=17.sp)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                        FilterChip(selected=teamRole=="Staff",onClick={teamRole="Staff"},label={Text("Staff")})
                        FilterChip(selected=teamRole=="Special Staff",onClick={teamRole="Special Staff"},label={Text("Special Staff")})
                    }
                    OutlinedTextField(teamName,{teamName=it},modifier=Modifier.fillMaxWidth(),label={Text("पूरा नाम")},singleLine=true)
                    OutlinedTextField(teamMobile,{teamMobile=it.filter(Char::isDigit).take(10)},modifier=Modifier.fillMaxWidth(),label={Text("10 अंकों का मोबाइल")},singleLine=true)
                    OutlinedTextField(teamPassword,{teamPassword=it},modifier=Modifier.fillMaxWidth(),label={Text("अस्थायी पासवर्ड (कम से कम 8 अक्षर)")},singleLine=true,visualTransformation=PasswordVisualTransformation())
                    Button(onClick={onCreateTeam(teamName,teamMobile,teamPassword,teamRole=="Special Staff")},enabled=!busy&&teamName.trim().length>=2&&teamMobile.length==10&&teamPassword.length>=8,modifier=Modifier.fillMaxWidth()){Text(if(busy)"ID बनाई जा रही है…" else "ID बनाएँ")}
                    Text("नई ID पर पहली Login में पासवर्ड बदलना आवश्यक होगा।",fontSize=11.sp,color=Color(0xFF60758C))
                }
            }
            if(s.role=="Customer" && tab=="मेरे आवेदन") {
                Button(onClick={showApplication=!showApplication},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(13.dp)){Text(if(showApplication)"आवेदन फॉर्म बंद करें" else "+ नया आवेदन करें")}
                if(showApplication) Card(Modifier.fillMaxWidth().padding(top=10.dp,bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)){
                    Column(Modifier.padding(14.dp)){
                        Text("नया आवेदन",fontWeight=FontWeight.Bold,color=Ink,fontSize=18.sp)
                        OutlinedTextField(applicant,{applicant=it},modifier=Modifier.fillMaxWidth(),label={Text("आवेदक का नाम")},singleLine=true)
                        OutlinedTextField(applicantMobile,{applicantMobile=it.filter(Char::isDigit).take(10)},modifier=Modifier.fillMaxWidth(),label={Text("मोबाइल नंबर")},singleLine=true)
                        OutlinedTextField(applicantService,{applicantService=it},modifier=Modifier.fillMaxWidth(),label={Text("योजना / सेवा का नाम")},singleLine=true)
                        OutlinedTextField(applicantAddress,{applicantAddress=it},modifier=Modifier.fillMaxWidth(),label={Text("पता (वैकल्पिक)")},singleLine=true)
                        OutlinedTextField(applicantDetails,{applicantDetails=it},modifier=Modifier.fillMaxWidth(),label={Text("अतिरिक्त जानकारी (वैकल्पिक)")},minLines=2)
                        if(applicantService.isNotBlank()) {
                            Text("इस सेवा के लिए दस्तावेज़",fontWeight=FontWeight.Bold,color=Ink,fontSize=15.sp)
                            if(requiredDocs.isEmpty()) Text("दस्तावेज़ सूची लोड हो रही है या उपलब्ध नहीं है।",color=Color(0xFF60758C),fontSize=12.sp)
                            requiredDocs.forEach { doc ->
                                val docName=doc.optString("document_name")
                                val isRequired=doc.optBoolean("is_required",false)
                                Card(Modifier.fillMaxWidth().padding(vertical=4.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(12.dp)) {
                                    Row(Modifier.fillMaxWidth().padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(docName+(if(isRequired)" *" else " (वैकल्पिक)"),fontWeight=FontWeight.SemiBold,color=Ink,fontSize=13.sp)
                                            val linkedMobileDoc=(docName.contains("आधार")||docName.contains("aadhaar",true)||docName.contains("aadhar",true))&&(docName.contains("मोबाइल")||docName.contains("mobile",true))
                                            if(linkedMobileDoc) {
                                                OutlinedTextField(value=linkedMobileValues[docName].orEmpty(),onValueChange={v->linkedMobileValues=linkedMobileValues+(docName to v.filter(Char::isDigit).take(10))},modifier=Modifier.fillMaxWidth(),label={Text("आधार से जुड़ा मोबाइल नंबर")},singleLine=true)
                                            } else {
                                                Text(selectedDocumentUris[docName]?.lastPathSegment?.substringAfterLast('/') ?: "PDF / JPG / PNG • अधिकतम 5 MB",color=Color(0xFF60758C),fontSize=11.sp)
                                            }
                                        }
                                        val linkedMobileDoc=(docName.contains("आधार")||docName.contains("aadhaar",true)||docName.contains("aadhar",true))&&(docName.contains("मोबाइल")||docName.contains("mobile",true))
                                        if(!linkedMobileDoc) OutlinedButton(onClick={selectedDocumentType=docName;requiredDocumentPicker.launch(arrayOf("application/pdf","image/jpeg","image/png"))},enabled=!busy) { Text(if(selectedDocumentUris.containsKey(docName))"बदलें" else "फाइल चुनें") }
                                    }
                                }
                            }
                        }
                        if(applicationFormError.isNotBlank()) Text(applicationFormError,color=Color(0xFFB42318),fontSize=12.sp,modifier=Modifier.padding(vertical=6.dp))
                        Button(onClick={
                            val missing=requiredDocs.filter{doc->
                                if(!doc.optBoolean("is_required",false)) false else {
                                    val name=doc.optString("document_name")
                                    val linked=(name.contains("आधार")||name.contains("aadhaar",true)||name.contains("aadhar",true))&&(name.contains("मोबाइल")||name.contains("mobile",true))
                                    if(linked) !linkedMobileValues[name].orEmpty().matches(Regex("[6-9][0-9]{9}")) else !selectedDocumentUris.containsKey(name)
                                }
                            }
                            if(missing.isNotEmpty()) applicationFormError="कृपया जरूरी दस्तावेज़ / जानकारी भरें: "+missing.joinToString(", "){it.optString("document_name")}
                            else {
                                applicationFormError=""
                                val mobileNotes=linkedMobileValues.filterValues{it.isNotBlank()}.map{it.key+": "+it.value}
                                val allDetails=(listOf(applicantDetails.trim())+mobileNotes).filter{it.isNotBlank()}.joinToString("\n")
                                onSubmitApplication(applicant,applicantMobile,applicantService,applicantAddress,allDetails,selectedDocumentUris)
                            }
                        },enabled=!busy&&applicant.trim().isNotEmpty()&&applicantMobile.length==10&&applicantService.trim().isNotEmpty(),modifier=Modifier.fillMaxWidth()){Text(if(busy)"जमा हो रहा है…" else "आवेदन जमा करें")}
                    }
                }
                if(latestApplicationId.isNotBlank()) Card(Modifier.fillMaxWidth().padding(top=10.dp,bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(16.dp)){
                    Column(Modifier.padding(14.dp)){
                        Text("दस्तावेज़ अपलोड",fontWeight=FontWeight.Bold,color=Ink,fontSize=17.sp)
                        Text("नवीनतम आवेदन में PDF / JPG / PNG (अधिकतम 5 MB) जोड़ें। फाइल निजी रहेगी।",color=Color(0xFF60758C),fontSize=12.sp)
                        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            OutlinedButton(onClick={documentPicker.launch(arrayOf("application/pdf","image/jpeg","image/png"))},enabled=!busy,modifier=Modifier.weight(1f)){Text("फाइल चुनें")}
                            OutlinedButton(onClick={cameraPicker.launch(null as Void?)},enabled=!busy,modifier=Modifier.weight(1f)){Text("कैमरा फोटो")}
                        }
                    }
                }
            }
            if(s.role=="Customer"&&tab=="योजनाएँ") {
                OutlinedTextField(
                    value=schemeQuery,
                    onValueChange={schemeQuery=it},
                    modifier=Modifier.fillMaxWidth().padding(bottom=12.dp),
                    label={Text("योजना खोजें")},
                    placeholder={Text("योजना का नाम या शब्द लिखें")},
                    singleLine=true,
                    shape=RoundedCornerShape(14.dp),
                    leadingIcon={Icon(Icons.Default.Search,null)}
                )
            }
            if(s.role=="Admin" && adminDeleteTarget!=null) {
        AlertDialog(
            onDismissRequest={adminDeleteTarget=null},
            title={Text("रिकॉर्ड हटाएँ?")},
            text={Text("यह रिकॉर्ड स्थायी रूप से हटाया जाएगा। यह कार्रवाई वापस नहीं होगी।")},
            confirmButton={TextButton(onClick={val target=adminDeleteTarget;adminDeleteTarget=null;if(target!=null)onAdminRecord(target.first,target.second,JSONObject(),"delete")}){Text("हाँ, हटाएँ",color=Color(0xFFB3261E))}},
            dismissButton={TextButton(onClick={adminDeleteTarget=null}){Text("रद्द करें")}}
        )
    }
    if(s.role=="Admin" && (tab=="Services"||tab=="योजनाएँ")) Card(Modifier.fillMaxWidth().padding(bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)){
        Column(Modifier.padding(14.dp)) {
            Text(if(tab=="Services")"सेवा जोड़ें / संपादित करें" else "योजना जोड़ें / संपादित करें",fontWeight=FontWeight.Bold,color=Ink,fontSize=17.sp)
            OutlinedTextField(adminRecordTitle,{adminRecordTitle=it},modifier=Modifier.fillMaxWidth(),label={Text(if(tab=="Services")"सेवा का नाम" else "योजना का नाम")},singleLine=true)
            if(tab=="Services") {
                OutlinedTextField(adminRecordDescription,{adminRecordDescription=it},modifier=Modifier.fillMaxWidth(),label={Text("सेवा विवरण")},minLines=2)
            } else {
                OutlinedTextField(adminRecordCategory,{adminRecordCategory=it},modifier=Modifier.fillMaxWidth(),label={Text("श्रेणी")},singleLine=true)
                OutlinedTextField(adminRecordSummary,{adminRecordSummary=it},modifier=Modifier.fillMaxWidth(),label={Text("संक्षिप्त जानकारी")},minLines=2)
                OutlinedTextField(adminRecordDescription,{adminRecordDescription=it},modifier=Modifier.fillMaxWidth(),label={Text("पूरी जानकारी")},minLines=2)
                OutlinedTextField(adminRecordBenefits,{adminRecordBenefits=it},modifier=Modifier.fillMaxWidth(),label={Text("लाभ")},minLines=2)
                OutlinedTextField(adminRecordEligibility,{adminRecordEligibility=it},modifier=Modifier.fillMaxWidth(),label={Text("पात्रता")},minLines=2)
                OutlinedTextField(adminRecordDocuments,{adminRecordDocuments=it},modifier=Modifier.fillMaxWidth(),label={Text("जरूरी दस्तावेज़")},minLines=2)
                OutlinedTextField(adminRecordSteps,{adminRecordSteps=it},modifier=Modifier.fillMaxWidth(),label={Text("आवेदन प्रक्रिया")},minLines=2)
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(onClick={
                    val table=if(tab=="Services")"services" else "public_schemes"
                    val body=if(table=="services") JSONObject().put("name",adminRecordTitle.trim()).put("description",adminRecordDescription.trim()).put("active",if(adminEditingId.isBlank())true else adminEditingActive).put("sort_order",adminEditingSortOrder)
                    else JSONObject().put("title",adminRecordTitle.trim()).put("category",adminRecordCategory.trim()).put("summary",adminRecordSummary.trim()).put("description",adminRecordDescription.trim()).put("benefits",adminRecordBenefits.trim()).put("eligibility",adminRecordEligibility.trim()).put("documents",adminRecordDocuments.trim()).put("application_steps",adminRecordSteps.trim()).put("active",if(adminEditingId.isBlank())true else adminEditingActive).put("featured",adminEditingFeatured).put("sort_order",adminEditingSortOrder)
                    onAdminRecord(table,adminEditingId,body,if(adminEditingId.isBlank())"create" else "update")
                    adminEditingId="";adminRecordTitle="";adminRecordDescription="";adminRecordCategory="";adminRecordSummary="";adminRecordBenefits="";adminRecordEligibility="";adminRecordDocuments="";adminRecordSteps=""
                },enabled=!busy&&adminRecordTitle.trim().length>=2,modifier=Modifier.weight(1f)){Text(if(busy)"सेव…" else if(adminEditingId.isBlank())"नई एंट्री सेव करें" else "बदलाव सेव करें")}
                if(adminEditingId.isNotBlank()) OutlinedButton(onClick={adminEditingId="";adminRecordTitle="";adminRecordDescription="";adminRecordCategory="";adminRecordSummary="";adminRecordBenefits="";adminRecordEligibility="";adminRecordDocuments="";adminRecordSteps=""},modifier=Modifier.weight(1f)){Text("रद्द करें")}
            }
            Text("सभी बदलाव Admin Login से ही सेव होंगे। नई योजना स्वतः प्रकाशित होगी; प्रकाशित करने से पहले विवरण जाँच लें।",fontSize=11.sp,color=Color(0xFF60758C))
        }
    }
    if(s.role=="Admin"&&tab=="Settings") Card(Modifier.fillMaxWidth().padding(bottom=14.dp),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(17.dp)){
                Column(Modifier.padding(14.dp)){
                    Text("Customer आवेदन सेवा शुल्क",fontWeight=FontWeight.Bold,color=Ink,fontSize=16.sp)
                    Text("Supabase में सेव वर्तमान शुल्क: "+(adminFeeCurrent?.let{"₹$it"}?:"लोड हो रहा है…")+" प्रति आवेदन। सरकारी विभाग का शुल्क अलग रहेगा।",color=Color(0xFF60758C),fontSize=12.sp)
                    OutlinedTextField(value=adminFeeText,onValueChange={adminFeeText=it.filter(Char::isDigit).take(6)},modifier=Modifier.fillMaxWidth(),label={Text("सेवा शुल्क (₹)")},singleLine=true)
                    Button(onClick={adminFeeText.toIntOrNull()?.let(onAdminSaveFee) },enabled=!busy&&adminFeeText.toIntOrNull()!=null,modifier=Modifier.fillMaxWidth()){Text(if(busy)"सेव हो रहा है…" else "शुल्क सेव करें")}
                }
            }
            if(tab!="प्रोफाइल") sections.forEach{section->
                val visibleRows = if(s.role=="Customer"&&tab=="योजनाएँ"&&schemeQuery.isNotBlank()) {
                    section.rows.filter { item ->
                        val haystack=listOf("title","name","scheme_name","category","summary","description","benefits","eligibility","documents","application_steps","details")
                            .joinToString(" "){item.optString(it)}.lowercase()
                        haystack.contains(schemeQuery.trim().lowercase())
                    }
                } else section.rows
                Text(section.title,color=Ink,fontSize=17.sp,fontWeight=FontWeight.Bold);Spacer(Modifier.height(8.dp))
                if(visibleRows.isEmpty())Card(Modifier.fillMaxWidth(),colors=CardDefaults.cardColors(containerColor=Color.White)){Text(if(schemeQuery.isNotBlank()&&s.role=="Customer"&&tab=="योजनाएँ")"इस शब्द से कोई योजना नहीं मिली। दूसरा नाम या शब्द खोजें।" else section.empty,Modifier.padding(15.dp),color=Color(0xFF71849A),fontSize=13.sp)}
                visibleRows.forEach{item->
                    if(item.has("_error"))Card(Modifier.fillMaxWidth().padding(bottom=8.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFFFFF4F2))){Text(item.optString("_error"),Modifier.padding(13.dp),color=Color(0xFFB3261E),fontSize=12.sp)}
                    else{
                        val heading=listOf("title","scheme_title","applicant_name","full_name","subject","service","service_name","request_number","staff_name","customer_name","scheme_name","name","setting_key").firstNotNullOfOrNull{key->item.optString(key).takeIf{it.isNotBlank()}}?:"रिकॉर्ड"
                        val detail=listOf("application_number","mobile","applicant_mobile","category","instructions","summary","description","customer_mobile","special_staff_code","staff_code","sort_order").mapNotNull{key->item.optString(key).takeIf{it.isNotBlank()}}.joinToString(" • ")
                        val status=item.optString("status").ifBlank{item.optString("account_status").ifBlank{if(item.has("active"))if(item.optBoolean("active"))"Active" else "Inactive" else ""}}
                        Card(Modifier.fillMaxWidth().padding(bottom=8.dp).then(if(tab=="Customer Chat"&&s.role!="Customer") Modifier.clickable { onSelectChat(item) } else Modifier),colors=CardDefaults.cardColors(containerColor=Color.White),shape=RoundedCornerShape(15.dp),elevation=CardDefaults.cardElevation(1.dp)){
                            Column(Modifier.padding(13.dp)){
                                Row(verticalAlignment=Alignment.CenterVertically){Text(heading,Modifier.weight(1f),color=Ink,fontWeight=FontWeight.Bold,fontSize=13.sp);if(status.isNotBlank())Surface(color=if(status.contains("complete",true)||status=="Active")Color(0xFFE3F5E9) else Color(0xFFFFF3DB),shape=RoundedCornerShape(30.dp)){Text(status,Modifier.padding(horizontal=8.dp,vertical=4.dp),fontSize=10.sp,color=if(status=="Active"||status.contains("complete",true))Green else Color(0xFF8A5A00))}}
                                if(detail.isNotBlank()){Spacer(Modifier.height(5.dp));Text(detail,color=Color(0xFF60758C),fontSize=11.sp)}
                                val body=item.optString("body").ifBlank{item.optString("message").ifBlank{item.optString("benefits").ifBlank{item.optString("details").ifBlank{item.optString("staff_note").ifBlank{item.optString("setting_value")}}}}}
                                if(body.isNotBlank()){Spacer(Modifier.height(5.dp));Text(body,color=Color(0xFF536A80),fontSize=12.sp,maxLines=3)}
                                val specialDocs=item.optJSONArray("special_staff_application_documents")
                                if(specialDocs!=null&&specialDocs.length()>0) {
                                    Spacer(Modifier.height(8.dp))
                                    Text("अपलोड किए दस्तावेज़: ${specialDocs.length()}",color=Blue,fontWeight=FontWeight.SemiBold,fontSize=12.sp)
                                    for(docIndex in 0 until specialDocs.length()) {
                                        val doc=specialDocs.optJSONObject(docIndex) ?: continue
                                        Row(Modifier.fillMaxWidth().padding(top=5.dp),verticalAlignment=Alignment.CenterVertically) {
                                            Text(doc.optString("file_name"),Modifier.weight(1f),color=Ink,fontSize=11.sp,maxLines=2)
                                            TextButton(onClick={onOpenSpecialDoc(doc.optString("file_path"))},enabled=!busy){Text("देखें")}
                                        }
                                    }
                                }
                                if(s.role=="Special Staff"&&tab=="मेरे आवेदन"&&status=="Pending Documents"&&item.optString("id").isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick={selectedSpecialApplicationId=item.optString("id");specialDocumentPicker.launch(arrayOf("application/pdf","image/jpeg","image/png","image/webp"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("दस्तावेज़ जोड़ें (PDF / फोटो)")}
                                    if(specialDocs!=null&&specialDocs.length()>0) {
                                        Button(onClick={onSubmitSpecialToAdmin(item.optString("id"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("दस्तावेज़ पूरे — Admin को भेजें")}
                                    }
                                }
                                if(s.role=="Admin"&&tab=="Staff"&&item.optString("user_id").isNotBlank()&&item.has("staff_code")) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick={selectedPhotoStaffId=item.optString("user_id");staffPhotoPicker.launch(arrayOf("image/jpeg","image/png","image/webp"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Staff Profile Photo बदलें")}
                                }
                                if(s.role=="Staff"&&tab=="मेरे Assignments"&&item.optString("application_id").isNotBlank()&&item.optString("id").isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick={
                                        selectedStaffApplicationId=item.optString("application_id")
                                        selectedStaffAssignmentId=item.optString("id")
                                        staffFinalPicker.launch(arrayOf("application/pdf","image/jpeg","image/png"))
                                    },enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Final Document जमा करें")}
                                }
                                if(s.role=="Admin"&&(tab=="Services"||tab=="योजनाएँ")&&item.optString("id").isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedButton(onClick={
                                        adminEditingId=item.optString("id")
                                        adminEditingActive=item.optBoolean("active",true)
                                        adminEditingFeatured=item.optBoolean("featured",false)
                                        adminEditingSortOrder=item.optInt("sort_order",1000)
                                        adminRecordTitle=item.optString(if(tab=="Services")"name" else "title")
                                        adminRecordDescription=item.optString("description")
                                        adminRecordCategory=item.optString("category")
                                        adminRecordSummary=item.optString("summary")
                                        adminRecordBenefits=item.optString("benefits")
                                        adminRecordEligibility=item.optString("eligibility")
                                        adminRecordDocuments=item.optString("documents")
                                        adminRecordSteps=item.optString("application_steps")
                                    },enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("✏️ संपादित करें")}
                                    OutlinedButton(onClick={adminDeleteTarget=Pair(if(tab=="Services")"services" else "public_schemes",item.optString("id"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("रिकॉर्ड हटाएँ",color=Color(0xFFB3261E))}

                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick={onAdminToggleActive(if(tab=="Services")"services" else "public_schemes",item.optString("id"),!item.optBoolean("active"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){
                                        Text(if(item.optBoolean("active"))"सेवा / योजना बंद करें" else "सेवा / योजना प्रकाशित करें")
                                    }
                                }
                                if(s.role=="Admin"&&tab=="Applications"&&item.optString("id").isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Button(onClick={onExportApplicationPdf(item.optString("id"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("आवेदन + सभी दस्तावेज़ PDF / Print")}
                                }
                                if(s.role=="Customer"&&tab=="Document Locker"&&item.optString("file_path").isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    OutlinedButton(onClick={onLockerOpen(item.optString("file_path"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("दस्तावेज़ खोलें")}
                                    OutlinedButton(onClick={onLockerDelete(item.optString("id"),item.optString("file_path"))},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("दस्तावेज़ हटाएँ",color=Color(0xFFB3261E))}
                                }
                                if(s.role=="Admin"&&tab=="Scheme Proposals"&&status=="Pending") {
                                    Spacer(Modifier.height(8.dp))
                                    Button(onClick={onAdminRecord("staff_scheme_proposals",item.optString("id"),JSONObject().put("admin_note",proposalAdminNote.trim()),"approve")},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Approve करके प्रकाशित करें")}
                                    OutlinedButton(onClick={onAdminRecord("staff_scheme_proposals",item.optString("id"),JSONObject().put("admin_note",proposalAdminNote.trim()),"reject")},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Reject करें")}
                                }
                                if(s.role=="Admin"&&tab=="Customers"&&status=="Pending") {
                                    Spacer(Modifier.height(8.dp))
                                    Button(onClick={onApproveCustomer(item.optString("user_id"))},enabled=!busy&&item.optString("user_id").isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Customer ID Approve करें")}
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(15.dp))
            }
            if(sections.isEmpty()&&!loading&&tab!="सहायता चैट")Text("Refresh दबाकर डेटा दोबारा लोड करें।",color=Color(0xFF71849A))
            Text("पारदर्शी सेवा शुल्क • सरकारी शुल्क अलग • SK Digital Cyber Cafe",Modifier.fillMaxWidth().padding(vertical=15.dp),color=Green,fontSize=12.sp)
        }
    }
}
