"""Exercise the single-file demo without an internet connection or radios."""
from pathlib import Path
import os
from playwright.sync_api import sync_playwright

html=(Path(__file__).resolve().parents[1]/'Roomtone-iPhone.html').read_bytes()
target='https://roomtone.test/'
def context(browser,width,scripts=True):
    ctx=browser.new_context(viewport={'width':width,'height':844},java_script_enabled=scripts,offline=True)
    page=ctx.new_page()
    errors=[];requests=[]
    page.on('pageerror',lambda error:errors.append(str(error)))
    page.on('console',lambda line:errors.append(line.text) if line.type=='error' else None)
    page.on('request',lambda request: requests.append(request.url))
    page.route(target,lambda route:route.fulfill(body=html,content_type='text/html'))
    if scripts:page.clock.install()
    page.goto(target)
    page.set_default_timeout(3500)
    def check(step):
        assert not errors,errors
        assert requests==[target],requests
        assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"),(width,step)
        where=os.environ.get('ROOMTONE_SCREEN_DIR')
        if where:page.screenshot(path=str(Path(where)/f'{width}-{step}.png'),full_page=True)
    return ctx,page,check

with sync_playwright() as play:
    browser=play.chromium.launch(executable_path=os.environ.get('CHROMIUM','/usr/bin/chromium'))
    for width in (320,390,620,1024):
        ctx,p,check=context(browser,width)
        click=p.click;text=p.inner_text;run=p.clock.run_for
        assert p.is_visible('#notes')
        check('start')
        click('[data-page=signals]');check('initial')
        click('#manual0');assert text('#signal1')=='Signal seen'
        click('#manual0');run(1500);assert text('#signal1')=='Signal seen'
        run(700);assert text('#signal1')=='Quiet so far'
        click('#manual1');assert text('#signal0')=='Signal seen'
        check('manual')
        click('#reset');click('#launch');run(4800);assert text('#result1').startswith('Read B')
        click('#drop');click('#launch');run(4800);assert text('#result1').startswith('Read A')
        check('missed')
        p.select_option('#method','Checked');click('#launch');run(11000)
        assert 'didn’t fit' in text('#result1')
        click('#drop');p.select_option('#method','Words');click('#launch');run(5350)
        assert text('#result1').startswith('Read Here')
        run(15500);assert text('#result1')=='No pattern yet'
        p.select_option('#method','Morse');click('#launch');run(4500);assert text('#result1').startswith('Read A')
        click('[data-page=notes]');check('setup')
        p.fill('#host','Sana');p.fill('#guest','sana');p.fill('#room','029573');click('#meet')
        assert 'different' in text('#joinError')
        p.fill('#guest','Arun');click('#meet');p.wait_for_selector('#confirm0')
        assert p.input_value('#room')=='' and text('#digits0')==text('#digits1') and len(text('#digits0'))==7
        click('#confirm0');assert not p.is_visible('#chat');check('confirm')
        click('#confirm1');p.wait_for_selector('#draft0')
        p.fill('#draft0','Keep me')
        for value in ['💡'*41,'x'*161,'x'*50000,'x'*75000]:
            p.fill('#draft0',value)
            assert p.is_disabled('#send0') and p.input_value('#draft0')=='Keep me'
            assert p.is_visible('#review0')
            click('#review0');assert p.is_enabled('#send0')
        for value in ['é'*80,'🌳'*40,'x'*160]:
            p.fill('#draft0',value);assert p.is_enabled('#send0') and text('#bytes0')=='160 / 160 bytes'
        p.fill('#draft0','Meet at the café?');click('#send0')
        p.wait_for_function('document.querySelector("#inBody1").textContent==="Meet at the café?"')
        assert 'Received by phone' in text('#outMeta0')
        click('#quick1 button:nth-child(2)')
        p.wait_for_function('document.querySelector("#inBody0").textContent==="Yes"')
        check('notes')
        run(15400);assert all(text(f'#{where}Body{i}')=='—' for where in ('in','out') for i in [0,1])
        p.fill('#draft0','a '*79+'a');click('#send0');p.wait_for_function('document.querySelector("#inBody1").textContent.length===159')
        check('long')
        run(15200);assert text('#inBody1')!='—'
        run(11200);assert text('#inBody1')=='—'
        click('#summary0');assert '2/2' in text('#summary0')
        click('#clear0');assert '0/0' in text('#summary0')
        click('#ok0');p.wait_for_function('document.querySelector("#inBody1").textContent==="OK"')
        assert '1/1' in text('#summary0') and '3 received' in p.text_content('#count1')
        check('check')
        p.fill('#draft0','Unsent text')
        click('[data-page=install]');assert not p.locator('#draft0').count();check('install')
        click('[data-page=notes]');assert p.input_value('#host')==''
        p.fill('#host','Sana');p.fill('#guest','Arun');p.fill('#room','007011');click('#meet')
        p.wait_for_selector('#confirm0');p.clock.fast_forward(91_000)
        assert 'expired' in text('#joinError') and not text('#digits0')
        check('done')
        ctx.close()
        print('PASS',width,'px, no external requests',flush=True)
    ctx,p,check=context(browser,390,False)
    assert p.is_visible('#install') and not p.is_visible('#signals')
    check('without-js');ctx.close();print('PASS static guide')
    browser.close()
