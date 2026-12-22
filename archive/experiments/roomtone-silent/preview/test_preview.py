"""Run with Playwright for Python and Chromium. The page is served from memory in an offline context."""
from playwright.sync_api import sync_playwright
from pathlib import Path
import os
art=Path(__file__).resolve().parent/'Roomtone-Silent.html'
screens=os.getenv('ROOMTONE_FRAMES')
def shot(page,name):
    if screens: page.screenshot(path=str(Path(screens)/(name+'.png')),full_page=True)
def exercise(b,w,h,fixed):
    c=b.new_context(viewport={'width':w,'height':h},offline=True)
    page=c.new_page()
    errors=[]; requests=[]
    page.on('pageerror',lambda e:errors.append(str(e)))
    page.on('request',lambda r:requests.append(r.url))
    page.set_default_timeout(2400)
    url='https://roomtone.test/'
    page.route(url,lambda r:r.fulfill(content_type='text/html',body=art.read_bytes()))
    page.clock.install()
    page.goto(url)
    page.clock.pause_at(page.evaluate('Date.now()+1000')/1000)
    mobile=w<=720
    p0,p1=page.locator('#phone0'),page.locator('#phone1')
    def btn(panel,s):
        panel.get_by_role('button',name=s,exact=True).click()
    def choose(n):
        if mobile: page.click('#tab'+str(n))
    def checkwidth():
        assert page.evaluate('document.documentElement.scrollWidth <= innerWidth')
    shot(page,'layout-'+str(w));checkwidth()
    btn(p0,'Wait');assert 'Use 1' in p0.inner_text()
    page.fill('#name0','Taylor')
    btn(p0,'Wait')
    page.fill('#name1','Kai')
    if fixed:btn(p1,'Always 45 sec')
    btn(p1,'Join')
    assert p0.locator('.code').text_content()==p1.locator('.code').text_content()
    shot(page,'verify-'+str(w));checkwidth()
    btn(p0,'Names and digits match')
    assert page.locator('.compose').count()==0
    btn(p1,'Names and digits match')
    p0.locator('input').fill('🙂'*129)
    assert not p0.locator('.compose button').is_enabled()
    p0.locator('input').fill('Meet at the east door?')
    p0.locator('input').press('Enter')
    choose(1);btn(p1,'Yes')
    p1.locator('input').fill("I'll be there in two minutes.")
    btn(p1,'Send');choose(0)
    btn(p0,'Send shared dot')
    assert p1.locator('.bubble').count()==4
    assert p0.locator('.bubble').count()==4
    checkwidth()
    shot(page,'preview-'+str(w))
    page.clock.fast_forward(14800)
    assert p0.locator('.bubble').count()==4
    p0.locator('input').fill(('we '*40).strip());btn(p0,'Send')
    page.clock.fast_forward(520)
    if fixed:
        assert p0.locator('.bubble').count()==5
        page.clock.fast_forward(30000)
    for panel in (p0,p1):assert panel.locator('.bubble').count()==1
    page.clock.fast_forward(14100 if fixed else 24100)
    for panel in (p0,p1):assert panel.locator(".bubble").count()==1
    page.clock.fast_forward(750)
    for panel in (p0,p1):assert panel.locator('.bubble').count()==0
    p0.locator('input').fill('clear-me')
    btn(p0,'No')
    page.click('#reset')
    assert page.locator('.bubble').count()==0
    assert page.input_value('#name0')==''
    assert page.input_value('#name1')==''
    assert not errors,errors
    assert requests==[url],requests
    print(w,'x',h,'fixed' if fixed else 'adaptive','passed')
    c.close()
with sync_playwright() as p:
    browser=p.chromium.launch(executable_path=os.getenv('CHROMIUM','/usr/bin/chromium'))
    for w,h,f in [(1180,850,False),(375,812,True),(320,640,False),(768,940,True)]:
        exercise(browser,w,h,f)
    browser.close()
