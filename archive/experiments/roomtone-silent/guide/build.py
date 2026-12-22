from pathlib import Path
from base64 import b64encode
root=Path(__file__).resolve().parents[1]
page=(root/'guide/field-guide.html').read_text()
for frame in ('setup','confirm','dot'):
    url='data:image/png;base64,'+b64encode((root/'out/frames'/(frame+'.png')).read_bytes()).decode()
    page=page.replace('@@'+frame+'@@',url)
(root/'out/Roomtone-Guide.html').write_text(page)
