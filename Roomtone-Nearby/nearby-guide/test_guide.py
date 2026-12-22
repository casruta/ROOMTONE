"""Test the unpacked offline guide, without a network connection or physical radios."""
from pathlib import Path
from playwright.sync_api import sync_playwright
import os
source=Path(__file__).resolve().parent.parent/'Roomtone-Nearby.html'
with sync_playwright() as play:
    browser=play.chromium.launch(executable_path=os.environ.get('CHROMIUM','/usr/bin/chromium'))
    for width in (320,390,1080):
        ctx=browser.new_context(offline=True,viewport={'width':width,'height':920})
        page=ctx.new_page();errors=[];requests=[]
        page.on('pageerror',lambda e:errors.append(str(e)))
        page.on('request',lambda r:requests.append(r.url))
        page.on('console',lambda e: errors.append(e.text) if e.type=='error' else None)
        page.route('https://roomtone.test/',lambda route:route.fulfill(body=source.read_bytes(),content_type='text/html'))
        page.clock.install()
        page.goto('https://roomtone.test/')
        page.set_default_timeout(3000)
        click=page.click;text=page.text_content;fill=page.fill
        def check():
            assert not errors,errors
            assert page.evaluate('document.documentElement.scrollWidth<=innerWidth'),(width,page.evaluate('document.documentElement.scrollWidth'))
        def snap(name):
            check();page.screenshot(path=f'nearby-{width}-{name}.png',full_page=True)
        def tab(id):
            click(f'nav button[data-tab={id}]')
            page.wait_for_selector('#'+id,state='visible')
            check()
        assert page.locator('#live').get_attribute('open') is not None,errors
        click('#toggle0');assert text('#status1')=='Signal seen'
        snap('signals');tab('notes');snap('notes')
        fill('#aName','Anna');fill('#bName','Anna');fill('#room','029573');click('#meet')
        assert 'different' in text('#joinError')
        fill('#bName','Leo');click('#meet')
        page.wait_for_selector('#accept',state='visible')
        assert text('#leftCode')==text('#rightCode') and len(text('#leftCode'))==7
        assert page.input_value('#room')==''
        snap('compare')
        click('#accept');page.wait_for_selector('#draft0')
        assert page.is_disabled('#send0')
        fill('#draft0','💡'*41);assert page.is_disabled('#send0')
        fill('#draft0','Meet at the café?');assert page.is_enabled('#send0')
        click('#skipAck');click('#send0')
        page.wait_for_function('document.querySelector("#inText1").textContent==="Meet at the café?"')
        assert 'Awaiting' in text('#outStatus0')
        click('#reply1 button:nth-child(2)')
        page.wait_for_function('document.querySelector("#inText0").textContent==="Yes"')
        assert 'Received' in text('#outStatus0')
        snap('exchange')
        page.clock.run_for(15500)
        assert text('#outText0')=='—' and text('#inText0')=='—' and text('#outText1')=='—' and text('#inText1')=='—'
        click('#skipAck');click('#reply0 button:first-child')
        page.wait_for_function('document.querySelector("#inText1").textContent==="Here"')
        page.clock.run_for(9300);assert 'unknown' in text('#outStatus0')
        tab('range')
        assert not page.locator('#draft0').count()
        assert page.input_value('#aName')==''
        fill('#seen0','10');fill('#fit0','8');fill('#seen1','0');fill('#fit1','0');assert 'Only one' in text('#interpret')
        fill('#seen1','10');fill('#fit1','9');assert 'every burst' in text('#interpret')
        snap('range')
        fill('#fit1','11');assert 'whole' in text('#summary1')
        click('#resetTest');assert page.input_value('#fit0')==''
        tab('evidence')
        page.select_option('#samplePeriod','3000')
        assert '900 receipts' in text('#receiptCases')
        assert '0 / 780 correct' in text('#sampleBars')
        snap('evidence')
        page.select_option('#samplePeriod','5000')
        assert '1600 receipts' in text('#receiptCases')
        tab('notes')
        fill('#aName','Anna');fill('#bName','Leo');fill('#room','945104');click('#meet')
        page.wait_for_selector('#accept',state='visible')
        page.clock.run_for(91000);assert page.is_visible('#join') and 'expired' in text('#joinError')
        tab('signals')
        assert text('#status1')=='Listening'
        page.evaluate('''()=>{for(let im of document.querySelectorAll("img")){im.loading="eager"}}''')
        page.wait_for_function('Array.from(document.images).every(i=>i.naturalWidth===390)')
        assert len(requests)==1,requests
        check()
        print(width,'passed',flush=True);ctx.close()
    browser.close()
