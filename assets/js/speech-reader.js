(function(){
 if(window.__skSpeechReaderInstalled)return;
 window.__skSpeechReaderInstalled=true;
 let activeButton=null;
 function install(){
  if(document.querySelector('[data-sk-speech-reader]'))return;
  const button=document.createElement('button');
  button.type='button';button.dataset.skSpeechReader='1';button.textContent='🔊 सुनें';
  button.setAttribute('aria-label','इस पेज की जानकारी सुनें');button.setAttribute('aria-pressed','false');
  button.style.cssText='position:fixed;left:14px;bottom:16px;z-index:10050;min-height:44px;padding:10px 15px;border:1px solid #9bcdb3;border-radius:999px;background:linear-gradient(145deg,#fff,#eaf8f0);color:#176443;font:900 13px system-ui,sans-serif;box-shadow:0 4px 0 #b6d9c3,0 8px 18px #17345a22;cursor:pointer';
  button.addEventListener('click',function(){
   if(!('speechSynthesis'in window)||!('SpeechSynthesisUtterance'in window)){alert('इस Browser में सुनने की सुविधा उपलब्ध नहीं है। Chrome में प्रयास करें।');return;}
   const synth=window.speechSynthesis;
   if(synth.speaking||synth.pending){synth.cancel();button.textContent='🔊 सुनें';button.setAttribute('aria-pressed','false');return;}
   const target=document.querySelector('[data-speech-content]')||document.querySelector('main')||document.body;
   const copy=target.cloneNode(true);
   copy.querySelectorAll('script,style,button,input,textarea,select,nav,footer,[aria-hidden="true"],[data-sk-speech-ignore]').forEach(node=>node.remove());
   const spoken=String(copy.innerText||copy.textContent||'').replace(/\s+/g,' ').trim().slice(0,4500);
   if(!spoken){alert('इस पेज पर सुनने योग्य जानकारी नहीं मिली।');return;}
   const utterance=new SpeechSynthesisUtterance(spoken);
   utterance.lang=(document.documentElement.lang||'hi').toLowerCase().startsWith('en')?'en-IN':'hi-IN';
   utterance.rate=0.92;utterance.pitch=1;
   const voice=synth.getVoices().find(v=>v.lang&&v.lang.toLowerCase().startsWith(utterance.lang.slice(0,2)));
   if(voice)utterance.voice=voice;
   const reset=()=>{button.textContent='🔊 सुनें';button.setAttribute('aria-pressed','false')};
   utterance.onend=reset;utterance.onerror=reset;
   synth.cancel();synth.speak(utterance);button.textContent='⏹ रोकें';button.setAttribute('aria-pressed','true');
  });
  document.body.append(button);activeButton=button;
 }
 if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',install,{once:true});else install();
 window.addEventListener('pagehide',function(){try{window.speechSynthesis?.cancel()}catch(e){}});
})();