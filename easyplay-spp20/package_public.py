"""Package only owned sources needed by the incremental SPP recovery build."""
from pathlib import Path
import hashlib,zipfile
ROOT=Path(__file__).resolve().parent.parent
OUT=ROOT/'artifacts/CarConnect-0.1.20-SD8227-BC03-SPPRecovery-patch-source.zip'

def package():
    files=[]
    module=ROOT/'easyplay-spp20'
    for p in module.rglob('*'):
        if p.is_file() and p.suffix in {'.java','.py','.ps1','.md'} and '__pycache__' not in p.parts:files.append(p)
    for folder in ['easyplay-integration17/'+n for n in ('src','stubs','test','first-frame-test','first-frame-test-stubs')]:
        files+=list((ROOT/folder).rglob('*.java'))
    license=ROOT/'LICENSE'
    if not license.exists():license=ROOT/'.private/publication/carconnect-oem-spp-cleanup/LICENSE'
    with zipfile.ZipFile(OUT,'w',zipfile.ZIP_DEFLATED) as z:
        for p in sorted(set(files)):
            name=p.relative_to(ROOT).as_posix()
            assert not any(s in name.split('/') for s in ['.private','.tooling','__pycache__'])
            info=zipfile.ZipInfo(name,(2026,12,20,0,0,0));info.compress_type=zipfile.ZIP_DEFLATED;z.writestr(info,p.read_bytes())
        if license.exists():z.writestr('LICENSE',license.read_bytes())
    sha=hashlib.sha256(OUT.read_bytes()).hexdigest()
    OUT.with_suffix('.zip.sha256').write_text(sha+'  '+OUT.name+'\n',encoding='ascii')
    print(str(OUT));print(sha);print('Owned source files:',len(set(files)))
if __name__=='__main__':package()
