(function(){
'use strict';
const BUCKET='application-document-requests';
const TYPES=['application/pdf','image/jpeg','image/png'];
const MAX=5*1024*1024;
const $=(id)=>document.getElementById(id);
function node(tag,text,className){const e=document.createElement(tag);if(text!==undefined)e.textContent=text;if(className)e.className=className;return e}
function safeName(name){return String(name||'document').replace(/[^a-zA-Z0-9._-]/g,'_').slice(-90)||'document'}
async function openFile(db,path,name){const {data,error}=await db.storage.from(BUCKET).createSignedUrl(path,180,{download:name||true});if(error)throw error;window.open(data.signedUrl,'_blank','noopener,noreferrer')}
async function render(opts){
 const {db,hostId,role,userId,applicationId,specialApplicationId,customerUserId}=opts;
 const host=$(hostId);if(!host||!db||!userId)return;
 host.textContent='दस्तावेज़ अनुरोध लोड हो रहे हैं...';
 let q=db.from('application_document_requests').select('*').order('created_at',{ascending:false}).limit(100);
 if(role==='customer')q=q.eq('customer_user_id',userId);
 else if(applicationId)q=q.eq('application_id',applicationId);
 else if(specialApplicationId)q=q.eq('special_staff_application_id',specialApplicationId);
 else {host.textContent='Application ID उपलब्ध नहीं है।';return}
 const {data,error}=await q;
 if(error){host.textContent='दस्तावेज़ अनुरोध लोड नहीं हुए: '+error.message;return}
 const requests=data||[];
 const ids=requests.map(x=>x.id);
 let uploads=[];
 if(ids.length){const result=await db.from('application_document_request_uploads').select('*').in('request_id',ids).order('created_at',{ascending:false});if(result.error){host.textContent='अपलोड रिकॉर्ड नहीं खुले: '+result.error.message;return}uploads=result.data||[]}
 host.innerHTML='';
 const heading=node('h4','📄 दस्तावेज़ की कमी / दोबारा दस्तावेज़');
 host.append(heading);
 if(role==='customer')host.append(node('p','Admin/Staff ने जो दस्तावेज़ माँगे हैं, उन्हें यहाँ PDF/JPG/PNG में दोबारा Upload करें। अधिकतम 5 MB।','small'));
 if(!requests.length)host.append(node('p',role==='customer'?'अभी कोई दस्तावेज़ दोबारा माँगा नहीं गया है।':'अभी कोई Document Request नहीं है।','small'));
 requests.forEach(r=>{
  const card=node('div',undefined,'item');
  card.append(node('strong',r.requested_document+' · '+r.status));
  card.append(node('p',(r.request_note||'कोई अतिरिक्त निर्देश नहीं')+'\n'+new Date(r.created_at).toLocaleString('hi-IN'),'small'));
  const files=uploads.filter(u=>u.request_id===r.id);
  files.forEach(f=>{
   const row=node('div',undefined,'row');
   row.append(node('span',f.file_name+' · '+new Date(f.created_at).toLocaleString('hi-IN'),'small'));
   const view=node('button','फाइल देखें','secondary');
   view.type='button';view.onclick=()=>openFile(db,f.file_path,f.file_name).catch(e=>alert('फाइल नहीं खुली: '+e.message));
   row.append(view);card.append(row);
  });
  if(role==='customer'&&['Requested','Uploaded','Rejected'].includes(r.status)){
   const input=node('input');input.type='file';input.accept='application/pdf,image/jpeg,image/png';
   const upload=node('button','दस्तावेज़ दोबारा Upload करें');upload.type='button';
   const status=node('p','', 'small');
   upload.onclick=async()=>{
    const file=input.files&&input.files[0];
    if(!file){status.textContent='पहले दस्तावेज़ चुनें।';return}
    if(!TYPES.includes(file.type)||file.size<=0||file.size>MAX){status.textContent='केवल PDF/JPG/PNG, अधिकतम 5 MB फाइल मान्य है।';return}
    upload.disabled=true;status.textContent='Upload हो रहा है...';
    const path=r.id+'/'+userId+'/'+crypto.randomUUID()+'_'+safeName(file.name);
    try{
     const up=await db.storage.from(BUCKET).upload(path,file,{contentType:file.type,upsert:false});
     if(up.error)throw up.error;
     const saved=await db.from('application_document_request_uploads').insert({request_id:r.id,uploaded_by:userId,file_name:file.name,file_path:path,mime_type:file.type,file_size:file.size});
     if(saved.error)throw saved.error;
     status.textContent='दस्तावेज़ Admin/Staff को भेज दिया गया।';await render(opts);
    }catch(e){status.textContent='Upload नहीं हुआ: '+(e.message||'फिर प्रयास करें।');upload.disabled=false}
   };
   card.append(input,upload,status);
  }
  if(role==='admin'&&['Uploaded','Rejected','Requested'].includes(r.status)){
   const actions=node('div',undefined,'row');
   if(r.status==='Uploaded'){
    const approve=node('button','Approve');approve.type='button';approve.onclick=()=>setStatus(r.id,'Approved');
    actions.append(approve);
   }
   if(r.status!=='Requested'){
    const reject=node('button','फिर से दस्तावेज़ माँगें','secondary');reject.type='button';reject.onclick=()=>setStatus(r.id,'Rejected');
    actions.append(reject);
   }
   const close=node('button','Close Request','secondary');close.type='button';close.onclick=()=>setStatus(r.id,'Closed');actions.append(close);
   card.append(actions);
  }
  host.append(card);
 });
 if(role!=='customer'&&opts.allowCreate){
  const form=node('div',undefined,'item');
  form.append(node('strong','नया दस्तावेज़ माँगें'));
  if(!customerUserId){form.append(node('p','पहले इस Application को Admin द्वारा सही Customer Account से Link करें।','small'))}
  else{
   const name=node('input');name.type='text';name.maxLength=120;name.placeholder='कौन-सा दस्तावेज़ चाहिए? (जैसे आधार कार्ड)';
   const note=node('textarea');note.maxLength=1000;note.placeholder='ग्राहक के लिए निर्देश (वैकल्पिक)';
   const send=node('button','Customer को Document Request भेजें');send.type='button';
   const msg=node('p','','small');
   send.onclick=async()=>{
    const doc=name.value.trim();if(doc.length<2){msg.textContent='दस्तावेज़ का नाम भरें।';return}
    send.disabled=true;msg.textContent='Request भेजी जा रही है...';
    const row={customer_user_id:customerUserId,requested_document:doc,request_note:note.value.trim(),requested_by:userId,requested_by_role:role};
    if(applicationId)row.application_id=applicationId;else row.special_staff_application_id=specialApplicationId;
    const result=await db.from('application_document_requests').insert(row);
    if(result.error){msg.textContent='Request नहीं भेजी गई: '+result.error.message;send.disabled=false;return}
    name.value='';note.value='';msg.textContent='Customer को Request भेज दी गई।';await render(opts);
   };
   form.append(name,note,send,msg);
  }
  host.append(form);
 }
 async function setStatus(id,status){
  if(!confirm('Document Request का Status '+status+' करना है?'))return;
  const result=await db.from('application_document_requests').update({status,updated_at:new Date().toISOString()}).eq('id',id);
  if(result.error){alert('Status update नहीं हुआ: '+result.error.message);return}
  await render(opts);
 }
}
window.SKDocumentRequests={mount:render};
})();