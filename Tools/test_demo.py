"""Exercise the demo page in Chromium with networking off."""
from pathlib import Path
import os
from playwright.sync_api import sync_playwright

page_url = (Path(__file__).resolve().parents[1] / 'docs/demo.html').as_uri()
shots = os.environ.get('ROOMTONE_SCREEN_DIR')

with sync_playwright() as play:
    browser = play.chromium.launch(executable_path=os.environ.get('CHROMIUM', '/usr/bin/chromium'))
    for width in (320, 390, 1024):
        context = browser.new_context(viewport={'width': width, 'height': 844}, offline=True)
        page = context.new_page()
        errors = []
        page.on('pageerror', lambda e: errors.append(str(e)))
        page.on('console', lambda line: errors.append(line.text) if line.type == 'error' else None)
        page.goto(page_url)
        host, guest = page.locator('.phone').nth(0), page.locator('.phone').nth(1)

        def shot(name):
            assert page.evaluate('document.documentElement.scrollWidth <= innerWidth'), (width, name)
            if shots: page.screenshot(path=f'{shots}/{width}-{name}.png', full_page=True)

        shot('setup')
        host.get_by_role('button', name='Create room').click()
        host.get_by_text('Waiting for someone to join').wait_for()
        guest.get_by_label('Password').fill('oak')
        guest.get_by_role('button', name='Join room').click()
        guest.get_by_text('That password doesn’t match this room.').wait_for()
        host.get_by_text('Someone tried to join').wait_for()
        guest.get_by_label('Password').fill('pine')
        guest.get_by_role('button', name='Join room').click()
        host.get_by_text('Connected to Arun').wait_for()
        guest.get_by_text('Connected to Sana').wait_for()
        host.get_by_label('Message from').fill('Are you at the campsite?')
        host.get_by_label('Message from').press('Enter')
        guest.get_by_text('Are you at the campsite?').wait_for()
        guest.get_by_label('Message from').fill('<b>Yes</b>, by the fire')
        guest.get_by_role('button', name='Send').click()
        host.get_by_text('<b>Yes</b>, by the fire').wait_for()
        shot('chat')
        page.get_by_role('button', name='Move the phones apart').click()
        host.get_by_text('Connected to Arun, weak signal').wait_for()
        guest.get_by_text('The signal is getting weak.').wait_for()
        host.get_by_text('Arun is out of range. Move closer').wait_for()
        guest.get_by_text('Sana is out of range. Move closer').wait_for()
        host.get_by_label('Message from').fill('Save me a seat')
        host.get_by_label('Message from').press('Enter')
        page.wait_for_timeout(600)
        assert guest.get_by_text('Save me a seat').count() == 0
        shot('apart')
        page.get_by_role('button', name='Bring the phones back').click()
        guest.get_by_text('Save me a seat').wait_for()
        assert host.get_by_text('Delivered', exact=True).count() == 2
        assert host.get_by_text('out of range').count() == 0
        host.get_by_role('button', name='Leave').click()
        guest.get_by_text('Sana closed the room.').wait_for()
        host.get_by_role('button', name='Create room').wait_for()
        guest.get_by_role('button', name='Leave').click()
        assert guest.get_by_label('Room name').input_value() == 'blue tent'
        assert not errors, errors
        print('PASS', width, 'px')
        context.close()
    browser.close()
