(function(){
 const SUPABASE_URL='https://vbanawzfmubiezizuntg.supabase.co';
 const SUPABASE_KEY='sb_publishable_MB4tOykr7to-2joVAgiiEg_WhZj0B9';
 const clean=v=>String(v||'').replace(/[^0-9]/g,'').replace(/^0+/,'');
 const normalize=v=>{let n=clean(v);if(n.length===10)n='91'+n;return n;};
 async function init(){
  try{
   const client=window.supabase?.createClient(SUPABASE_URL,SUPABASE_KEY);
   if(!client)return;
   const {data,error}=await client.from('site_settings').select('setting_key,setting_value').in('setting_key',['contact_whatsapp','contact_call']);
   if(error)throw error;
   const values=Object.fromEntries((data||[]).map(x=>[x.setting_key,x.setting_value]));
   const wa=normalize(values.contact_whatsapp),call=normalize(values.contact_call);
   document.querySelectorAll('[data-sk-contact-whatsapp]').forEach(a=>{
    if(!wa){a.hidden=true;return;}
    a.href='https://wa.me/'+wa+'?text='+encodeURIComponent(a.dataset.message||'Namaste, mujhe SK Digital Cyber Cafe ki seva ke baare mein jankari chahiye.');
    a.hidden=false;
   });
   document.querySelectorAll('[data-sk-contact-call]').forEach(a=>{
    if(!call){a.hidden=true;return;}
    a.href='tel:+'+call;a.textContent='📞 +'+call+' पर कॉल करें';a.hidden=false;
   });
  }catch(e){document.querySelectorAll('[data-sk-contact-whatsapp],[data-sk-contact-call]').forEach(a=>a.hidden=true);console.warn('Site contact details unavailable',e);}
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init);else init();
})();