import { createClient } from "https://esm.sh/@supabase/supabase-js@2";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, x-client-info, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
const reply=(data:unknown,status=200)=>new Response(JSON.stringify(data),{status,headers:{...cors,"Content-Type":"application/json"}});
const alphabet="ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
function makeCode(){const b=crypto.getRandomValues(new Uint8Array(8));return "SKSP"+Array.from(b,x=>alphabet[x%alphabet.length]).join("")}
Deno.serve(async(req)=>{
 if(req.method==="OPTIONS")return new Response("ok",{headers:cors});if(req.method!=="POST")return reply({error:"Method not allowed"},405);
 try{
  const url=Deno.env.get("SUPABASE_URL"),anon=Deno.env.get("SUPABASE_ANON_KEY"),service=Deno.env.get("STAFF_SERVICE_KEY"),token=req.headers.get("Authorization")?.replace(/^Bearer\s+/,"");
  if(!url||!anon||!service||!token)return reply({error:"Admin login जरूरी है।"},401);
  const uc=createClient(url,anon,{global:{headers:{Authorization:"Bearer "+token}},auth:{persistSession:false,autoRefreshToken:false}}),{data:u,error:ue}=await uc.auth.getUser();
  if(ue||!u.user)return reply({error:"Admin session सही नहीं है।"},401);
  const admin=createClient(url,service,{auth:{persistSession:false,autoRefreshToken:false}}),{data:a,error:ae}=await admin.from("admin_users").select("user_id").eq("user_id",u.user.id).eq("active",true).maybeSingle();
  if(ae||!a)return reply({error:"केवल Active Admin यह काम कर सकता है।"},403);
  const b=await req.json(),action=String(b.action||"");
  if(action==="create"){
   const fullName=String(b.full_name||"").trim().replace(/\s+/g," "),mobile=String(b.mobile||"").replace(/\D/g,""),password=String(b.password||"");
   if(fullName.length<2||fullName.length>100||!/^[6-9]\d{9}$/.test(mobile)||password.length<8||password.length>72)return reply({error:"नाम, 10 अंकों का मोबाइल और 8–72 अक्षर का Password सही भरें।"},400);
   const {data:dup,error:de}=await admin.from("special_staff_profiles").select("user_id").eq("mobile",mobile).maybeSingle();if(de)return reply({error:de.message},500);if(dup)return reply({error:"इस मोबाइल पर Special Staff पहले से मौजूद है।"},409);
   let code="",created=null;
   for(let i=0;i<5;i++){code=makeCode();const {data,error}=await admin.auth.admin.createUser({email:code.toLowerCase()+"@special.skdigital.test",password,email_confirm:true,user_metadata:{account_type:"special_staff",special_staff_code:code,full_name:fullName,mobile,must_change_password:true}});if(!error&&data.user){created=data.user;break}if(!String(error?.message||"").toLowerCase().includes("already"))return reply({error:error?.message||"Account नहीं बना।"},400)}
   if(!created)return reply({error:"Unique Special Staff ID नहीं बन पाई।"},500);
   const {error:pe}=await admin.from("special_staff_profiles").insert({user_id:created.id,special_staff_code:code,full_name:fullName,mobile,active:true,created_by:u.user.id});if(pe){await admin.auth.admin.deleteUser(created.id);return reply({error:"Profile नहीं बनी: "+pe.message},500)}
   return reply({success:true,special_staff_code:code,full_name:fullName,mobile});
  }

  if(action==="list"){const {data,error}=await admin.from("special_staff_profiles").select("user_id,special_staff_code,full_name,mobile,active,created_at").order("created_at",{ascending:false});if(error)return reply({error:error.message},400);return reply({success:true,staff:data||[]})}
  const id=String(b.user_id||"");if(!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(id))return reply({error:"Special Staff profile ID सही नहीं है।"},400);
  if(action==="toggle"){const active=b.active===true;const {error}=await admin.from("special_staff_profiles").update({active}).eq("user_id",id);if(error)return reply({error:error.message},400);return reply({success:true,active})}
  if(action==="reset"){const password=String(b.password||"");if(password.length<8||password.length>72)return reply({error:"Password 8–72 अक्षर का रखें।"},400);const {data:old,error:oe}=await admin.auth.admin.getUserById(id);if(oe||!old.user)return reply({error:"Special Staff Account नहीं मिला।"},404);const {error}=await admin.auth.admin.updateUserById(id,{password,user_metadata:{...(old.user.user_metadata||{}),must_change_password:true},app_metadata:{...(old.user.app_metadata||{}),must_change_password:true}});if(error)return reply({error:error.message},400);return reply({success:true})}

  return reply({error:"Invalid action"},400);
 }catch(e){return reply({error:e instanceof Error?e.message:"Server error"},500)}
});