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
        assert '15 s per text' in text('#time')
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
        p.wait_for_selector('#thread1 .incoming')
        assert text('#thread1 .incoming p')=='Meet at the café?'
        assert 'Received by phone' in text('#thread0 .mine .tiny')
        assert 'New · Tap' in text('#thread1 .incoming .tiny')
        click('#quick1 button:nth-child(2)')
        p.wait_for_selector('#thread0 .incoming')
        assert text('#thread0 .incoming p')=='Yes'
        check('notes')
        run(15400);assert not p.locator('#chat .note').count() and 'Meet at the café?' not in p.text_content('body')
        p.fill('#draft0','a '*79+'a');click('#send0');p.wait_for_selector('#thread1 .incoming')
        assert len(text('#thread1 .incoming p'))==159
        check('long')
        run(15300);assert not p.locator('#chat .note').count()
        click('#summary0');assert '2/2' in text('#summary0')
        click('#clear0');assert '0/0' in text('#summary0')
        click('#ok0');p.wait_for_selector('#thread1 .incoming');assert text('#thread1 .incoming p')=='OK'
        assert '1/1' in text('#summary0') and '3 received' in p.text_content('#count1')
        check('check')
        p.fill('#draft0','Unsent text')
        click('[data-page=install]');assert not p.locator('#draft0').count();check('install')
        click('[data-page=notes]');assert p.input_value('#host')==''
        click('#long');assert p.get_attribute('#long','aria-pressed')=='true'
        p.fill('#host','Sana');p.fill('#guest','Arun');p.fill('#room','007011');click('#meet')
        p.wait_for_selector('#confirm0');assert '35 s per text' in text('#time')
        click('#confirm0');click('#confirm1');p.wait_for_selector('#draft0')
        def send_zero():
            p.fill('#draft0','Door on your left');click('#send0')
            p.wait_for_function('document.querySelector("#draft0").value===""')
        send_zero()
        assert 'New · Tap' in text('#thread1 .incoming .tiny') and 'Tap' not in text('#thread0 .mine .tiny')
        run(3100);click('#tap1');send_zero()
        assert p.locator('#thread1 .incoming p').all_text_contents()==['Door on your left']*2
        assert 'Tap' not in text('#thread1') and 'New' in text('#thread1')
        click('#quick1 button:first-child');p.wait_for_selector('#thread0 .incoming')
        assert 'New · Tap' in text('#thread0 .incoming .tiny')
        check('overlap')
        run(15500);assert p.locator('#chat .note').count()==6
        run(16800);assert p.locator('#chat .note').count()==4
        run(3600);assert p.locator('#chat .note').count()==0 and 'Door on your left' not in p.text_content('#chat')
        p.clock.fast_forward(228000)
        assert p.is_disabled('#quick0 button:first-child') and 'closing' in text('#state')
        p.fill('#draft1','Undelivered');assert p.is_disabled('#send1')
        p.clock.fast_forward(35000)
        assert p.is_visible('#setup') and not p.locator('#draft1').count() and not p.text_content('#chat')
        assert p.get_attribute('#short','aria-pressed')=='true'
        p.fill('#host','Sana');p.fill('#guest','Arun');p.fill('#room','007011');click('#meet')
        p.wait_for_selector('#confirm0');p.clock.fast_forward(91_000)
        assert 'expired' in text('#joinError') and not text('#digits0')
        p.fill('#host','Sana');p.fill('#guest','Arun');p.fill('#room','007011');click('#meet')
        p.wait_for_selector('#confirm0');click('#confirm0');click('#confirm1');p.wait_for_selector('#draft0')
        assert text('#tap1')=='Taps on'
        send_zero();click('#end')
        assert not p.text_content('#chat') and not text('#digits1') and not p.input_value('#room')
        check('done')
        ctx.close()
        print('PASS',width,'px, no external requests',flush=True)
    ctx,p,check=context(browser,390,False)
    assert p.is_visible('#install') and not p.is_visible('#signals')
    check('without-js');ctx.close();print('PASS static guide')
    browser.close()
