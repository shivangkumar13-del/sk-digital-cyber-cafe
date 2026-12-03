(function(){
 if(window.__skVisitorHeartbeatInstalled)return;
 window.__skVisitorHeartbeatInstalled=true;
 if(!window.supabase||typeof window.supabase.createClient!=='function')return;
 const SUPABASE_URL='https://vbanawzfmubiezizuntg.supabase.co';
 const SUPABASE_KEY='sb_publishable_MB4tOykr7to-2joVAgiiEg_WhZjI0B9';
 const client=window.supabase.createClient(SUPABASE_URL,SUPABASE_KEY);
 let sessionId;
 try{
  sessionId=sessionStorage.getItem('sk_site_visit_session');
  if(!sessionId){sessionId=crypto.randomUUID();sessionStorage.setItem('sk_site_visit_session',sessionId);}
 }catch(e){sessionId=crypto.randomUUID();}
 let running=false;
 async function heartbeat(){
  if(running||document.visibilityState==='prerender')return;
  running=true;
  try{
   await client.rpc('record_site_visit',{p_session_id:sessionId,p_page_path:location.pathname});
  }catch(e){}
  finally{running=false;}
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',heartbeat,{once:true});else heartbeat();
 window.addEventListener('pageshow',heartbeat);
 document.addEventListener('visibilitychange',()=>{if(document.visibilityState==='visible')heartbeat()});
 window.setInterval(heartbeat,45000);
 window.addEventListener('pagehide',()=>{try{client.removeAllChannels()}catch(e){}});
})();