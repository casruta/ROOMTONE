"""Drive the production QR UI through two separate offline browser contexts. No real camera required."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import os
file=Path(__file__).resolve().with_name('Roomtone-Light.html')
frames=os.getenv('ROOMTONE_FRAMES')
origin='https://roomtone.test/light'
def snap(p,label):
    if frames: p.screenshot(path=str(Path(frames)/('light-'+label+'.png')),full_page=True)
stub="""
window.offset=0;
const real=Date.now;
Date.now=()=>real()+window.offset;
window.active=[];
navigator.mediaDevices.getUserMedia=async constraints=>{
 if(constraints.audio!==false)throw Error('Audio was requested.');
 const c=document.createElement('canvas');
 c.width=1080;c.height=900;
 const g=c.getContext('2d');
 const img=new Image();
 if(window.captured){img.src=window.captured;await img.decode();}
 const stream=c.captureStream(12);window.active.push(stream);
 const draw=()=>{
  if(!stream.active)return;
  g.fillStyle='#AAA';g.fillRect(0,0,1080,900);
  if(img.src){
   g.save();g.translate(540,450);g.rotate(0.057);g.filter='blur(0.48px)';
   g.drawImage(img,-350,-350,700,700);g.restore();
  }
  setTimeout(draw,84);
 };
 draw();return stream;
};
"""
def readout(p):
    p.wait_for_selector('#shown')
    return p.eval_on_selector('#qr','c=>c.toDataURL()')
def inject(code,q,id,expect):
    q.evaluate('(s)=>window.captured=s',code)
    q.click(id)
    q.wait_for_selector(expect)
    assert q.evaluate('window.active.every(s=>!s.active)')
def setup(p,q,long=False):
    p.fill('#name','Taylor');q.fill('#name','Léa')
    if long:q.click('#fixed')
    p.click('#offer');invite=readout(p);snap(p,'invite')
    inject(invite,q,'#join','#shown')
    inject(readout(q),p,'#next','#verify')
    q.click('#next')
    assert p.text_content('#peerName')=='Léa'
    assert q.text_content('#peerName')=='Taylor'
    assert p.text_content('#number')==q.text_content('#number')
    snap(p,'confirm')
    for t in (p,q):
        t.click('#accept')
        assert t.text_content('#timing')==('45 seconds' if long else '15–45 seconds')
def message(p,q,s):
    p.fill('#draft',s);p.click('#send')
    code=readout(p)
    assert p.input_value('#draft')==''
    inject(code,q,'#receive','#chat')
    assert q.locator('.bubble > div:first-child').last.text_content()==s
    p.click('#next')
    return code
def shift(p,q,ms):
    for page in [p,q]:page.evaluate('ms=>{window.offset+=ms;tick()}',ms)
with sync_playwright() as pw:
    b=pw.chromium.launch(executable_path=os.environ.get('CHROMIUM','/usr/bin/chromium'))
    errors=[];requests=[]
    def create(w):
        ctx=b.new_context(viewport={'width':w,'height':800},offline=True)
        p=ctx.new_page()
        p.on('pageerror',lambda e:errors.append(str(e)))
        p.on('request',lambda r:requests.append(r.url))
        p.set_default_timeout(5200)
        p.route(origin,lambda route:route.fulfill(content_type='text/html',body=file.read_bytes()))
        p.add_init_script(stub)
        p.goto(origin)
        return p
    a=create(375);bpage=create(390)
    try:
        assert not errors,errors
        snap(a,'setup')
        setup(a,bpage)
        print('paired offline through two camera streams')
        first=message(a,bpage,'Meet me by the east door 🌿')
        inject(first,bpage,'#receive','#chat')
        assert 'Already' in bpage.text_content('#status')
        bpage.click('#dot');signal=readout(bpage)
        inject(signal,a,'#receive','#chat')
        bpage.click('#next')
        snap(a,'chat')
        assert a.locator('.bubble > div:first-child').last.text_content()=='●'
        print('bidirectional UTF-8, duplicate rejection and dot passed')
        bpage.click('#yes');expired=readout(bpage)
        shift(a,bpage,16000)
        assert a.locator('.bubble').count()==0 and bpage.locator('.bubble').count()==0
        inject(expired,a,'#receive','#chat')
        assert 'expired' in a.text_content('#status')
        assert bpage.eval_on_selector('#qr','q=>q.width')==1
        print('expiry on both screens, stale scan rejected')
        a.fill('#draft','🙂'*129);assert not a.is_enabled('#send')
        message(a,bpage,'🌷'*128)
        for p in [a,bpage]:
            p.click('#end')
            assert not p.input_value('#name') and not p.text_content('#log')
        setup(a,bpage,True)
        inject(first,bpage,'#receive','#chat')
        assert bpage.locator('.bubble').count()==0
        assert 'does not match' in bpage.text_content('#status')
        message(bpage,a,'Hello again')
        shift(a,bpage,24000);assert a.locator('.bubble').count()==1
        shift(a,bpage,23000);assert a.locator('.bubble').count()==0
        a.evaluate('window.captured=null')
        a.click('#receive')
        a.wait_for_selector('#camera')
        a.click('#cancel')
        assert a.evaluate('window.active.every(s=>!s.active)')
        bpage.fill('#draft','a draft');bpage.evaluate('window.dispatchEvent(new Event("pagehide"))')
        assert bpage.input_value('#draft')=='' and bpage.is_visible('#setup')
        assert a.evaluate('document.documentElement.scrollWidth<=innerWidth')
        assert requests==[origin,origin],requests
        assert not errors,errors
        print('512-byte message, wrong session, fixed 45s, camera cancellation, exit and no network passed')
    except Exception:
        print('errors',errors)
        for p in [a,bpage]:print(p.locator('body').inner_text()[:400])
        raise
    finally:b.close()
