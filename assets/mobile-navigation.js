/* Compact mobile menu controller for dashboards. Desktop navigation remains unchanged. */
(function(){
 'use strict';
 const configs=[
  {selector:'.sk-admin-page .sk-app-nav',label:'☰ Control Center Menu'},
  {selector:'.sk-staff-page .tabs',label:'☰ Team Workspace Menu'},
  {selector:'.customer-sidebar',label:'☰ Customer Menu'}
 ];
 const wired=new WeakSet();
 function attach(nav,label){
  if(!nav||wired.has(nav))return;wired.add(nav);
  const btn=document.createElement('button');btn.type='button';btn.className='sk-mobile-nav-toggle';btn.innerHTML='<span>'+label+'</span><span aria-hidden="true">⌄</span>';btn.setAttribute('aria-expanded','false');
  nav.parentNode.insertBefore(btn,nav);
  const close=()=>{nav.classList.remove('sk-menu-expanded');btn.setAttribute('aria-expanded','false');btn.lastElementChild.textContent='⌄';};
  btn.addEventListener('click',()=>{const open=!nav.classList.contains('sk-menu-expanded');nav.classList.toggle('sk-menu-expanded',open);btn.setAttribute('aria-expanded',String(open));btn.lastElementChild.textContent=open?'⌃':'⌄';});
  nav.addEventListener('click',e=>{if(e.target.closest('button,a'))close();});
 }
 function scan(){configs.forEach(c=>attach(document.querySelector(c.selector),c.label));}
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',scan,{once:true});else scan();
 const dashboard=document.getElementById('dashboard');
 if(dashboard){new MutationObserver(scan).observe(dashboard,{childList:true,subtree:true});}
})();
