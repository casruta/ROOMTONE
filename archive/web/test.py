"""Offline test of the historical web prototype with a synthetic audio input."""
import base64
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import wave

from playwright.sync_api import sync_playwright

root = Path(__file__).resolve().parent
generator = """
const encode = Function(require('fs').readFileSync('modem.js','utf8') + ';return encodeSound')();
const data = encode(new TextEncoder().encode('Hello 42'), 48000);
const pcm = Buffer.alloc(2 * data.length);
data.forEach((value, i) => pcm.writeInt16LE(Math.round(32767 * value), 2 * i));
process.stdout.write(pcm);
"""
with TemporaryDirectory() as folder, sync_playwright() as p:
 sample = Path(folder) / 'sample.wav'
 with wave.open(str(sample), 'wb') as output:
  output.setparams((1, 2, 48000, 0, 'NONE', 'not compressed'))
  output.writeframes(bytes(48000))
  output.writeframes(subprocess.check_output(['node', '-e', generator], cwd=root))
  output.writeframes(bytes(48000))
 b=p.chromium.launch(executable_path=os.environ.get('CHROMIUM','/usr/bin/chromium'),args=['--mute-audio','--use-fake-ui-for-media-stream','--use-fake-device-for-media-stream',f'--use-file-for-fake-audio-capture={sample}'])
 c=b.new_context(viewport={'width':375,'height':812},offline=True)
 page=c.new_page()
 errors=[]
 page.on('pageerror',lambda e:errors.append(str(e)))
 page.on('console',lambda msg: print(msg.text[:150]) if msg.type=='error' else None)
 page.route("https://roomtone.test/",lambda r:r.fulfill(content_type="text/html",body=(root/'Roomtone.html').read_text()))
 page.goto("https://roomtone.test/")
 page.set_default_timeout(3000)
 for s in ['Hi!','Olá 🌍 你好','a'*500,'<b>Test</b>']:
  page.click('#send');page.fill('#draft',s);page.click('#show')
  data=page.eval_on_selector('#qr','x=>x.toDataURL()')
  page.click('#receive')
  page.set_input_files('#photo',{'name':'test.png','mimeType':'image/png','buffer':base64.b64decode(data.split(',')[1])})
  page.wait_for_selector('#result')
  assert page.text_content('#result')==s
 print('QR round trips passed')
 page.click('#listen');page.get_by_text("Listening · Play",exact=False).wait_for()
 page.wait_for_selector('#result',timeout=9000)
 assert page.text_content('#result')=='Hello 42'
 page.click('#reply');assert page.input_value('#draft')==''
 print('microphone decoded Hello 42')
 page.click('#receive');page.click('#listen');page.click('#stop')
 page.click('#send');page.fill('#draft','Hi');page.click('#play')
 page.get_by_text("Playback complete",exact=False).wait_for()
 assert not errors,errors
 print('mic start/stop, playback passed')
 b.close()
