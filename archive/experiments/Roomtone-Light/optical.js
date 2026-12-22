'use strict';
const $=id=>document.getElementById(id);
const enc=new TextEncoder(),dec=new TextDecoder('utf-8',{fatal:true});
const pack=bytes=>btoa(String.fromCharCode(...bytes)).replaceAll('+','-').replaceAll('/','_').replace(/=+$/,'');
function unpack(s){
 if(!/^[A-Za-z0-9_-]+$/.test(s)||s.length>1200)throw Error('format');
 const b=Uint8Array.from(atob(s.replaceAll('-','+').replaceAll('_','/')),c=>c.charCodeAt(0));
 if(pack(b)!==s)throw Error('format');
 return b;
}
const clean=s=>s.normalize('NFC').replace(/[\s\p{Z}]+/gu,' ').replace(/[\p{Cc}\p{Cs}\u202a-\u202e\u2066-\u2069\ufeff]/gu,'').trim();
const length=s=>enc.encode(s).length;
const nameOK=s=>s===clean(s)&&[...s].length<=24&&length(s)<=64&&/[\p{L}\p{N}]/u.test(s)&&!/\p{Cf}/u.test(s);
const valid=s=>s===clean(s)&&length(s)<=512&&/[^\s\p{Cf}]/u.test(s);
function lifetime(s,fixed){
 if(fixed)return 45;
 const east=(s.match(/[\u3040-\u30ff\u3400-\u9fff\uac00-\ud7af\u{20000}-\u{323af}]/gu)||[]).length;
 const n=Math.max(s.split(' ').length,Math.ceil([...s].length/6),Math.ceil(east/2));
 return Math.max(15,Math.min(45,5+Math.ceil(n/2)));
}
const capable=()=>window.isSecureContext&&!!globalThis.crypto?.subtle&&!!navigator.mediaDevices?.getUserMedia;
let session=null,stage='setup',fixed=false,generation=0,scan=null,lines=[],present=null,opening=false;
const panels=['setup','shown','scanner','verify','chat'];
const say=s=>$('status').textContent=s;
function view(id){
 stage=id;
 for(const key of panels)$(key).hidden=key!==id;
 $('startTag').hidden=id!=='setup';$('end').hidden=id==='setup';
 $('help').hidden=id!=='setup'&&id!=='chat';$('help').open=false;
 if(id!=='shown'){$('qr').width=1;$('qr').height=1;present=null;}
 say('');
}
function pace(f){
 fixed=f;
 $('auto').setAttribute('aria-pressed',String(!f));$('fixed').setAttribute('aria-pressed',String(f));
}
function stop(){
 const s=scan;scan=null;
 if(s){
  clearTimeout(s.timeout);clearTimeout(s.frame);
  s.stream?.getTracks().forEach(t=>t.stop());
  s.canvas.width=1;s.canvas.height=1;
 }
 $('camera').srcObject=null;
}
function reset(text=''){
 generation++;stop();
 if(session){session.keys=null;session.key=null;session=null;}
 for(const line of lines)line.text='';
 lines=[];opening=false;present=null;
 for(const id of ['peerName','check','number','with','log','count','qrTitle','qrText','time','status'])$(id).textContent='';
 $('name').value='';$('draft').value='';$('offer').disabled=$('join').disabled=false;
 pace(false);view('setup');
 $('warning').textContent=capable()?'':'This browser needs camera access and Web Crypto. Use a secure browser page on both phones.';
 say(text);
}
function showQR(value,title,subtitle,action,expires){
 const q=qrcode(0,'M');q.addData(value);q.make();
 const c=$('qr'),w=q.getModuleCount(),g=c.getContext('2d');
 c.width=c.height=(w+8)*9;g.fillStyle='#fff';g.fillRect(0,0,c.width,c.height);
 g.fillStyle='#000';
 for(let i=0;i<w;i++)for(let j=0;j<w;j++)if(q.isDark(i,j))g.fillRect((j+4)*9,(i+4)*9,9,9);
 $('qrTitle').textContent=title;$('qrText').textContent=subtitle;
 $('next').textContent=action;
 present={expires};
 view('shown');tick();
}
function invitation(){
 const s=session;
 if(!s.host)showQR(s.hello,'Your reply code','Let the first phone scan this code.','Compare digits',s.deadline);
 else showQR(s.hello,'Your first code','Ask your partner to scan this code.','Scan reply code',s.deadline);
}
async function start(isHost){
 const user=clean($('name').value);
 if(opening)return;
 if(!capable()){say('This page needs a secure browser with a camera. See instructions below.');return;}
 if(!nameOK(user)){say('Choose a name with a letter or number, up to 24 characters and 64 UTF-8 bytes.');return;}
 opening=true;$('offer').disabled=$('join').disabled=true;
 const gen=++generation;
 try{
  const keys=await crypto.subtle.generateKey({name:'ECDH',namedCurve:'P-256'},false,['deriveBits']);
  const pub=new Uint8Array(await crypto.subtle.exportKey('raw',keys.publicKey));
  if(generation!==gen)return;
  const hello='RL1.'+(isHost?'A':'B')+(fixed?'1':'0')+'.'+pack(pub)+'.'+pack(enc.encode(user));
  session={host:isHost,me:user,hello,keys,fixed,confirmed:false,deadline:Date.now()+90000,tx:0,rx:0};
  $('name').value='';
  if(isHost)invitation();else await beginScan('invite');
 }catch{if(generation===gen)reset('Could not start. Use a recent browser with Web Crypto enabled.');}
 finally{if(generation===gen)opening=false;}
}
async function connect(text,s){
 const m=/^RL1\.([AB])([01])\.([A-Za-z0-9_-]{87})\.([A-Za-z0-9_-]{1,86})$/.exec(text);
 if(!m||m[1]!== (s.host?'B':'A'))throw Error('pairing');
 const peer=dec.decode(unpack(m[4]));if(!nameOK(peer))throw Error('name');
 const remote=await crypto.subtle.importKey('raw',unpack(m[3]),{name:'ECDH',namedCurve:'P-256'},false,[]);
 const transcript=enc.encode(s.host?s.hello+'|'+text:text+'|'+s.hello);
 const digest=await crypto.subtle.digest('SHA-256',transcript);
 const bits=await crypto.subtle.deriveBits({name:'ECDH',public:remote},s.keys.privateKey,256);
 const material=await crypto.subtle.importKey('raw',bits,'HKDF',false,['deriveKey','deriveBits']);
 new Uint8Array(bits).fill(0);
 const params={name:'HKDF',hash:'SHA-256',salt:digest};
 const key=await crypto.subtle.deriveKey({...params,info:enc.encode('Roomtone Light / messages / v1')},material,{name:'AES-GCM',length:256},false,['encrypt','decrypt']);
 const check=await crypto.subtle.deriveBits({...params,info:enc.encode('Roomtone Light / compare / v1')},material,32);
 const digits=(new DataView(check).getUint32(0)%1000000).toString().padStart(6,'0');
 if(s!==session)return;
 s.number=digits.slice(0,3)+' '+digits.slice(3);s.key=key;s.keys=null;s.other=peer;s.fixed=s.fixed||m[2]==='1';
 if(s.host)verify();else invitation();
}
function verify(){
 $('peerName').textContent=session.other;$('number').textContent=session.number;
 $('check').textContent='You appear as '+session.me+'. Messages last '+(session.fixed?'45 seconds.':'15–45 seconds.');
 view('verify');
}
function accept(){
 if(stage!=='verify'||!session?.key||!session.other)return;
 if(Date.now()>=session.deadline){reset('Pairing expired.');return;}
 session.confirmed=true;session.hello=session.number='';
 $('with').textContent=session.other;
 $('timing').textContent=session.fixed?'45 seconds':'15–45 seconds';
 view('chat');paint();
}
function controls(){
 if(!session?.confirmed)return;
 const text=clean($('draft').value),n=length(text);
 const busy=session.busy||lines.filter(x=>x.mine).length>=8;
 $('send').disabled=!!busy||!valid(text);
 for(const id of ['yes','no','wait','dot'])$(id).disabled=!!busy;
 $('receive').disabled=!!session.busy;
 $('count').classList.toggle('problem',n>512);
 $('count').textContent=busy?'Wait for a code to clear.':n>512?'Shorten by '+(n-512)+' bytes.':n?n+' / 512 bytes  ·  '+lifetime(text,session.fixed)+' sec':'Messages vanish from both screens.';
}
async function send(text,typed){
 const s=session;
 if(!s?.confirmed||stage!=='chat'||s.busy||!valid(text)||lines.filter(l=>l.mine).length>=8)return;
 s.busy=true;controls();
 try{
  const now=Date.now(),expires=now+lifetime(text,s.fixed)*1000;
  const data=enc.encode(text),frame=new Uint8Array(13+data.length),v=new DataView(frame.buffer);
  v.setUint8(0,s.host?1:2);v.setUint32(1,++s.tx);v.setFloat64(5,now);frame.set(data,13);
  const iv=crypto.getRandomValues(new Uint8Array(12));
  const cipher=await crypto.subtle.encrypt({name:'AES-GCM',iv},s.key,frame);
  frame.fill(0);data.fill(0);
  if(s!==session)return;
  if(typed)$('draft').value='';
  lines.push({mine:true,text,expires,until:performance.now()+Math.max(0,expires-Date.now())});
  showQR('RM1.'+pack(iv)+'.'+pack(new Uint8Array(cipher)),'Show this to your partner','They tap Scan a message.','Hide code',expires);
 }catch{if(s===session)say('Could not make a code. Try again with shorter text.');}
 finally{if(s===session){s.busy=false;controls();}}
}
async function readMessage(raw,s){
 const m=/^RM1\.([A-Za-z0-9_-]{16})\.([A-Za-z0-9_-]{40,722})$/.exec(raw);
 if(!m||!s.confirmed)throw Error('message');
 const frame=await crypto.subtle.decrypt({name:'AES-GCM',iv:unpack(m[1])},s.key,unpack(m[2]));
 if(s!==session)return;
 const v=new DataView(frame);
 const who=v.getUint8(0),seq=v.getUint32(1),sent=v.getFloat64(5),msg=dec.decode(new Uint8Array(frame,13));
 new Uint8Array(frame).fill(0);
 if(who!==(s.host?2:1)||!valid(msg)||!Number.isSafeInteger(sent))throw Error('message');
 if(seq<=s.rx)throw Error('Already scanned or older than the latest message.');
 const now=Date.now(),span=lifetime(msg,s.fixed)*1000;
 if(sent>now+3000 || sent+span<=now)throw Error('Code expired or clocks disagree. Ask for a fresh message.');
 const expires=Math.min(sent+span,now+span);
 s.rx=seq;lines.push({mine:false,text:msg,expires,until:performance.now()+expires-now});
 view('chat');paint();
}
function paint(){
 const log=$('log');log.replaceChildren();
 if(lines.length===0){
  const p=document.createElement('p');p.textContent='Choose a meaning for ● together. You can send a dot with one tap.';log.append(p);
 }
 for(const l of lines){
  const row=document.createElement('div');row.className='bubble'+(l.mine?' mine':'');
  const body=document.createElement('div');body.dir='auto';body.textContent=l.text;
  const meta=document.createElement('div');meta.className='meta';
  row.append(body,meta);log.append(row);l.clock=meta;
 }
 clocks();log.scrollTop=log.scrollHeight;controls();
}
function clocks(){
 for(const l of lines){
  const left=Math.ceil(Math.min(l.expires-Date.now(),l.until-performance.now())/1000);
  const caption=(l.mine?'You':session.other)+' · '+Math.max(0,left)+'s';
  if(l.clock&&l.clock.textContent!==caption)l.clock.textContent=caption;
 }
}
function tick(){
 if(!session)return;
 const now=Date.now();
 if(!session.confirmed&&now>=session.deadline){reset('Pairing expired. Start again.');return;}
 const old=lines.length;
 lines=lines.filter(l=>{
  if(l.expires>now&&l.until>performance.now())return true;
  if(l.clock)l.clock.parentElement.replaceChildren();l.text='';return false;
 });
 if(stage==='shown'&&present){
  const left=Math.ceil((present.expires-now)/1000);
  if(left<=0||session.confirmed&&old!==lines.length&&!lines.some(l=>l.mine&&l.expires===present.expires)){
   view('chat');paint();say('Code cleared.');return;
  }
  const msg=left+' seconds left';if($('time').textContent!==msg)$('time').textContent=msg;
 }
 if(stage==='chat'){if(old!==lines.length)paint();else clocks();}
}
function finishScan(p,msg){
 stop();
 if(p==='message'){view('chat');paint();say(msg);}
 else if(p==='reply'){invitation();say(msg);}
 else reset(msg);
}
async function beginScan(purpose){
 if(scan||!session)return;
 const s=session,job=scan={purpose,canvas:document.createElement('canvas')};
 const camera=$('camera');
 view('scanner');
 $('scanTitle').textContent=purpose==='message'?'Scan a message':purpose==='reply'?'Scan reply code':'Scan first code';
 const stopAfter=()=>{if(scan===job)finishScan(purpose,'Camera stopped. Try again when ready.');};
 job.timeout=setTimeout(stopAfter,25000);
 try{
  const stream=await navigator.mediaDevices.getUserMedia({video:{facingMode:{ideal:'environment'},width:{ideal:1280},height:{ideal:960}},audio:false});
  if(scan!==job||session!==s){stream.getTracks().forEach(t=>t.stop());return;}
  job.stream=stream;camera.srcObject=stream;await camera.play();
  if(scan!==job)return;
  const c=job.canvas,g=c.getContext('2d',{willReadFrequently:true});
  function frame(){
   if(scan!==job)return;
   if(camera.readyState>=2&&camera.videoWidth>0){
    const side=Math.min(camera.videoWidth,camera.videoHeight),w=Math.min(side,960);
    if(c.width!==w){c.width=c.height=w;}
    g.drawImage(camera,(camera.videoWidth-side)/2,(camera.videoHeight-side)/2,side,side,0,0,w,w);
    const pix=g.getImageData(0,0,w,w);
    const result=jsQR(pix.data,w,w,{inversionAttempts:'dontInvert'});
    pix.data.fill(0);g.clearRect(0,0,w,w);
    if(result?.data?.startsWith(purpose==='message'?'RM1.':'RL1.')){
     stop();
     const action=purpose==='message'?readMessage(result.data,s):connect(result.data,s);
     action.catch(e=>{
      if(s!==session)return;
      const reason=e.message?.startsWith('Already')||e.message?.startsWith('Code expired')?e.message:'This code does not match the current step or session.';
      finishScan(purpose,reason);
     });
     return;
    }
   }
   job.frame=setTimeout(()=>{try{frame();}catch{stopAfter();}},130);
  }
  frame();
 }catch{if(scan===job)finishScan(purpose,'Camera unavailable. Allow camera access and use a secure page.');}
}
$('offer').onclick=()=>start(true);$('join').onclick=()=>start(false);
$('auto').onclick=()=>pace(false);$('fixed').onclick=()=>pace(true);
$('end').onclick=()=>reset('Session cleared.');
$('next').onclick=()=>{
 if(!session)return;
 if(session.confirmed){view('chat');paint();}
 else if(session.host)beginScan('reply');else verify();
};
$('cancel').onclick=()=>{if(scan)finishScan(scan.purpose,'Scan canceled.');};
$('accept').onclick=accept;$('receive').onclick=()=>beginScan('message');
for(const [id,txt] of [['yes','Yes'],['no','No'],['wait','Wait'],['dot','●']])$(id).onclick=()=>send(txt,false);
$('draft').oninput=controls;
$('draft').addEventListener('beforeinput',e=>{if(['historyUndo','historyRedo'].includes(e.inputType))e.preventDefault();});
$('send').onclick=()=>send(clean($('draft').value),true);
$('draft').onkeydown=e=>{if(e.key==='Enter'&&!e.isComposing){e.preventDefault();$('send').click();}};
window.addEventListener('pagehide',()=>reset());
window.addEventListener('pageshow',e=>{if(e.persisted)reset();});
document.addEventListener('visibilitychange',()=>{if(document.hidden)reset('Cleared when you left this page.');});
setInterval(tick,150);reset();
