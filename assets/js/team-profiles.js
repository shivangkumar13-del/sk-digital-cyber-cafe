(function(){
 const defaults=[{"id":"director","name":"Shivang Kumar","role":"Director & Founder","tag":"FOUNDER","photo":"assets/founder-shivang.jpg"},{"id":"ravi-kumar","name":"Ravi Kumar","role":"Operator","tag":"CUSTOMER SUPPORT","photo":"assets/ravi-kumar.jpg"},{"id":"suraj-kumar","name":"Suraj Kumar","role":"Operator","tag":"CUSTOMER SUPPORT","photo":""},{"id":"anuj-verma","name":"Anuj Verma","role":"Team Member","tag":"TEAM MEMBER","photo":"assets/anuj-kumar.jpg"},{"id":"ayush-singh","name":"Ayush Singh","role":"Team Member","tag":"TEAM MEMBER","photo":"assets/ayush-singh.jpg"}];
 const url='https://vbanawzfmubiezizuntg.supabase.co',key='sb_publishable_MB4tOykr7to-2joVAgiiEg_WhZj0B';
 async function init(){
  try{
   const client=window.supabase?.createClient(url,key);if(!client)return;
   const {data,error}=await client.from('site_settings').select('setting_value').eq('setting_key','team_profiles').maybeSingle();
   if(error||!Array.isArray(data?.setting_value?.profiles))return;
   const profiles=defaults.map(d=>({...d,...(data.setting_value.profiles.find(p=>p.id===d.id)||{})}));
   profiles.forEach(p=>{
    const card=document.querySelector('[data-team-member="'+p.id+'"]');if(!card)return;
    const img=card.querySelector('.sk-person-photo img'),tag=card.querySelector('.sk-person-tag'),name=card.querySelector('.sk-person-info h3'),role=card.querySelector('.sk-person-info p');
    if(img){if(p.photo)img.src=p.photo;img.alt=p.name;}
    if(tag)tag.textContent=p.tag||'SK DIGITAL TEAM';
    if(name)name.textContent=p.name;
    if(role)role.textContent=p.role;
    card.setAttribute('aria-label',p.name+' की प्रोफ़ाइल देखें');
   });
  }catch(e){console.warn('Team directory could not load saved profiles',e);}
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init);else init();
})();