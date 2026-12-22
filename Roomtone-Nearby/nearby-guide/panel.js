(()=>{
'use strict';
const el=id=>document.getElementById(id);
const set=(id,v)=>{const e=el(id);if(e&&e.textContent!==String(v))e.textContent=v};
const tabs=Array.from(el('views').children);
let displayed='signals';
function selectView(tab){
 if(displayed==='notes'&&tab!=='notes')endPreview();
 if(displayed==='signals'&&tab!=='signals')reset();
 for(const b of tabs){
  const active=tab===b.dataset.tab;
  b.setAttribute('aria-pressed',String(active));el(b.dataset.tab).hidden=!active;
 }
 displayed=tab;
}
tabs.forEach(b=>b.onclick=()=>selectView(b.dataset.tab));
el('live').open=true;
const digits=s=>s.slice(0,3)+' '+s.slice(3);
let peers=[],names=[],states=[],started=0,timer=0,epoch=0,approved=false,seconds=15;
const time=()=>performance.now();
const words=['Here','Yes','No','Wait'];
function endPreview(message=''){
 ++epoch;clearInterval(timer);
 for(const peer of peers)peer.end();
 peers=[];names=[];states=[];started=0;timer=0;approved=false;
 for(const id of ['aName','bName','room'])el(id).value='';
 for(const id of ['leftName','rightName','leftCode','rightCode','network','deadline','agreed'])set(id,'');
 seconds=15;el('timer0').selectedIndex=el('timer1').selectedIndex=0;
 el('timer0').disabled=el('timer1').disabled=false;
 el('skipAck').checked=false;el('noteGrid').replaceChildren();
 el('join').hidden=false;el('approve').hidden=true;el('desk').hidden=true;
 el('accept').disabled=el('meet').disabled=false;set('meet','Simulate meeting');
 set('joinError',message);
}
function validName(s){return s.length>0&&s.length<=24&&/[\p{L}\p{N}]/u.test(s)&&!/[\p{Cc}\p{Cf}]/u.test(s)}
el('meet').onclick=async()=>{
 if(!globalThis.crypto?.subtle){set('joinError','Web Crypto is unavailable in this viewer. Open the downloaded file in a current browser. The other tabs still work.');return;}
 const a=Wire.clean(el('aName').value),b=Wire.clean(el('bName').value),code=el('room').value;
 if(!validName(a)||!validName(b)||a.toLowerCase()===b.toLowerCase()){set('joinError','Choose two different names with a letter or number.');return;}
 if(!/^[0-9]{6}$/.test(code)){set('joinError','Choose a six-digit room code for the simulation.');return;}
 el('meet').disabled=true;set('meet','Preparing temporary keys…');
 const current=++epoch;
 try{
  el('timer0').disabled=el('timer1').disabled=true;
  const [l,r]=await Promise.all([Wire.create(code,a,b,+el('timer0').value),Wire.create(code,b,a,+el('timer1').value)]);
  if(!l.hold(r.commitment)||!r.hold(l.commitment))throw Error('No match');
  const [x,y]=await Promise.all([l.meet(r.reveal()),r.meet(l.reveal())]);
  if(epoch!==current){l.end();r.end();return;}
  if(x!==y||l.seconds!==r.seconds)throw Error('No match');
  seconds=l.seconds;set('agreed','Each message will last '+seconds+' seconds.');
  peers=[l,r];names=[a,b];started=time();
  set('leftName',a);set('rightName',b);set('leftCode',digits(x));set('rightCode',digits(y));
  el('aName').value=el('bName').value=el('room').value='';
  el('join').hidden=true;el('approve').hidden=false;
  timer=setInterval(refreshChat,150);
 }catch(err){if(current===epoch)endPreview('This browser could not prepare the demonstration. Try a current browser with Web Crypto.');}
};
el('reject').onclick=el('stop').onclick=()=>endPreview();
function item(tag,cls,label,parent,id){
 const n=document.createElement(tag);n.className=cls||'';
 if(id)n.id=id;if(label)n.textContent=label;parent.append(n);return n;
}
function buildChat(){
 el('noteGrid').replaceChildren();
 for(let i=0;i<2;i++){
  const box=item('section','note-box','',el('noteGrid'));
  const top=item('div','btnRow','',box);
  item('h3','',names[i]+' · phone '+(i+1),top);
  const tap=item('button','taps','Taps on',top,'taps'+i);
  tap.setAttribute('aria-pressed','true');
  tap.setAttribute('aria-label','Arrival taps for '+names[i]);
  tap.onclick=()=>{
   const s=states[i];s.taps=!s.taps;tap.setAttribute('aria-pressed',s.taps);
   tap.textContent=s.taps?'Taps on':'Taps off';
  };
  const thread=item('div','thread','',box,'thread'+i);
  thread.setAttribute('role','log');thread.setAttribute('aria-relevant','additions');thread.tabIndex=0;
  thread.setAttribute('aria-label',names[i]+'’s messages');
  item('p','helper','Send a message to '+names[1-i]+'. Each text lasts '+seconds+' seconds.',thread,'empty'+i);
  const input=item('input','','',box,'draft'+i);input.placeholder='Write a note';input.autocomplete='off';input.spellcheck=false;
  input.setAttribute('aria-label','Note from '+names[i]);
  const review=item('button','helper','Over 160 bytes. Tap to keep the current draft.',box,'review'+i);
  review.hidden=true;review.onclick=()=>{states[i].rejected=false;controls(i);input.focus()};
  input.oninput=()=>{
   const s=states[i];
   s.rejected=input.value.length>160||Wire.bytes(input.value).length>160;
   if(s.rejected)input.value=s.draft||'';
   else s.draft=input.value;
   controls(i);
  };
  input.onkeydown=e=>{if(e.key==='Enter'&&!e.isComposing&& !el('send'+i).disabled)sendNote(i,input.value)};
  const row=item('div','btnRow','',box);item('span','small','',row,'length'+i);
  const send=item('button','primary','Send',row,'send'+i);send.onclick=()=>sendNote(i,input.value);
  const choices=item('div','replies','',box,'reply'+i);
  for(const w of words){const b=item('button','',w,choices);b.onclick=()=>sendNote(i,w)}
 }
}
el('accept').onclick=async()=>{
 const current=epoch;el('accept').disabled=true;
 try{
  const [l,r]=peers;
  const [one,two]=await Promise.all([l.approve(),r.approve()]);
  await Promise.all([l.checkApproval(two),r.checkApproval(one)]);
  if(epoch!==current)return;
  states=[0,1].map(()=>({messages:[],taps:true}));buildChat();approved=true;el('approve').hidden=true;el('desk').hidden=false;
  set('network','Tap a word or send your own note. Both phone views are on this page.');
  for(const id of ['leftName','rightName','leftCode','rightCode'])set(id,'');
  refreshChat();
 }catch(e){if(epoch===current)endPreview('Confirmation failed. Please start again.');}
};
function showNote(i,text,mine,now,status){
 const s=states[i],thread=el('thread'+i);
 el('empty'+i).hidden=true;
 const block=item('div','read '+(mine?'mine':'incoming'),'',thread);
 item('div','tag',mine?'You':names[1-i],block);
 item('div','body',text,block).dir='auto';
 const meta=item('div','small','',block);meta.setAttribute('aria-live','off');
 const note={block,meta,mine,status,created:now,until:Math.min(now+seconds*1000,started+300000),tap:!mine&&s.taps};
 s.messages.push(note);
 return note;
}
function controls(i){
 const draft=el('draft'+i),s=draft.value,bytes=Wire.bytes(s).length;
 set('length'+i,bytes+' / 160 bytes');
 el('review'+i).hidden=!states[i].rejected;
 const unavailable=states[i].rejected||states[i].busy||states[i].waiting||time()-started+seconds*1000>300000;
 el('send'+i).disabled=!!(unavailable||bytes>160||!s.trim());
 for(const b of el('reply'+i).children)b.disabled=!!(unavailable||s);
}
async function sendNote(i,s){
 const current=epoch,j=1-i,text=s.trim();
 if(!approved||!text||Wire.bytes(text).length>160||states[i].rejected||states[i].busy||states[i].waiting)return;
 const drop=el('skipAck').checked;el('skipAck').checked=false;
 const from=states[i],to=states[j],start=time();
 if(start-started+seconds*1000>300000)return;
 from.busy=true;controls(i);
 try{
  const a=peers[i],b=peers[j];
  const frame=await a.send(text);
  const got=await b.receive(frame);
  const ack=!drop&&await a.receipt(got.receipt);
  if(epoch!==current)return;
  el('draft'+i).value='';from.draft='';
  const now=time();
  const sent=showNote(i,text,true,now,ack?'Received by phone':'Awaiting receipt');
  showNote(j,got.text,false,now,'Received');
  from.waiting=ack?null:sent;from.timeout=start+9000;from.busy=false;
  if(to.waiting&&got.carried===b.serial){to.waiting.status='Received by phone';to.waiting=null;}
  set('network',frame.length+' bytes including the encrypted text, header and authentication tag. '+(ack?'The receipt arrived.':'The receipt was dropped. A reply can also confirm delivery.'));
  refreshChat();
  for(const thread of el('noteGrid').querySelectorAll('.thread'))thread.scrollTop=thread.scrollHeight;
 }catch(e){if(epoch===current)endPreview('No note was shown. The message could not be verified.');}
}
function refreshChat(){
 const now=time(),until=started+(approved?300000:90000);
 if(!started)return;
 if(now>=until){endPreview('Time expired. The demonstration was cleared.');return;}
 if(!approved)return;
 const left=t=>Math.ceil((t-now)/1000)+' s';
 for(let i=0;i<2;i++){
  const s=states[i];
  if(s.waiting&&now>=s.timeout){s.waiting.status='Delivery unknown';s.waiting=null;}
  while(s.messages.length&&now>=s.messages[0].until)s.messages.shift().block.remove();
  el('empty'+i).hidden=!!s.messages.length;
  for(const m of s.messages){
   const fresh=!m.mine&&now-m.created<2000;
   m.block.classList.toggle('fresh',fresh);
   const detail=fresh?(m.tap?'New · Tap':'New'):m.status;
   const label=detail+' · '+left(m.until)+' left';
   if(m.meta.textContent!==label)m.meta.textContent=label;
  }
  controls(i);
 }
 if(!states.some(s=>s.messages.length))set('network','Tap a word or send your own note. Both phone views are on this page.');
 if(until-now<seconds*1000)set('network','Time is almost up. Start a new room to send more messages.');
 const n=Math.ceil((until-now)/1000);set('deadline','Room ends in '+Math.floor(n/60)+':'+String(n%60).padStart(2,'0')+' · '+seconds+' s per text');
}
window.addEventListener('pagehide',()=>{endPreview();clearTest();});
document.addEventListener('visibilitychange',()=>{if(document.hidden)endPreview();});
// Counts are deliberately local to this open page. No storage, network or geolocation.
for(let i=0;i<2;i++){
 const box=item('div','direction','',el('directions'));
 item('h3','',i?'Phone 2 → 1':'Phone 1 → 2',box);
 const inputs=item('div','numbers','',box);
 for(const k of ['seen','fit']){
  const label=item('label','',k==='seen'?'Detected':'Readable',inputs);
  const input=item('input','','',label,k+i);
  input.type='number';input.min=0;input.max=10;input.inputMode='numeric';input.placeholder='0–10';input.autocomplete='off';
  input.oninput=updateBench;
 }
 const bars=item('div','bars','',box,'bars'+i);bars.setAttribute('aria-hidden','true');
 for(let n=0;n<10;n++)item('i','','',bars);
 item('p','','Waiting for counts.',box,'summary'+i);
}
function updateBench(){
 const complete=[];
 for(let i=0;i<2;i++){
  const seen=el('seen'+i),fit=el('fit'+i);
  const n=seen.valueAsNumber,k=fit.valueAsNumber;
  const blank=seen.value===''||fit.value==='';
  const bad=!blank&&(!Number.isInteger(n)||!Number.isInteger(k)||n>10||n<0||k<0||k>n);
  const ok=!blank&&!bad;
  Array.from(el('bars'+i).children).forEach((bar,j)=>bar.className=ok&&j<k?'good':ok&&j<n?'obs':'');
  set('summary'+i,blank?'Enter both counts.':bad?'Use whole numbers from 0 to 10. Readable cannot exceed detected.':k+' readable · '+(n-k)+' detected only · '+(10-n)+' missed');
  if(ok)complete.push([n,k]);
 }
 if(complete.length!==2){set('interpret','Fill in both directions to compare them.');return;}
 const [[x,y],[u,v]]=complete;
 let meaning=x===0&&u===0?'Neither phone saw the test signal. Recheck setup at one metre.':
   !x||!u?'Only one phone saw the other. A reply needs the reverse path.':
   y===10&&v===10?'Both phones measured all ten bursts this round. Next try a checked letter in each direction.':
   x===10&&u===10?'Both phones detected every burst. Some were too short to measure reliably.':
   'Some bursts went unseen. Try another round, move closer or change the phones’ orientation.';
 set('interpret',el('position').value+' · '+el('radio').value+'. '+meaning);
}
function clearTest(){
 for(const id of ['fit0','fit1','seen0','seen1'])el(id).value='';
 el('position').selectedIndex=el('radio').selectedIndex=0;updateBench();
}
el('position').onchange=el('radio').onchange=updateBench;
el('resetTest').onclick=clearTest;clearTest();
const timingRows={{timing_data}},receiptRows={{receipt_data}};
function evidence(){
 const period=Number(el('samplePeriod').value);
 const box=el('sampleBars');box.replaceChildren();
 for(const [name,step,count,right,wrong,invalid,missing] of timingRows){
  if(step!==period)continue;
  const row=item('div','entry','',box);
  const heading=item('div','row','',row);
  item('b','',name,heading);item('span','note',right+' / '+count+' correct',heading);
  const bar=item('div','scale','',row);bar.setAttribute('aria-hidden','true');
  for(const [n,cls] of [[right,'goodCount'],[wrong,'badCount'],[invalid+missing,'noCount']]){
    const s=item('i',cls,'',bar);s.style.width=n/count*100+'%';
  }
  item('div','note',wrong+' wrong or split · '+invalid+' rejected · '+missing+' unseen',row);
 }
 const [,trials,received,returned]=receiptRows.find(x=>x[0]===period);
 set('receiptCases','Roomtone Note delivered '+received+' of '+trials+' simulated notes at this interval. The sender saw '+returned+' receipts.');
}
el('samplePeriod').onchange=evidence;evidence();
})();
