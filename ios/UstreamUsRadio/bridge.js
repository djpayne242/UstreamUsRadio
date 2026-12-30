(function(){
 if(window.__usrNativeBridge)return;
 window.__usrNativeBridge=true;
 var state='idle', title='UstreamUsRadio';
 function playerButton(){return document.querySelector('#usrp .usrp__play')||document.querySelector('#usrp [aria-label="Play"]')}
 function icon(active){return active?'<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true" fill="currentColor"><path d="M6 5h4v14H6zm8 0h4v14h-4z"/></svg>':'<svg viewBox="0 0 24 24" width="24" height="24" aria-hidden="true" fill="currentColor"><path d="M8 5v14l11-7z"/></svg>'}
 window.__usrNativeState=function(value){
   state=value;var b=playerButton();if(!b)return;
   var active=state==='playing'||state==='connecting';
   b.innerHTML=icon(active);b.setAttribute('aria-label',active?'Stop live stream':'Play live stream');b.setAttribute('aria-pressed',String(active));
   b.title=state==='connecting'?'Connecting…':state==='error'?'Connection failed — tap to retry':active?'Stop live stream':'Play live stream';
   var p=document.getElementById('usrp');if(p){p.dataset.nativePlayback=state;var n=p.querySelector('.usrp__native-status');if(!n){n=document.createElement('span');n.className='usrp__native-status';n.style.cssText='font-size:10px;color:#ff8b9c;white-space:nowrap;flex-shrink:0';var bar=p.querySelector('.usrp__bar');if(bar)bar.appendChild(n)}if(n)n.textContent=state==='connecting'?'Connecting…':state==='error'?'Retry':state==='playing'?'LIVE':''}
 };
 document.addEventListener('click',function(e){
   var b=playerButton();if(!b||!b.contains(e.target))return;
   e.preventDefault();e.stopImmediatePropagation();
   if(window.webkit&&window.webkit.messageHandlers&&window.webkit.messageHandlers.usrRadio){window.webkit.messageHandlers.usrRadio.postMessage('toggle')}
   else{location.href='usrnative://toggle'}
 },true);
 window.__usrNativeState(state);
})();
