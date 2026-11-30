function resetPublicSchemeForm(){
 ['schemeEditId','schemeTitle','schemeServiceFee','schemeSummary','schemeDescription','schemeBenefits','schemeEligibility','schemeDocuments','schemeSteps','schemeOfficialUrl','schemeImageUrl'].forEach(id=>document.getElementById(id).value='');
 document.getElementById('schemeCategory').value='सरकारी योजना';
 document.getElementById('schemeServiceFee').value='';
 document.getElementById('schemeSortOrder').value='0';
 document.getElementById('schemeActive').checked=true;
 document.getElementById('schemeFeatured').checked=false;
 document.getElementById('schemeFormHeading').textContent='नई योजना जोड़ें';
 document.getElementById('schemeAdminMessage').textContent='';
}
async function loadPublicSchemesAdmin(){
 const host=document.getElementById('publicSchemeAdminRows');if(!host)return;
 const {data,error}=await db.from('public_schemes').select('*').order('sort_order').order('created_at',{ascending:false});
 if(error){host.textContent='लोड नहीं हुआ: '+error.message;return;}
 window.publicSchemeCache=data||[];
 host.innerHTML=window.publicSchemeCache.map(s=>'<div class="item"><b>'+safe(s.title)+'</b> — '+(s.active?'Published':'Hidden')+(s.featured?' ⭐ SPECIAL FEATURED':' · सामान्य योजना')+'<br><small>'+safe(s.category)+' · फीस: '+safe(s.service_fee||'नहीं दी गई')+'</small><br><button data-id="'+s.id+'" onclick="editPublicScheme(this.dataset.id)">Edit</button><button class="red" data-id="'+s.id+'" onclick="deletePublicScheme(this.dataset.id)">Delete</button></div>').join('')||'अभी कोई योजना नहीं है।';
}
async function savePublicScheme(){
 const id=document.getElementById('schemeEditId').value;
 const value={
 title:document.getElementById('schemeTitle').value.trim(),
 category:document.getElementById('schemeCategory').value.trim()||'सरकारी योजना',
 service_fee:document.getElementById('schemeServiceFee').value.trim(),
 summary:document.getElementById('schemeSummary').value.trim(),
 description:document.getElementById('schemeDescription').value.trim(),
 benefits:document.getElementById('schemeBenefits').value.trim(),
 eligibility:document.getElementById('schemeEligibility').value.trim(),
 documents:document.getElementById('schemeDocuments').value.trim(),
 application_steps:document.getElementById('schemeSteps').value.trim(),
 official_url:document.getElementById('schemeOfficialUrl').value.trim()||null,
 image_url:document.getElementById('schemeImageUrl').value.trim()||null,
 sort_order:Number(document.getElementById('schemeSortOrder').value)||0,
 active:document.getElementById('schemeActive').checked,
 featured:document.getElementById('schemeFeatured').checked,
 updated_at:new Date().toISOString()
 };
 const out=document.getElementById('schemeAdminMessage');
 if(!value.title||!value.summary||!value.description){out.textContent='नाम, छोटा विवरण और पूरी जानकारी जरूरी है।';return;}
 for(const key of ['official_url','image_url'])if(value[key]&&!/^https:\/\//i.test(value[key])){out.textContent='लिंक https:// से शुरू होना चाहिए।';return;}
 if(!id&&(window.publicSchemeCache||[]).length>=9){out.textContent='अधिकतम 9 योजनाएँ जोड़ी जा सकती हैं। पहले किसी मौजूदा योजना को Edit या Delete करें।';return;}
 const result=id?await db.from('public_schemes').update(value).eq('id',id):await db.from('public_schemes').insert(value);
 if(result.error){out.textContent='Save नहीं हुआ: '+result.error.message;return;}
 out.textContent='योजना सफलतापूर्वक Save हो गई।';resetPublicSchemeForm();await loadPublicSchemesAdmin();
}
function editPublicScheme(id){
 const s=(window.publicSchemeCache||[]).find(x=>x.id===id);if(!s)return;
 const fields={schemeEditId:'id',schemeTitle:'title',schemeCategory:'category',schemeServiceFee:'service_fee',schemeSummary:'summary',schemeDescription:'description',schemeBenefits:'benefits',schemeEligibility:'eligibility',schemeDocuments:'documents',schemeSteps:'application_steps',schemeOfficialUrl:'official_url',schemeImageUrl:'image_url',schemeSortOrder:'sort_order'};
 Object.entries(fields).forEach(([field,key])=>document.getElementById(field).value=s[key]??'');
 document.getElementById('schemeActive').checked=!!s.active;
 document.getElementById('schemeFeatured').checked=!!s.featured;
 document.getElementById('schemeFormHeading').textContent='योजना Edit करें';
 document.getElementById('schemeFormHeading').scrollIntoView({behavior:'smooth',block:'center'});
}
async function deletePublicScheme(id){
 if(!confirm('क्या इस योजना को Delete करना चाहते हैं?'))return;
 const {error}=await db.from('public_schemes').delete().eq('id',id);
 if(error){msg('Delete नहीं हुआ: '+error.message);return;}
 msg('योजना Delete हो गई।');await loadPublicSchemesAdmin();
}
