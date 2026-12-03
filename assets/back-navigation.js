/* Mobile back navigation: keep dashboard subviews in browser history. */
(function(){
 'use strict';
 const page=location.pathname.split('/').pop()||'index.html';
 const defaults={
  'admin.html':{kind:'admin',id:'dashboard'},
  'staff-dashboard.html':{kind:'staff',id:'applications'},
  'special-staff-dashboard.html':{kind:'special',id:'home'},
  'customer-account.html':{kind:'customer',id:'home'}
 };
 const base=defaults[page]; if(!base)return;
 const key='skInternalView';
 const authKey='skCustomerAuthenticatedEntry';
 function stateFor(view){return Object.assign({},history.state||{},{[key]:view})}
 if(!history.state||!history.state[key])history.replaceState(stateFor(base),'',location.href);
 let replaying=false;
 let activeView=base;
 function keyboardIsOpen(){
  const el=document.activeElement;
  const editable=!!el && (el.matches('input,textarea,select,[contenteditable="true"]'));
  const vv=window.visualViewport;
  const viewportShrunk=!!vv && (window.innerHeight-vv.height)>120;
  return viewportShrunk || (editable && (!vv || (window.innerHeight-vv.height)>80));
 }
 function viewFromClick(target){
  if(base.kind==='admin'){
   const b=target.closest('button[onclick*="showSection("]');if(!b)return null;
   const m=(b.getAttribute('onclick')||'').match(/showSection\(\s*['"]([^'"]+)['"]/);return m?{kind:'admin',id:m[1]}:null;
  }
  if(base.kind==='staff'){
   const b=target.closest('button[onclick*="showTab("]');if(!b)return null;
   const m=(b.getAttribute('onclick')||'').match(/showTab\(\s*['"]([^'"]+)['"]/);return m?{kind:'staff',id:m[1]}:null;
  }
  if(base.kind==='special'){
   const b=target.closest('[data-nav],[data-dashboard-view],[data-shram-list]');if(!b)return null;
   if(b.dataset.nav)return {kind:'special',id:b.dataset.nav};
   if(b.dataset.dashboardView)return {kind:'special',id:b.dataset.dashboardView};
   if(b.dataset.shramList)return {kind:'specialList',id:b.dataset.shramList};
  }
  if(base.kind==='customer'){
   const b=target.closest('[data-customer-page]');if(b)return {kind:'customer',id:b.dataset.customerPage};
  }
  return null;
 }
 document.addEventListener('click',function(e){
  if(replaying)return;
  const view=viewFromClick(e.target);if(!view)return;
  const current=history.state&&history.state[key];
  if(current&&current.kind===view.kind&&current.id===view.id)return;
  try{history.pushState(stateFor(view),'',location.href);activeView=view}catch(_){}
 },true);
 function restore(view){
  replaying=true;
  try{
   if(view.kind==='admin'&&typeof window.showSection==='function'){
    const b=[...document.querySelectorAll('button[onclick*="showSection("]')].find(x=>(x.getAttribute('onclick')||'').includes("'"+view.id+"'")||(x.getAttribute('onclick')||'').includes('"'+view.id+'"'));
    if(b)b.click();else window.showSection(view.id,null);
   }else if(view.kind==='staff'&&typeof window.showTab==='function'){
    const b=[...document.querySelectorAll('button[onclick*="showTab("]')].find(x=>(x.getAttribute('onclick')||'').includes("'"+view.id+"'")||(x.getAttribute('onclick')||'').includes('"'+view.id+'"'));
    window.showTab(view.id,b||null);
   }else if(view.kind==='special'&&typeof window.navigate==='function'){
    window.navigate(view.id);
   }else if(view.kind==='specialList'&&typeof window.openShramList==='function'){
    window.openShramList(view.id);
   }else if(view.kind==='customer'){
    const pages=window.customerPages;
    if(pages&&pages[view.id]){
     Object.entries(pages).forEach(([k,p])=>p.classList.toggle('active',k===view.id));
     document.querySelectorAll('[data-customer-page]').forEach(b=>b.classList.toggle('active',b.dataset.customerPage===view.id));
    }else{
     const buttons=[...document.querySelectorAll('[data-customer-page]')];
     const b=buttons.find(x=>x.dataset.customerPage===view.id);if(b)b.click();
    }
   }
  }finally{replaying=false}
 }
 function addCustomerAuthenticatedEntry(){
  if(base.kind!=='customer'||history.state&&history.state[authKey])return;
  try{history.pushState(Object.assign({},history.state||{},{[key]:activeView,[authKey]:true}),'',location.href)}catch(_){}
 }
 if(base.kind==='customer'){
  document.addEventListener('sk:customer-authenticated',addCustomerAuthenticatedEntry);
  const dashboard=document.getElementById('dashboard');
  if(dashboard&&!dashboard.classList.contains('hidden'))addCustomerAuthenticatedEntry();
 }
 window.addEventListener('popstate',function(e){
  if(keyboardIsOpen()){
   try{history.pushState(stateFor(activeView),'',location.href)}catch(_){}
   const el=document.activeElement;
   if(el && typeof el.blur==='function') el.blur();
   return;
  }
  const view=e.state&&e.state[key];
  if(view){activeView=view;restore(view)}
 });
})();