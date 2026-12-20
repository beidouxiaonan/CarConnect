"""Exact released SD8227 0.1.19 in; SPP reentry overlay out."""
from pathlib import Path
import hashlib,json,re,struct,sys,zipfile
import pool
from profile import payload,signature_entry,signing_block_present,LIBS
ROOT=Path(__file__).resolve().parent.parent
WORK=ROOT/'.private/apk-analysis/easyplay/spp-020'
OLD_VERSION='CarConnect-0.1.19-SD8227-BC03-DeviceRebuild-FirstFrame30s-AllLogs-Android4.2plus-ARMv7'
VERSION='CarConnect-0.1.20-SD8227-BC03-SPPRecovery-FirstFrame30s-AllLogs-Android4.2plus-ARMv7'
BASE=ROOT/'artifacts'/(OLD_VERSION+'.apk')
OUTPUT=ROOT/'artifacts'/(VERSION+'.apk')
BASE_HASH='a63d3397255905f1203d984d0c0db8667ea25976349ee1eae88d814b4011989b'
CODE=63
SECONDARY=['patch/'+n for n in ['EnhancementPanel','CarConnectInfo','AvDiagnostics','OemSppPause','OemTransport','AllLogsExport','OemTrace']]+['legacy/LegacyConnectionScreen','legacy/LegacySessionService']
PRIMARY=['io/github/beidouxiaonan/carconnect/startup/'+n for n in ['StartupApplication','EntryActivity','StartupLog']]

def require_base():
    assert hashlib.sha256(BASE.read_bytes()).hexdigest()==BASE_HASH,'Exact published 0.1.19 APK required'

def prepare():
    require_base();WORK.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(BASE) as z:
        for n in ['classes.dex','classes2.dex','classes3.dex']:(WORK/('base-'+n)).write_bytes(z.read(n))
    service=(ROOT/'easyplay-integration17/stubs/com/shilapi/xcertplay/legacy/LegacySessionService.java').read_text('utf-8')
    (WORK/'LegacySessionService.java').write_text(service.replace('    public abstract boolean getClosing()', '    public abstract boolean getActive();\n    public abstract boolean getClosing()'),encoding='utf-8',newline='\n')
    src=(ROOT/'easyplay-integration17/src/com/shilapi/xcertplay/patch/OemTransport.java').read_text('utf-8')
    src=src.rstrip()[:-1]+'''\n    static void reserveRebuild()throws IOException{throw new AssertionError("compile-only");}
    static void releaseRebuild(){throw new AssertionError("compile-only");}
    static long rebuildCooldownMillis(){throw new AssertionError("compile-only");}
}\n'''
    (WORK/'OemTransport.java').write_text(src,encoding='utf-8',newline='\n')

def label(s):
    return s.replace(OLD_VERSION,VERSION).replace('0.1.19','0.1.20').replace('bundle=0.1.18','bundle=0.1.20')

def transport(s):
    pkg='Lcom/shilapi/xcertplay/patch/'
    def change(a,b,count=1):
        nonlocal s
        assert s.count(a)==count,(a,s.count(a))
        s=s.replace(a,b)
    # At this one exact 0.1.19 call site, v11 is the target, v5 the binding, and v6 the Run.
    # Preserve monitor in v17 before reusing v12. The old "owned" argument in v15 is constant false.
    change('    move/from16 v15, v17','    iget-object v15, v6, '+pkg+'OemTransport$Run;->context:Landroid/content/Context;')
    change('    invoke-static/range {v13 .. v20}, '+pkg+'OemSppGate;->prepare('+pkg+'SppRelease;ZZ',
           '    move-object v12, v5\n\n    invoke-static/range {v11 .. v20}, '+pkg+'SppReentry;->prepare('+pkg+'Bc03Access$Snapshot;'+pkg+'Bc03Access;'+pkg+'SppRelease;ZLandroid/content/Context;')
    change('invoke-virtual/range {v21 .. v21}, '+pkg+'OemTransport$Owner;->close()V',
           'invoke-static/range {v21 .. v21}, '+pkg+'SppReentry;->close(Ljava/io/Closeable;)V')
    s,n=re.subn(r'invoke-virtual (\{v\d+\}), '+re.escape(pkg)+r'Bc03Access;->close\(\)V',
                 r'invoke-static \1, '+pkg+'SppReentry;->close(Ljava/io/Closeable;)V',s)
    assert n==10,n
    return s

def labels():
    for part,classes in [('secondary',SECONDARY),('primary',PRIMARY)]:
        for name in classes:
            rel=Path(('com/shilapi/xcertplay/' if part=='secondary' else '')+name+'.smali')
            s=(WORK/('original-'+part)/rel).read_text('utf-8')
            def value(m):return m[1]+json.dumps(label(json.loads(m[2])),ensure_ascii=True)
            s=re.sub(r'(?m)^(    const-string(?:/jumbo)? \w+, )(".*")$',value,s)
            if name=='patch/OemTransport':s=transport(s)
            if name=='patch/EnhancementPanel':
                hook='    invoke-static {p0}, Lcom/shilapi/xcertplay/patch/OemTransport;->startup(Landroid/content/Context;)V'
                assert s.count(hook)==1
                s=s.replace(hook,'    invoke-static {p0}, Lcom/shilapi/xcertplay/patch/LocalRestart;->launched(Landroid/content/Context;)V\n\n'+hook)
            target=WORK/('modified-'+part)/rel;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(s,encoding='utf-8',newline='\n')

def manifest(data):
    at=struct.unpack_from('<H',data,2)[0];out=bytearray(data[:at]);names=None;found=0
    while at<len(data):
        kind,header,size=struct.unpack_from('<HHI',data,at);assert size>=header and size>0
        chunk=bytearray(data[at:at+size])
        if kind==1:
            names=pool.strings(chunk);assert OLD_VERSION in names
            chunk=pool.pool_replace(chunk,{OLD_VERSION:VERSION})
        elif kind==0x102 and names[struct.unpack_from('<I',chunk,20)[0]]=='manifest':
            start,span,count=struct.unpack_from('<HHH',chunk,24)
            for n in range(count):
                p=16+start+n*span
                if names[struct.unpack_from('<I',chunk,p+4)[0]]=='versionCode':
                    assert struct.unpack_from('<I',chunk,p+16)[0]==62
                    struct.pack_into('<I',chunk,p+16,CODE);found+=1
        out+=chunk;at+=size
    assert at==len(data) and found==1;struct.pack_into('<I',out,4,len(out));return bytes(out)

def repack():
    require_base()
    with zipfile.ZipFile(BASE) as z,zipfile.ZipFile(WORK/'unsigned.apk','w',allowZip64=False) as dst:
        for info in z.infolist():
            if signature_entry(info.filename):continue
            data=z.read(info.filename)
            if info.filename in ['classes.dex','classes3.dex']:data=(WORK/('patched-'+info.filename)).read_bytes()
            elif info.filename=='AndroidManifest.xml':data=manifest(data)
            elif info.filename=='assets/easyplay/about.html':
                data=data.decode('utf-8').replace(OLD_VERSION,VERSION).replace('</p>','</p><p>0.1.20 支持只重启应用并保留设置，等待原车确认 SPP 释放，适配同一部手机快速回连。实车效果待验证。</p>',1).encode('utf-8')
            elif info.filename=='assets/easyplay/releases.json':
                entries=json.loads(data);entries.insert(0,{'versionCode':CODE,'versionName':VERSION,'publishedAt':'2026-12-20','notesHtml':'<p>新增仅重启 CarConnect、可选单次释放、延迟复查及关闭异常处理。修正 BC03 1.7.9 快速回连判断。持续占用时仍暂停，实车待验证。</p>'});data=json.dumps(entries,ensure_ascii=False,indent=2).encode('utf-8')
            item=zipfile.ZipInfo(info.filename,(2026,12,20,0,0,0));item.compress_type=info.compress_type;dst.writestr(item,data)

def audit():
    require_base();before,after=payload(BASE),payload(OUTPUT);assert before.keys()==after.keys()
    changed={k for k in before if before[k]!=after[k]}
    assert changed=={'AndroidManifest.xml','classes.dex','classes3.dex','assets/easyplay/about.html','assets/easyplay/releases.json'},changed
    assert after['AndroidManifest.xml']==manifest(before['AndroidManifest.xml'])
    assert not signing_block_present(OUTPUT)
    assert json.loads(after['assets/easyplay/releases.json'])[0]['versionName']==VERSION
    assert all(after[k][:5]==b'\x7fELF\x01' and int.from_bytes(after[k][18:20],'little')==40 for k in LIBS)
    for entry in ('classes.dex','classes3.dex'):
        assert after[entry]==(WORK/('patched-'+entry)).read_bytes()
    assert b'0.1.20-SD8227' in after['classes.dex'] and VERSION.encode('ascii') in after['classes3.dex']
    assert {k for k in after if k.startswith('lib/')}==LIBS
    assert all(after[k][:8]==b'dex\n035\0' for k in after if k.endswith('.dex'))
    with zipfile.ZipFile(OUTPUT) as z:
        assert all(i.extract_version<=20 for i in z.infolist())
        sf=[n for n in z.namelist() if n.endswith('.SF')];assert len(sf)==1
        assert b'X-Android-APK-Signed:' not in z.read(sf[0])
    sha=hashlib.sha256(OUTPUT.read_bytes()).hexdigest()
    OUTPUT.with_suffix('.apk.sha256').write_text(sha+'  '+OUTPUT.name+'\n',encoding='ascii')
    report={'profile':'sd8227-spp-recovery-020-test','baseSha256':BASE_HASH,'apkSha256':sha,'apkBytes':OUTPUT.stat().st_size,'versionCode':CODE,'minSdk':17,'changedEntries':sorted(changed),'unchangedNativeAndCoreResources':True,'v1Only':True,'newRecoveryScope':'local restart, passive recheck and optional one-shot indexed recovery on supported BC03 profiles, full rebuild only on verified 1.7.9','hardwareValidation':'pending'}
    OUTPUT.with_suffix('.audit.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(json.dumps(report,ensure_ascii=False,indent=2))

if __name__=='__main__':globals()[sys.argv[1]]()
