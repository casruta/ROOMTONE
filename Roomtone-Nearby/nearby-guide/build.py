"""Assemble the offline guide from the tested demo, native screenshots and measured software results."""
from pathlib import Path
import base64, csv, json, re, html
desk=Path(__file__).resolve().parent
root=desk.parent
read=lambda name:(desk/name).read_text(encoding='utf-8')
page=(root/'Roomtone-Presence.html').read_text(encoding='utf-8')
extra=read('panels.html')
def frames(kind,pairs):
    out=[]
    for name,caption in pairs:
        data=(desk/'screens'/(kind+'-'+name+'.png')).read_bytes()
        image=base64.b64encode(data).decode('ascii')
        c=html.escape(caption)
        out.append(f'<figure><img width="390" height="800" loading="lazy" alt="{c}" src="data:image/png;base64,{image}"><figcaption>{c}</figcaption></figure>')
    return ''.join(out)
extra=extra.replace('{{presence_frames}}',frames('presence',[
    ('setup','Use matching names in opposite order.'),
    ('aware','A matching announcement was detected.'),
    ('yes','The two bursts matched Yes.')]))
extra=extra.replace('{{note_frames}}',frames('note',[
    ('compare','Compare the numbers in person. Yours will differ from this example.'),
    ('arrived','Each text has its own countdown. You can mute taps on either phone.'),
    ('unknown','An absent receipt leaves delivery uncertain.')]))
extra=extra.replace('{{range_frames}}',frames('presence',[
    ('announcing','Begin with a single manual signal.'),
    ('range','All ten were seen. Eight had enough reports to measure.'),
    ('rejected','One missing burst caused a failed check.')]))
def rows(path):
    with (desk/'data'/path).open() as f:
        return [[int(x) if x.isdecimal() else x for x in row] for row in list(csv.reader(f))[1:]]
extra=extra.replace('{{fault_table}}',''.join('<tr>'+''.join('<td>'+str(x)+'</td>' for x in row[:2]+row[5:])+'</tr>' for row in rows('last-burst.csv')))
extra=re.sub(r'<a href="https:', '<a rel="noopener noreferrer" target="_blank" href="https:',extra)
logic=read('panel.js').replace('{{timing_data}}',json.dumps(rows('timing.csv'))).replace('{{receipt_data}}',json.dumps(rows('notes.csv')))
wire=read('wire.mjs').replace('export class Wire','class Wire')
page=page.replace("default-src 'none';","default-src 'none'; img-src data:;").replace('Can silence carry a letter?</title>','Nearby experiments</title>')
page=page.replace('</style>',read('extra.css')+'</style>')
page=page.replace('</header>','</header>'+read('nav.html')+'<section id="signals">',1)
page=page.replace('</main>',extra+'</main>',1)
page=page.replace('</body>', '<script>\n'+wire+'\n'+logic+'\n</script></body>',1)
assert '{{' not in page
dest=root/'Roomtone-Nearby.html'
dest.write_text(page,encoding='utf-8')
print(dest.name,dest.stat().st_size,'bytes')
