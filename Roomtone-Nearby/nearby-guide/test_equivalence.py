from pathlib import Path
from playwright.sync_api import sync_playwright
import csv,os
here=Path(__file__).resolve().parent.parent
guide=here/'Roomtone-Nearby.html'
rows=[[r[0],*map(int,r[1:])] for r in list(csv.reader((here/'nearby-guide/data/timing.csv').open()))[1:]]
with sync_playwright() as play:
 b=play.chromium.launch(executable_path=os.environ.get('CHROMIUM','/usr/bin/chromium'))
 ctx=b.new_context(offline=True,viewport={'width':390,'height':844})
 p=ctx.new_page()
 p.set_default_timeout(6000)
 err=[];requests=[]
 p.on('pageerror',lambda e:err.append(str(e)))
 p.on('request',lambda r:requests.append(r.url[:40]))
 p.route('https://roomtone.test/',lambda route:route.fulfill(body=guide.read_bytes(),content_type='text/html'))
 p.goto('https://roomtone.test/')
 assert p.is_visible('#signals')
 p.click('button[data-tab=notes]');p.fill('#aName','Mia');p.fill('#bName','Sam');p.fill('#room','362700');p.click('#meet')
 p.wait_for_selector('#accept')
 p.click('#accept');p.wait_for_selector('#draft0')
 p.fill('#draft0','See you here?');p.click('#send0')
 p.wait_for_selector('#thread1 .incoming')
 assert p.text_content('#thread1 .incoming .body')=='See you here?'
 p.click('button[data-tab=signals]')
 actual=p.evaluate('''rows=>{
  const out=[];
  for(const [name,period,n] of rows){
   reset();setMode(name.toLowerCase());
   $('pace').value=String(period);
   const counts=[0,0,0,0];
   for(let i=0;i<(name==='Words'?4:26);i++){
    const value=name==='Words'?words[i]:alphabet[i];
    if(name==='Words')pick=i;else $('letters').value=value;
    for(let phase=0;phase<period;phase+=100){
     $('phase').max=String(period-100);$('phase').value=String(phase);refresh();
     const got=$('heard').textContent;
     counts[got===value?0:got==='—'?3:got.replaceAll('?','')===''?2:1]++;
    }
   }
   out.push([name,period,n,...counts]);
  }
  return out;
 }''',rows)
 for expected,seen in zip(rows,actual):
  assert expected==seen,(expected,seen)
 assert len(requests)==1,requests
 assert not err,err
 print('Web and Android logic agreed for all',sum(r[2] for r in rows),'cases across',len(rows),'sampling settings. Requests:',requests,flush=True)
 b.close()
