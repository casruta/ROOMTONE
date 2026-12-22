'use strict';
const $=id=>document.getElementById(id);
const show=(id,v)=>{const e=$(id);if(e&&e.textContent!==String(v))e.textContent=v};
const clock=()=>performance.now();
const words=['Here','Yes','No','Wait'],alphabet=Array.from('ABCDEFGHIJKLMNOPQRSTUVWXYZ');
const morse=['.-','-...','-.-.','-..','.','..-.','--.','....','..','.---','-.-','.-..','--','-.','---','.--.','--.-','.-.','...','-','..-','...-','.--','-..-','-.--','--..'];
const pairs=['000','011','110','101'];
function checked(i){
 const b=i.toString(2).padStart(5,'0').split('').map(Number);
 return b.join('')+(b[1]^b[3])+(b[0]^b[2]^b[4]);
}
function schedule(mode,i){
 const bits=mode==='Words'?pairs[i]:mode==='Checked'?checked(i):'';
 const lengths=bits?Array.from(bits,(x,k)=>k%2?(x==='1'?4700:2500):(x==='1'?5100:2100))
   :Array.from(mode==='Count'?'.'.repeat(i+2):morse[i],x=>x==='.'?1500:4500).flatMap(n=>[n,3000]).slice(0,-1);
 let end=0;const windows=[];
 lengths.forEach((n,i)=>{if(!(i%2))windows.push({a:end,b:end+n});end+=n});
 return {windows,total:end+8000};
}
function decode(mode,groups){
 if(mode==='Count')return alphabet[groups.length-2];
 if(mode==='Morse')return alphabet[morse.indexOf(groups.map(g=>g.b-g.a>=3000?'-':'.').join(''))];
 if(groups.length!==(mode==='Words'?2:4))return;
 let bits='';
 function bit(span,a,b){return Math.abs(span-a)<=1000?'0':Math.abs(span-b)<=1000?'1':'?'}
 groups.forEach((g,i)=>{
  if(i)bits+=bit(g.a-groups[i-1].b,3000,5500);
  bits+=bit(g.b-g.a,1500,4500);
 });
 if(mode==='Words')return words[pairs.indexOf(bits)];
 if(bits.includes('?'))return;
 const n=parseInt(bits.slice(0,5),2);
 if(checked(n)===bits)return alphabet[n];
}
let auto=null,manual=[],activePage='notes',lastResult=null;
const empty=()=>({on:0,until:0,groups:[],reading:'',expires:0});
function clearSignals(){
 auto=null;lastResult=null;manual=[empty(),empty()];
 for(let i=0;i<2;i++){
  $('manual'+i).classList.remove('active');
  $('phone'+i).classList.remove('present');
  show('manual'+i,'Announce');show('signal'+i,'Listening');show('result'+i,'No pattern yet');show('sending'+i,'Quiet');
  $('result'+i).classList.remove('decoded');
 }
 for(const id of ['manual0','manual1','launch','speed','method','symbol','drop'])$(id).disabled=false;
 preview();
}
function rebuild(){
 const list=$('method').value==='Words'?words:alphabet;
 $('symbol').replaceChildren(...list.map((v,i)=>new Option(v,i)));
 $('symbol').selectedIndex=$('method').value==='Count'?1:0;
 clearSignals();
}
function plan(){return schedule($('method').value,Number($('symbol').value))}
function draw(id,bursts,total,position=null){
 const track=$(id);track.replaceChildren();
 for(const g of bursts){
  const block=document.createElement('span');block.style.left=g.a/total*100+'%';
  block.style.width=(g.b-g.a)/total*100+'%';track.append(block);
 }
 if(position!==null){
  const head=document.createElement('i');head.style.left=Math.min(99.75,position/total*100)+'%';track.append(head);
 }
}
function preview(){
 const {windows,total}=plan(),n=windows.length,symbol=$('symbol').selectedOptions[0].text;
 show('launch','Send '+symbol);
 show('explain','Phone 1 sends '+symbol+' to phone 2 in '+n+' burst'+(n===1?'':'s')+'. The last eight seconds are quiet.');
 show('trial',(total/1000).toFixed(1)+' s on a phone');
 draw('sent',windows,total);draw('seen',[],total)
}
$('method').onchange=rebuild;
$('symbol').onchange=$('drop').onchange=$('speed').onchange=clearSignals;
$('reset').onclick=()=>{$('method').value='Count';$('speed').value='4';$('drop').checked=false;rebuild()};
function observe(list,at){
 const last=list.at(-1);
 if(!last||at-last.b>=2000)list.push({a:at,b:at});else last.b=at;
}
for(let i=0;i<2;i++)$('manual'+i).onclick=()=>{
 if(auto)return;
 if(lastResult)clearSignals();
 const s=manual[i],now=clock();
 if(s.until>now)s.until=0;
 else{
  s.on=now;s.until=now+6000;s.reading='';s.expires=0;
  observe(s.groups,now);
 }
 renderSignals();
};
$('launch').onclick=()=>{
 clearSignals();
 auto={...plan(),start:clock(),scale:Number($('speed').value),lost:$('drop').checked,mode:$('method').value};
 for(const id of ['manual0','manual1','launch','method','symbol','drop','speed'])$(id).disabled=true;
 renderSignals();
};
function renderSignals(){
 if(activePage!=='signals')return;
 const now=clock();
 if(auto){
  const {windows,start,scale,total,lost,mode}=auto;
  const at=Math.min(total,Math.max(0,now-start)*scale);
  const on=windows.findIndex(g=>g.a<=at&&at<g.b),groups=[];
  windows.forEach((g,i)=>{
    if(g.a>at||(lost&&i===windows.length-1))return;
    groups.push({a:g.a,b:Math.min(g.b-100,g.a+100*Math.floor((at-g.a)/100))});
  });
  const recent=groups.length&&at-groups.at(-1).b<2000;
  $('phone1').classList.toggle('present',Boolean(recent));
  show('signal1',recent?'Signal seen':groups.length?'Quiet so far':'Listening');
  show('sending0',on>=0?'Burst '+(on+1)+' of '+windows.length:'Quiet');
  show('result1',groups.length+' observed');
  show('result0','Sending automatically');
  show('trial',Math.ceil((total-at)/1000)+' s remaining · '+scale+'×');
  draw('sent',windows,total,at);draw('seen',groups,total,at);
  if(at===total){
    const decoded=decode(mode,groups);
    show('result1',groups.length?(decoded?'Read '+decoded:'Code didn’t fit')+' · '+groups.length+' observed':'No signal detected');
    $('result1').classList.add('decoded');
    show('result0','No receipt in Presence');
    show('signal1','Listening');show('trial','Finished · '+(total/1000).toFixed(1)+' s on a phone');
    auto=null;lastResult=now+15000;
    for(const id of ['manual0','manual1','launch','method','symbol','drop','speed'])$(id).disabled=false;
  }
  return;
 }
 if(lastResult){if(now>=lastResult)clearSignals();return}
 for(let i=0;i<2;i++){
  const s=manual[i],j=1-i,sending=now<s.until;
  if(sending)observe(s.groups,now);
  const last=s.groups.at(-1),seen=last&&now-last.b<2000;
  if(last&&now-last.b>=8000){
   const value=decode($('method').value,s.groups);
   s.reading=value?'Read '+value:'Code didn’t fit';s.expires=now+15000;s.groups=[];
  }
  if(s.reading&&now>=s.expires)s.reading='';
  $('phone'+j).classList.toggle('present',!!seen);
  $('manual'+i).classList.toggle('active',sending);
  show('manual'+i,sending?'Go quiet':'Announce');
  show('sending'+i,sending?'On · '+Math.ceil((s.until-now)/1000)+' s':'Quiet');
  show('signal'+j,seen?'Signal seen':s.groups.length?'Quiet so far':'Listening');
  show('result'+j,s.groups.length?s.groups.length+' observed · '+$('method').value:s.reading||'No pattern yet');
 }
}
rebuild();setInterval(renderSignals,70);

// Independent Web Crypto implementations of the two participants. Nothing
// crosses a network interface and no Bluetooth capability is requested.
let people=[],peers=[],entries=[],trialId=0,started=0,verified=false,seconds=15;
function selectTimer(value){
 seconds=value;
 $('short').setAttribute('aria-pressed',value===15);
 $('long').setAttribute('aria-pressed',value===35);
}
$('short').onclick=()=>selectTimer(15);
$('long').onclick=()=>selectTimer(35);
function stopNotes(reason=''){
 ++trialId;
 for(const p of peers)p.end();
 people=[];peers=[];entries=[];started=0;verified=false;selectTimer(15);
 $('short').disabled=$('long').disabled=false;
 $('chat').replaceChildren();$('chat').hidden=true;$('verify').hidden=false;
 $('notes').classList.remove('in-room');
 for(const id of ['name0','name1','digits0','digits1','time','state'])show(id,'');
 for(const id of ['host','guest','room'])$(id).value='';
 for(const id of ['confirm0','confirm1']){$(id).disabled=false;show(id,'The numbers match')}
 $('setup').hidden=false;$('meeting').hidden=true;$('meet').disabled=false;show('joinError',reason);
}
function active(id){return id===trialId&&activePage==='notes'}
function validName(text){return text.length>0&&text.length<=24&&/[\p{L}\p{Nd}]/u.test(text)&&!/[\p{Cc}\p{Cf}]/u.test(text)}
$('meet').onclick=async()=>{
 const a=Wire.clean($('host').value),b=Wire.clean($('guest').value),code=$('room').value;
 if(!validName(a)||!validName(b)||a.toLowerCase()===b.toLowerCase()){
  show('joinError','Choose two different names containing a letter or number.');return;
 }
 if(!/^[0-9]{6}$/.test(code)){show('joinError','Enter six digits.');return}
 if(!globalThis.crypto?.subtle){show('joinError','Open in a browser with Web Crypto support to try Notes.');return}
 const id=++trialId;$('meet').disabled=$('short').disabled=$('long').disabled=true;
 try{
  const pair=await Promise.all([Wire.create(code,a,b,seconds),Wire.create(code,b,a,35)]);
  if(!pair.every((p,i)=>p.hold(pair[1-i].commitment)))throw Error();
  const check=await Promise.all(pair.map((p,i)=>p.meet(pair[1-i].reveal())));
  if(!active(id)){pair.forEach(p=>p.end());return}
  if(check[0]!==check[1]||!pair.every(p=>p.seconds===seconds))throw Error();
  peers=pair;people=[a,b];started=clock();
  entries=[0,1].map(()=>({sent:0,confirmed:0,received:0,messages:[],taps:true}));
  for(let i=0;i<2;i++){
   show('name'+i,people[i]);show('digits'+i,check[i].slice(0,3)+' '+check[i].slice(3));
  }
  for(const key of ['host','guest','room'])$(key).value='';
  $('setup').hidden=true;$('meeting').hidden=false;
  $('notes').classList.add('in-room');
  show('state','Both participants must confirm. End and clear if the numbers differ.');
  updateNotes();
 }catch{if(active(id))stopNotes('Couldn’t prepare the keys. Try a current browser.')}
};
$('end').onclick=()=>stopNotes('Demo cleared.');
function make(tag,container,value='',cls='',id=''){
 const element=document.createElement(tag);
 if(value)element.textContent=value;if(cls)element.className=cls;if(id)element.id=id;
 container.append(element);return element;
}
function buildChat(){
 $('verify').hidden=true;$('chat').hidden=false;
 for(let i=0;i<2;i++){
  show('name'+i,'');show('digits'+i,'');
  const card=make('article',$('chat'));
  const top=make('div',card,'','row'),name=make('div',top);
  make('div',name,i?'Joiner':'Host','eyebrow');
  make('h2',name,people[i]).dir='auto';
  const tap=make('button',top,'Taps on','tap','tap'+i);
  tap.setAttribute('aria-label','Arrival taps for '+people[i]);
  tap.setAttribute('aria-pressed','true');
  tap.onclick=()=>{
   const e=entries[i];e.taps=!e.taps;tap.setAttribute('aria-pressed',e.taps);
   tap.textContent=e.taps?'Taps on':'Taps off';
  };
  const thread=make('div',card,'','thread','thread'+i);
  thread.setAttribute('role','log');thread.setAttribute('aria-label',people[i]+'’s messages');
  thread.setAttribute('aria-relevant','additions');thread.tabIndex=0;
  make('p',thread,'Send a text to '+people[1-i]+'. Each one lasts '+seconds+' seconds.','empty','empty'+i);
  const input=make('input',card,'','','draft'+i);
  input.placeholder='Write a short text';input.autocomplete='off';input.spellcheck=false;
  input.setAttribute('aria-label','Note from '+people[i]);input.oninput=()=>{
   const e=entries[i];
   e.rejected=input.value.length>160||lengthInBytes(input.value)>160;
   if(e.rejected)input.value=e.draft||'';
   else e.draft=input.value;
   updateNotes();
  };
  const alert=make('button',card,'Over 160 bytes. Tap to keep the current draft.','limit','review'+i);
  alert.hidden=true;alert.onclick=()=>{entries[i].rejected=false;updateNotes();input.focus()};
  input.onkeydown=e=>{if(e.key==='Enter'&&!e.isComposing&&!$('send'+i).disabled)send(i,input.value)};
  const row=make('div',card,'','row');
  make('span',row,'','tiny','bytes'+i);
  const button=make('button',row,'Send','primary','send'+i);button.onclick=()=>send(i,input.value);
  const box=make('div',card,'','quick','quick'+i);
  for(const w of words)make('button',box,w).onclick=()=>send(i,w);
  const check=make('details',card,'','check-panel');
  make('summary',check,'','','summary'+i);
  make('div',check,'','tiny','count'+i);
  make('p',check,'Each note counts. This demo has no radio delay.','tiny');
  const actions=make('div',check,'','row');
  make('button',actions,'Send OK','primary','ok'+i).onclick=()=>send(i,'OK');
  make('button',actions,'Reset','','clear'+i).onclick=()=>{
    const e=entries[i];e.sent=0;e.received=0;e.confirmed=0;updateNotes()
  };
 }
 show('state','“Tap” shows when the receiving phone would give a gentle nudge. This page stays silent.');
 updateNotes();
}
for(let i=0;i<2;i++)$('confirm'+i).onclick=async()=>{
 const id=trialId,button=$('confirm'+i),local=peers[i],other=peers[1-i];button.disabled=true;
 try{
  const proof=await local.approve();await other.checkApproval(proof);
  if(!active(id))return;
  show('confirm'+i,'Confirmed');
  if(peers.every(p=>p.confirmed&&p.partnerConfirmed)){verified=true;buildChat()}
  else show('state','Waiting for the other person to confirm.');
 }catch{if(active(id))stopNotes('Verification failed. Try again.')}
};
const lengthInBytes=text=>Wire.bytes(text).length;
function allowed(text){
 return text.trim()&&lengthInBytes(text)<=160&&!/[\u0000-\u001f\u007f-\u009f\u2028-\u202e\u2066-\u2069]/u.test(text)
   &&clock()-started+seconds*1000<=300000;
}
function display(i,text,mine,now,ack=false){
 const e=entries[i],thread=$('thread'+i);
 $('empty'+i).hidden=true;
 const panel=make('div',thread,'','note '+(mine?'mine':'incoming'));
 make('div',panel,mine?'You':people[1-i],'eyebrow').dir='auto';
 make('p',panel,text).dir='auto';
 const meta=make('div',panel,'','tiny');meta.setAttribute('aria-live','off');
 e.messages.push({panel,meta,mine,created:now,until:Math.min(started+300000,now+seconds*1000),
                  detail:mine?(ack?'Received by phone':'Receipt missing'):'Received',tap:!mine&&e.taps});
}
async function send(i,text){
 if(!verified||!allowed(text)||entries[i].busy||entries[i].rejected)return;
 const j=1-i,id=trialId,local=peers[i],remote=peers[j];
 entries[i].busy=true;updateNotes();
 try{
  const frame=await local.send(text),seen=await remote.receive(frame);
  const ack=await local.receipt(seen.receipt);
  if(!active(id))return;
  entries[i].sent++;if(ack)entries[i].confirmed++;entries[j].received++;
  const now=clock();
  display(i,text,true,now,ack);display(j,seen.text,false,now);
  $('draft'+i).value='';entries[i].draft='';entries[i].busy=false;updateNotes();
  for(const thread of document.querySelectorAll('#chat .thread'))thread.scrollTop=thread.scrollHeight;
 }catch{if(active(id))stopNotes('The note failed verification. Demo cleared.')}
}
function updateNotes(){
 if(!peers.length)return;
 const now=clock(),left=(verified?300000:90000)-(now-started);
 if(left<=0){stopNotes('Time expired. Demo cleared.');return}
 const t=Math.ceil(left/1000);
 show('time',(verified?'Room':'Verify')+' · '+Math.floor(t/60)+':'+String(t%60).padStart(2,'0')+' · '+seconds+' s per text');
 if(!verified)return;
 const closing=left<seconds*1000;
 if(closing)show('state','Room closing soon. There’s too little time for another full countdown.');
 for(let i=0;i<2;i++){
  const e=entries[i],input=$('draft'+i);
  while(e.messages.length&&now>=e.messages[0].until)e.messages.shift().panel.remove();
  $('empty'+i).hidden=!!e.messages.length;
  for(const m of e.messages){
   const fresh=!m.mine&&now-m.created<2000;
   m.panel.classList.toggle('fresh',fresh);
   const label=fresh?(m.tap?'New · Tap':'New'):m.detail;
   const status=label+' · '+Math.ceil((m.until-now)/1000)+' s left';
   if(m.meta.textContent!==status)m.meta.textContent=status;
  }
  show('bytes'+i,lengthInBytes(input.value)+' / 160 bytes');
  input.disabled=!!e.busy;
  show('summary'+i,'Delivery check · '+e.confirmed+'/'+e.sent+' confirmed');
  show('count'+i,e.received+' received here');
  $('ok'+i).disabled=e.busy||e.rejected||!!input.value||closing;
  $('clear'+i).disabled=!!e.busy;
  $('review'+i).hidden=!e.rejected;
  $('send'+i).disabled=e.busy||e.rejected||!allowed(input.value);
  for(const b of $('quick'+i).children)b.disabled=e.busy||e.rejected||!!input.value||closing;
 }
}
setInterval(updateNotes,200);
for(const button of document.querySelectorAll('nav button'))button.onclick=()=>{
 if(activePage===button.dataset.page)return;
 activePage=button.dataset.page;stopNotes();clearSignals();
 for(const b of document.querySelectorAll('nav button')){
  const selected=b===button;b.setAttribute('aria-pressed',selected);$(b.dataset.page).hidden=!selected;
 }
};
function leave(){stopNotes('Demo cleared when you left.');clearSignals()}
window.addEventListener('pagehide',leave);
document.addEventListener('visibilitychange',()=>{if(document.hidden)leave()});
