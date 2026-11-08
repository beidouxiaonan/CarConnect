"""Exact released SD8227 0.1.18 in; manually triggered connection-rebuild overlay out."""
from pathlib import Path
import hashlib,json,re,struct,sys,zipfile
import pool
from profile import payload,signature_entry,signing_block_present,LIBS
ROOT=Path(__file__).resolve().parent.parent
WORK=ROOT/'.private/apk-analysis/easyplay/rebuild-019'
OLD_VERSION='CarConnect-0.1.18-SD8227-Unified-BC03-FirstFrame30s-AllLogs-Android4.2plus-ARMv7'
VERSION='CarConnect-0.1.19-SD8227-BC03-DeviceRebuild-FirstFrame30s-AllLogs-Android4.2plus-ARMv7'
BASE=ROOT/'artifacts'/(OLD_VERSION+'.apk')
OUTPUT=ROOT/'artifacts'/(VERSION+'.apk')
BASE_HASH='84c561306b862079da12a6c3a9831c7af30d590b90098695f5f22d73d77deb5f'
CODE=62
SECONDARY=['patch/'+n for n in ['EnhancementPanel','CarConnectInfo','AvDiagnostics','OemSppPause','OemTransport','AllLogsExport','OemTrace']]+['legacy/LegacyConnectionScreen','legacy/LegacySessionService']
PRIMARY=['io/github/beidouxiaonan/carconnect/startup/'+n for n in ['StartupApplication','EntryActivity','StartupLog']]

def require_base():
    assert hashlib.sha256(BASE.read_bytes()).hexdigest()==BASE_HASH,'Exact published 0.1.18 APK required'

def prepare():
    require_base();WORK.mkdir(parents=True,exist_ok=True)
    with zipfile.ZipFile(BASE) as z:
        for n in ['classes.dex','classes2.dex','classes3.dex']:(WORK/('base-'+n)).write_bytes(z.read(n))
    src=(ROOT/'easyplay-integration17/src/com/shilapi/xcertplay/patch/OemTransport.java').read_text('utf-8')
    src=src.rstrip()[:-1]+'''\n    static void reserveRebuild()throws IOException{throw new AssertionError("compile-only");}
    static void releaseRebuild(){throw new AssertionError("compile-only");}
    static long rebuildCooldownMillis(){throw new AssertionError("compile-only");}
}\n'''
    (WORK/'OemTransport.java').write_text(src,encoding='utf-8',newline='\n')

def label(s):
    return s.replace(OLD_VERSION,VERSION).replace('CarConnect 0.1.18','CarConnect 0.1.19').replace('CarConnect 0.1.16','CarConnect 0.1.19').replace('0.1.18-SD8227','0.1.19-SD8227')

def labels():
    for part,classes in [('secondary',SECONDARY),('primary',PRIMARY)]:
        for name in classes:
            rel=Path(('com/shilapi/xcertplay/' if part=='secondary' else '')+name+'.smali')
            s=(WORK/('original-'+part)/rel).read_text('utf-8')
            def value(m):return m[1]+json.dumps(label(json.loads(m[2])),ensure_ascii=True)
            s=re.sub(r'(?m)^(    const-string(?:/jumbo)? \w+, )(".*")$',value,s)
            if name=='patch/OemTransport':s+='''
.method static reserveRebuild()V
    .registers 4
    sget-object v0, Lcom/shilapi/xcertplay/patch/OemTransport;->opening:Ljava/util/concurrent/atomic/AtomicBoolean;
    const/4 v1, 0x0
    const/4 v2, 0x1
    invoke-virtual {v0, v1, v2}, Ljava/util/concurrent/atomic/AtomicBoolean;->compareAndSet(ZZ)Z
    move-result v3
    if-eqz v3, :rebuild_busy
    sget-object v3, Lcom/shilapi/xcertplay/patch/OemTransport;->current:Lcom/shilapi/xcertplay/patch/OemTransport$Owner;
    if-eqz v3, :rebuild_acquired
    iget-object v3, v3, Lcom/shilapi/xcertplay/patch/OemTransport$Owner;->closed:Ljava/util/concurrent/atomic/AtomicBoolean;
    invoke-virtual {v3}, Ljava/util/concurrent/atomic/AtomicBoolean;->get()Z
    move-result v3
    if-nez v3, :rebuild_acquired
    invoke-virtual {v0, v1}, Ljava/util/concurrent/atomic/AtomicBoolean;->set(Z)V
    :rebuild_busy
    new-instance v0, Ljava/io/IOException;
    const-string v1, "旧连接或复查仍在运行，请等待退出后再重建"
    invoke-direct {v0, v1}, Ljava/io/IOException;-><init>(Ljava/lang/String;)V
    throw v0
    :rebuild_acquired
    return-void
.end method

.method static releaseRebuild()V
    .registers 2
    sget-object v0, Lcom/shilapi/xcertplay/patch/OemTransport;->opening:Ljava/util/concurrent/atomic/AtomicBoolean;
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Ljava/util/concurrent/atomic/AtomicBoolean;->set(Z)V
    return-void
.end method

.method static rebuildCooldownMillis()J
    .registers 3
    sget-object v0, Lcom/shilapi/xcertplay/patch/OemTransport;->retry:Lcom/shilapi/xcertplay/patch/OemSppGate$RetryWindow;
    invoke-static {}, Ljava/lang/System;->nanoTime()J
    move-result-wide v1
    invoke-virtual {v0, v1, v2}, Lcom/shilapi/xcertplay/patch/OemSppGate$RetryWindow;->remainingMillis(J)J
    move-result-wide v1
    return-wide v1
.end method
'''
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
                    assert struct.unpack_from('<I',chunk,p+16)[0]==61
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
                data=label(data.decode('utf-8')).replace('</p>','</p><p>0.1.19：新增 BC03 1.7.9 手动完整连接重建；保留手机与设置，确认释放后按保存地址回连。尚需实车验证。</p>',1).encode('utf-8')
            elif info.filename=='assets/easyplay/releases.json':
                entries=json.loads(data);entries.insert(0,{'versionCode':CODE,'versionName':VERSION,'publishedAt':'2026-11-08','notesHtml':'<p>新增手动完整连接重建（已核对 BC03 1.7.9 样本），保留 SD8227 启动兼容及 30 秒首帧/音频/全屏/方向盘/全部日志。测试版，未保证持续 SPP 占用已解决。</p>'});data=json.dumps(entries,ensure_ascii=False,indent=2).encode('utf-8')
            item=zipfile.ZipInfo(info.filename,(2026,11,8,0,0,0));item.compress_type=info.compress_type;dst.writestr(item,data)

def audit():
    require_base();before,after=payload(BASE),payload(OUTPUT);assert before.keys()==after.keys()
    changed={k for k in before if before[k]!=after[k]}
    assert changed=={'AndroidManifest.xml','classes.dex','classes3.dex','assets/easyplay/about.html','assets/easyplay/releases.json'},changed
    assert after['AndroidManifest.xml']==manifest(before['AndroidManifest.xml'])
    assert not signing_block_present(OUTPUT)
    assert {k for k in after if k.startswith('lib/')}==LIBS
    assert all(after[k][:8]==b'dex\n035\0' for k in after if k.endswith('.dex'))
    with zipfile.ZipFile(OUTPUT) as z:
        assert all(i.extract_version<=20 for i in z.infolist())
        sf=[n for n in z.namelist() if n.endswith('.SF')];assert len(sf)==1
        assert b'X-Android-APK-Signed:' not in z.read(sf[0])
    sha=hashlib.sha256(OUTPUT.read_bytes()).hexdigest()
    OUTPUT.with_suffix('.apk.sha256').write_text(sha+'  '+OUTPUT.name+'\n',encoding='ascii')
    report={'profile':'sd8227-device-rebuild-019-test','baseSha256':BASE_HASH,'apkSha256':sha,'apkBytes':OUTPUT.stat().st_size,'versionCode':CODE,'minSdk':17,'changedEntries':sorted(changed),'unchangedNativeAndCoreResources':True,'v1Only':True,'newRecoveryScope':'exact BC03 1.7.9 only; explicit user operation','hardwareValidation':'pending'}
    OUTPUT.with_suffix('.audit.json').write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n',encoding='utf-8');print(json.dumps(report,ensure_ascii=False,indent=2))

if __name__=='__main__':globals()[sys.argv[1]]()
