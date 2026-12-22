from pathlib import Path
import os
from playwright.sync_api import sync_playwright
src=Path(__file__).resolve().parent.parent/'Roomtone-Presence.html'
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM','/usr/bin/chromium'))
 for width in [320,390,1050]:
  ctx=b.new_context(offline=True,viewport={'width':width,'height':854})
  p=ctx.new_page();err=[];r=[]
  p.on('pageerror',lambda e:err.append(str(e)))
  p.on('request',lambda req:r.append(req.url))
  p.route('https://presence.test/',lambda route:route.fulfill(body=src.read_bytes(),content_type='text/html'))
  p.clock.install()
  p.goto('https://presence.test/')
  p.set_default_timeout(1800)
  assert p.text_content('#heard')=='B'
  p.click('#live summary')
  p.click('#toggle0')
  assert p.text_content('#status1')=='Signal seen' and p.text_content('#status0')=='Listening'
  p.screenshot(path='two-way-'+str(width)+'.png',full_page=True)
  p.click('#toggle1')
  assert p.text_content('#status0')=='Signal seen'
  p.click('#toggle0')
  assert p.text_content('#out0')=='Quiet' and p.text_content('#status1')=='Signal seen'
  p.clock.run_for(2300)
  assert p.text_content('#status1')=='Listening' and p.text_content('#status0')=='Signal seen'
  p.clock.run_for(6200)
  assert p.text_content('#status0')=='Listening' and p.text_content('#out1')=='Quiet'
  p.click('#toggle0')
  p.click('#clearLive')
  assert p.text_content('#status1')=='Listening'
  assert p.evaluate('document.documentElement.scrollWidth<=innerWidth')
  p.click('#live summary')
  p.click('#miss');assert p.text_content('#heard')=='A'
  p.screenshot(path='presence-'+str(width)+'.png',full_page=True)
  p.click('#morse');assert p.text_content('#heard')=='D'
  p.click('#checked');assert p.text_content('#heard')=='?'
  assert 'Check failed' in p.text_content('#why') and p.text_content('#duration')=='29.9 s total'
  p.screenshot(path='checked-'+str(width)+'.png',full_page=True)
  p.click('#miss');assert p.text_content('#heard')=='B'
  for part in ['ABCDE','FGHIJ','KLMNO','PQRST','UVWXY','Z']:
   p.fill('#letters',part)
   assert p.text_content('#heard')==part
  p.eval_on_selector('#gap','s=>{s.value="2";s.dispatchEvent(new Event("input"))}')
  assert p.text_content('#heard')=='?'
  p.click('#reset')
  p.click('#words')
  for n,(word,eta) in enumerate([('Here','14.7'),('Yes','19.9'),('No','19.9'),('Wait','20.7')],1):
   p.click(f'#picks button:nth-child({n})')
   assert p.text_content('#heard')==word and p.text_content('#sent')==word
   assert p.text_content('#duration')==eta+' s total'
   p.click('#miss')
   assert p.text_content('#heard')=='?'
   p.click('#miss')
  p.screenshot(path='words-'+str(width)+'.png',full_page=True)
  assert p.evaluate('document.documentElement.scrollWidth<=innerWidth')
  p.click('#reset')
  p.eval_on_selector('#gap','s=>{s.value="1";s.dispatchEvent(new Event("input"))}')
  assert p.text_content('#heard')=='?'
  p.click('#reset')
  p.click('#sampling summary')
  p.select_option('#pace','1000')
  p.click('#checked')
  assert p.text_content('#heard')=='B'
  p.select_option('#pace','1500')
  assert p.text_content('#heard')=='?'
  p.screenshot(path='sample-'+str(width)+'.png',full_page=True)
  p.select_option('#pace','1000')
  p.eval_on_selector('#phase','s=>{s.value="400";s.dispatchEvent(new Event("input"))}')
  assert p.text_content('#heard')=='B'
  assert p.evaluate('document.documentElement.scrollWidth<=innerWidth')
  p.click('#sampling summary')
  p.click('#reset');p.fill('#letters','Hi')
  assert p.text_content('#heard')=='HI' and p.text_content('#sendCount')=='19 bursts'
  assert p.text_content('#duration')=='95.5 s total'
  p.click('#morse');assert p.text_content('#heard')=='HI'
  assert p.text_content('#sendCount')=='6 bursts'
  p.fill('#letters','zzzzz')
  p.eval_on_selector('#gap','s=>{s.value="9";s.dispatchEvent(new Event("input"))}')
  assert p.evaluate('document.documentElement.scrollWidth<=innerWidth')
  assert not err,err
  assert len(r)==1
  ctx.close();print(width,'passed')
 b.close()
