// Test the exact Web Crypto demonstration against the Android app's Java exchange.
import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import {createInterface} from 'node:readline';
import {fileURLToPath} from 'node:url';
import {Wire} from '../../nearby-guide/wire.mjs';
for(const [browser,android] of [[15,15],[15,35],[35,15],[35,35]]){
  const child=spawn('java',['-cp','out/tests','roomtone.note.WirePeer',String(android)],{
   cwd:fileURLToPath(new URL('..',import.meta.url)),stdio:['pipe','pipe','inherit']
  });
  const exit=new Promise((resolve,reject)=>{child.on('exit',resolve);child.on('error',reject);});
  const lines=createInterface({input:child.stdout})[Symbol.asyncIterator]();
  async function next(){const x=await lines.next();assert(!x.done);return x.value}
  const packet=async()=>new Uint8Array(Buffer.from(await next(),'base64'));
  const send=buf=>child.stdin.write(Buffer.from(buf).toString('base64')+'\n');
  try{
   const js=await Wire.create('029573','Arun','Sana',browser);
   const peer=await packet();send(js.hello);
   const digits=await js.meet(peer);assert.equal(await next(),digits);
   assert.equal(js.seconds,Math.min(browser,android));assert.equal(js.seconds,Number(await next()));
   child.stdin.write('match\n');
   const theirs=await packet();assert.deepEqual(theirs.slice(0,92),peer);
   await js.checkApproval(theirs);send(await js.approve(true));
   const note=await js.receive(await packet());
   assert.equal(note.text,'Meet at the café?');
   send(await js.send('Yes ☁'));
   assert(await js.receipt(await packet()));
   js.end();child.stdin.end();assert.equal(await exit,0);
   console.log('PASS: Java and Web Crypto exchanged approvals, notes and receipts with timer choices',browser,android);
  }finally{child.stdin.end();if(child.exitCode===null)child.kill();}
}
