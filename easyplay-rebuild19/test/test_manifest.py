import sys,struct,unittest,copy
from pathlib import Path
sys.path.insert(0,str(Path(__file__).resolve().parents[1]))
import patch,pool
from profile import payload

def xml(data):
    at=struct.unpack_from('<H',data,2)[0]; names=None; roots=[]; stack=[]
    while at<len(data):
        kind,header,size=struct.unpack_from('<HHI',data,at)
        assert size>=header and size>0
        chunk=data[at:at+size]
        if kind==1: names=pool.strings(chunk)
        elif kind==0x102:
            node={'tag':names[struct.unpack_from('<I',chunk,20)[0]],'attrs':{},'children':[]}
            start,span,count=struct.unpack_from('<HHH',chunk,24)
            for i in range(count):
                p=16+start+i*span; key=names[struct.unpack_from('<I',chunk,p+4)[0]]
                value=struct.unpack_from('<I',chunk,p+16)[0]
                if chunk[p+15]==3: value=names[value]
                node['attrs'][key]=value
            if stack: stack[-1]['children'].append(node)
            else: roots.append(node)
            stack.append(node)
        elif kind==0x103:
            assert stack.pop()['tag']==names[struct.unpack_from('<I',chunk,20)[0]]
        at+=size
    assert at==len(data) and not stack and len(roots)==1
    return roots[0]

class ManifestTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.before=xml(payload(patch.BASE)['AndroidManifest.xml'])
        cls.after=xml(patch.manifest(payload(patch.BASE)['AndroidManifest.xml']))
    def test_only_upgrade_version_metadata_changes(self):
        expected=copy.deepcopy(self.before)
        expected['attrs']['versionCode']=62
        expected['attrs']['versionName']=patch.VERSION
        self.assertEqual(self.after,expected)
        self.assertEqual(self.after['attrs']['package'],'com.shihab.diplay.legacy')
    def test_sd8227_entry_and_accelerated_original_activity_are_retained(self):
        app=next(n for n in self.after['children'] if n['tag']=='application')
        entry=next(n for n in app['children'] if n['attrs'].get('name')=='io.github.beidouxiaonan.carconnect.startup.EntryActivity')
        self.assertEqual(entry['attrs']['hardwareAccelerated'],0)
        self.assertNotEqual(app['attrs']['hardwareAccelerated'],0)
        self.assertEqual(app['attrs']['name'],'io.github.beidouxiaonan.carconnect.startup.StartupApplication')
    def test_private_report_provider_grants_and_services_are_preserved(self):
        app=next(n for n in self.after['children'] if n['tag']=='application')
        provider=next(n for n in app['children'] if n['tag']=='provider')
        self.assertEqual(provider['attrs']['exported'],0)
        self.assertNotEqual(provider['attrs']['grantUriPermissions'],0)
        self.assertEqual(provider['attrs']['authorities'],'com.shihab.diplay.legacy.carconnect.diagnostics')
        before=next(n for n in self.before['children'] if n['tag']=='application')
        self.assertEqual([n for n in app['children'] if n['tag']=='service'],[n for n in before['children'] if n['tag']=='service'])
if __name__=='__main__':unittest.main()
