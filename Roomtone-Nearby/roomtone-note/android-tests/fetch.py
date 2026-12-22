"""Optional dependencies for framework tests. Never packaged in the APK."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import subprocess,zipfile,hashlib
root=Path(__file__).resolve().parent
def fetch(line):
    digest,url=line.split()
    name=url.split('/')[-1]
    lib=root.parent/'out'/'testlib'
    target=root.parent/'out'/'sdks' if name.startswith('android-all-') else lib
    target.mkdir(parents=True,exist_ok=True)
    path=target/name
    if not path.exists():
        subprocess.run(['curl','--fail','--location','--silent','--show-error','--retry','2',url,'-o',str(path)+'.download'],check=True)
        Path(str(path)+'.download').replace(path)
    with path.open('rb') as f:
        hasher=hashlib.sha256()
        for data in iter(lambda: f.read(1024*1024),b''):hasher.update(data)
    if hasher.hexdigest()!=digest:raise RuntimeError('Digest mismatch for '+name)
    if path.suffix=='.aar':
        with zipfile.ZipFile(path) as arc:path.with_suffix('.jar').write_bytes(arc.read('classes.jar'))
with ThreadPoolExecutor(4) as pool:
    list(pool.map(fetch,(root/'dependencies.lock').read_text().splitlines()))
print('Android test libraries verified.')
