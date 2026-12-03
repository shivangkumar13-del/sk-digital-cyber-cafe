(function(){
 const defaults=[{"id":"director","name":"Shivang Kumar","role":"Director & Founder","tag":"FOUNDER","photo":"assets/founder-shivang.jpg","bio":"","details":""},{"id":"ravi-kumar","name":"Ravi Kumar","role":"Operator","tag":"CUSTOMER SUPPORT","photo":"assets/ravi-kumar.jpg","bio":"","details":""},{"id":"suraj-kumar","name":"Suraj Kumar","role":"Operator","tag":"CUSTOMER SUPPORT","photo":"","bio":"","details":""},{"id":"anuj-verma","name":"Anuj Verma","role":"Team Member","tag":"TEAM MEMBER","photo":"assets/anuj-kumar.jpg","bio":"","details":""},{"id":"ayush-singh","name":"Ayush Singh","role":"Team Member","tag":"TEAM MEMBER","photo":"assets/ayush-singh.jpg","bio":"","details":""}];
 const escape=s=>String(s??'').replace(/[&<>"']/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
 const url=new URL(location.href);const id=url.searchParams.get('member')||'';
 const SUPABASE_URL='https://vbanawzfmubiezizuntg.supabase.co';
 const SUPABASE_KEY='sb_publishable_MB4tOykr7to-2joVAgiiEg_WhZj0B9';
 async function init(){
  const host=document.getElementById('teamProfileContent');if(!host)return;
  let profiles=defaults;
  try{const client=window.supabase?.createClient(SUPABASE_URL,SUPABASE_KEY);if(client){const {data}=await client.from('site_settings').select('setting_value').eq('setting_key','team_profiles').maybeSingle();if(Array.isArray(data?.setting_value?.profiles))profiles=defaults.map(d=>({...d,...(data.setting_value.profiles.find(p=>p.id===d.id)||{})}));}}catch(e){console.warn('Team profiles unavailable',e);}
  const p=profiles.find(x=>x.id===id);
  if(!p){host.innerHTML='<div class="team-empty">यह Team Profile उपलब्ध नहीं है। <a href="index.html">Homepage पर वापस जाएँ</a></div>';return;}
  document.title=p.name+' | SK Digital Cyber Cafe';
  host.innerHTML='<div class="team-profile-card"><div class="team-profile-photo">'+(p.photo?'<img src="'+escape(p.photo)+'" alt="'+escape(p.name)+'">':'<div class="team-profile-placeholder">SK</div>')+'</div><div class="team-profile-copy"><span class="team-profile-tag">'+escape(p.tag||'SK DIGITAL TEAM')+'</span><h1>'+escape(p.name)+'</h1><h2>'+escape(p.role)+'</h2><p class="team-profile-bio">'+escape(p.bio||'SK Digital Cyber Cafe की टीम का महत्वपूर्ण सदस्य।')+'</p>'+(p.details?'<div class="team-profile-details">'+escape(p.details).replace(/\n/g,'<br>')+'</div>':'')+'<a class="team-back" href="index.html#team">← हमारी टीम पर वापस जाएँ</a></div></div>';
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init);else init();
})();