"""Run the real Tap page twice. Substitute only the Android bridge and short-range transport."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import os
from zipfile import ZipFile
root=Path(__file__).resolve().parent
with ZipFile(root/'out/Roomtone-Tap.apk') as apk:html=apk.read('assets/Tap.html')
assert html==(root/'Tap.html').read_bytes()
origin='https://roomtone.invalid/'
images=os.getenv('ROOMTONE_FRAMES')
def ready(p):
 p.wait_for_selector('#present')
 f=p.evaluate('window.active')
 assert f and len(f[1])<=206 and f[1].isascii()
 return f
def exchange(a,b):
 x,y=ready(a),ready(b)
 assert x[0] and not y[0]
 a.evaluate('s=>{window.active=null;return window.receiveTap(s)}',y[1])
 b.evaluate('s=>{window.active=null;return window.receiveTap(s)}',x[1])
 return x,y
def snap(p,tag):
 if images:p.screenshot(path=str(Path(images)/('tap-'+tag+'.png')),full_page=True)
def count(p,n):assert p.locator('.bubble').count()==n
def pair(p,q,fixed):
 p.fill('#name','Taylor');q.fill('#name','Léa')
 if fixed:q.click('#fixed')
 p.click('#hold');q.click('#read')
 snap(p,'align')
 x,y=exchange(p,q)
 for l in [p,q]:l.wait_for_selector('#verify')
 assert p.text_content('#number')==q.text_content('#number')
 assert p.text_content('#peerName')=='Léa'
 assert q.text_content('#peerName')=='Taylor'
 snap(p,'verify')
 p.click('#accept');q.click('#accept')
 for l in [p,q]:assert l.text_content('#timing')==('45 seconds' if fixed else '15–45 seconds')
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM','/usr/bin/chromium'))
 requests=[];errors=[]
 def create(w):
  p=b.new_context(offline=True,viewport={'width':w,'height':780}).new_page()
  p.on('pageerror',lambda e:errors.append(str(e)))
  p.on('request',lambda r:requests.append(r.url))
  p.route(origin,lambda r:r.fulfill(body=html,content_type='text/html'))
  p.set_default_timeout(2800)
  p.add_init_script("window.LocalTap={begin:(hold,text,sec)=>window.active=[hold,text,sec],cancel:()=>window.active=null};")
  p.clock.install()
  p.goto(origin)
  p.clock.pause_at(p.evaluate('Date.now()+1100')/1000)
  return p
 p,q=create(375),create(320)
 try:
  snap(p,'setup')
  pair(p,q,False)
  p.click('#dot');q.click('#receive')
  x,y=exchange(p,q)
  assert q.locator('.bubble div').first.text_content()=='●'
  q.fill('#draft','At the blue door');q.click('#send');p.click('#yes')
  x2,y2=exchange(p,q)
  assert 'At the blue door' not in y2[1]
  for phone in [p,q]:
   count(phone,3);snap(phone,'chat'+str(phone.viewport_size['width']))
   assert phone.evaluate('document.documentElement.scrollWidth<=innerWidth')
  p.click('#receive')
  p.evaluate('s=>window.receiveTap(s)',y2[1])
  assert 'Could not verify' in p.inner_text('#status')
  count(p,3)
  for t in [p,q]:t.clock.fast_forward(15100);count(t,0)
  p.fill('#draft','🙂'*28);assert not p.is_enabled('#send')
  p.fill('#draft','🙂'*27);p.click('#send');q.click('#receive')
  a,d=exchange(p,q)
  assert q.locator('.bubble div').first.text_content()=='🙂'*27
  p.click('#wait');p.click('#cancel')
  assert p.evaluate('window.active') is None
  p.click('#no');p.clock.fast_forward(20500);p.wait_for_selector('#chat')
  for t in [p,q]:t.click('#end');assert not t.input_value('#name')
  pair(p,q,True)
  p.click('#receive')
  p.evaluate('s=>window.receiveTap(s)',y2[1]);count(p,0)
  p.click('#receive');q.click('#no');exchange(p,q)
  p.clock.fast_forward(30000);count(p,1)
  p.clock.fast_forward(15100);count(p,0)
  q.click('#end');q.fill('#name','A');q.click('#hold');q.clock.fast_forward(45500)
  assert q.is_visible('#setup') and not q.input_value('#name')
  assert not errors,errors
  assert requests==[origin,origin],requests
  print('PASS paired, bidirectional, dot, encrypted 108-byte payload, duplicate and stale rejection, 15/45 seconds, cancel, no external requests')
 except Exception:
  print(errors)
  for t in [p,q]:print(t.locator('body').inner_text()[:220])
  raise
 finally:b.close()
