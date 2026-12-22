from pathlib import Path
root=Path(__file__).resolve().parent
html=(root/'page.html').read_text()
for name,src in [('STYLES','style.css'),('WIRE','wire.mjs'),('SCRIPT','demo.js')]:
    data=(root/src).read_text().replace('export class Wire','class Wire')
    html=html.replace('/*'+name+'*/',data)
(root.parent/'Roomtone-iPhone.html').write_text(html)
