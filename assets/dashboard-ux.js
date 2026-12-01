/* Adds a small, accessible menu filter without changing dashboard permissions or workflows. */
(function(){
 'use strict';
 const attached=new WeakSet();
 let searchCounter=0;
 function addFilter(nav, targetsSelector, label){
  if(!nav||attached.has(nav))return;
  attached.add(nav);
  const wrap=document.createElement('div');
  wrap.className='sk-dash-menu-search'+(nav.id==='mobileNav'?' sk-mobile-menu-search':'');
  const id='skMenuSearch'+(++searchCounter);
  const lab=document.createElement('label');lab.htmlFor=id;lab.textContent='Menu खोजें';
  const input=document.createElement('input');input.type='search';input.id=id;input.placeholder=label||'जैसे आवेदन, ग्राहक, भुगतान…';input.autocomplete='off';input.setAttribute('aria-label','Dashboard menu search');
  wrap.append(lab,input);nav.parentNode.insertBefore(wrap,nav);
  const empty=document.createElement('p');empty.className='sk-dash-menu-empty';empty.setAttribute('role','status');empty.textContent='इस नाम से कोई विकल्प नहीं मिला।';nav.parentNode.insertBefore(empty,nav.nextSibling);
  const run=()=>{const q=input.value.trim().toLocaleLowerCase('hi');let visible=0;
   [...nav.querySelectorAll(targetsSelector)].forEach(el=>{const show=!q||el.textContent.toLocaleLowerCase('hi').includes(q);el.hidden=!show;if(show)visible++});
   empty.classList.toggle('visible',!!q&&!visible);
  };
  input.addEventListener('input',run);
  input.addEventListener('search',run);
 }
 function scan(){
  addFilter(document.querySelector('.sk-admin-page .sk-app-nav'),'button,a','Dashboard का विकल्प खोजें');
  addFilter(document.querySelector('.sk-staff-page .tabs'),'.nav-group','काम, ग्राहक या Wallet खोजें');
  addFilter(document.querySelector('#sideNav'),'button','श्रम, आवेदन या रिकॉर्ड खोजें');
addFilter(document.querySelector('#mobileNav'),'button:not(.logout-nav)','मोबाइल मेनू खोजें');
  addFilter(document.querySelector('.customer-sidebar'),'button','Wallet, आवेदन, दस्तावेज़ खोजें');
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',scan,{once:true});else scan();
 // Only the Customer sidebar is created after login; observe just that page until it appears.
 if(document.getElementById('authArea')){
  const observer=new MutationObserver(()=>{
   scan();
   const sidebar=document.querySelector('.customer-sidebar');
   if(sidebar&&attached.has(sidebar))observer.disconnect();
  });
  observer.observe(document.getElementById('dashboard'),{childList:true,subtree:true});
 }
})();