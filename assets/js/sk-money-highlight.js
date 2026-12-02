(function(){
'use strict';
if(window.__skMoneyHighlightLoaded)return;window.__skMoneyHighlightLoaded=true;
const style=document.createElement('style');style.textContent='.sk-money-highlight{color:#c62828!important;font-weight:1000!important;}';document.head.appendChild(style);
const money=/(?:₹\\s*|Rs\\.?\\s*|INR\\s*)(?:\\d[\\d,]*(?:\\.\\d+)?)/gi;
function formatTextNode(node){
 if(!node||node.nodeType!==Node.TEXT_NODE||!node.nodeValue)return;
 money.lastIndex=0;if(!money.test(node.nodeValue))return;money.lastIndex=0;
 const value=node.nodeValue,frag=document.createDocumentFragment();let last=0,m;
 while((m=money.exec(value))){if(m.index>last)frag.appendChild(document.createTextNode(value.slice(last,m.index)));const strong=document.createElement('strong');strong.className='sk-money-highlight';strong.textContent=m[0];frag.appendChild(strong);last=m.index+m[0].length;}
 if(last<value.length)frag.appendChild(document.createTextNode(value.slice(last)));
 node.parentNode.replaceChild(frag,node);
}
function scan(root){
 if(!root)return;if(root.nodeType===Node.TEXT_NODE){formatTextNode(root);return;}
 if(root.nodeType!==Node.ELEMENT_NODE&&root.nodeType!==Node.DOCUMENT_NODE)return;
 if(root.nodeType===Node.ELEMENT_NODE&&(root.matches('script,style,textarea,input,option,code,pre')||root.classList.contains('sk-money-highlight')))return;
 const w=document.createTreeWalker(root,NodeFilter.SHOW_TEXT),a=[];while(w.nextNode())a.push(w.currentNode);a.forEach(formatTextNode);
}
const start=()=>scan(document.body);if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',start,{once:true});else start();
new MutationObserver(records=>records.forEach(r=>r.addedNodes.forEach(scan))).observe(document.documentElement,{childList:true,subtree:true});
})();