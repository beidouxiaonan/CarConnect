import java.util.*;
import com.android.tools.smali.dexlib2.*;
import com.android.tools.smali.dexlib2.iface.*;
import com.android.tools.smali.dexlib2.iface.reference.*;
import com.android.tools.smali.dexlib2.iface.instruction.*;

/** All previous methods preserved except the explicitly compiled manual-operation/UI helpers. */
public final class RebuildAudit {
    static final String P="Lcom/shilapi/xcertplay/patch/";
    static Map<String,ClassDef> read(String p)throws Exception{Map<String,ClassDef> m=new TreeMap<>();for(ClassDef c:DexFileFactory.loadDexFile(p,Opcodes.forApi(19)).getClasses())if(m.put(c.getType(),c)!=null)throw new Exception("duplicate "+c.getType());return m;}
    static Map<String,ClassDef> combined(String w,String prefix)throws Exception{Map<String,ClassDef> m=new TreeMap<>();for(String n:new String[]{"classes.dex","classes2.dex","classes3.dex"})for(ClassDef c:read(w+"/"+(n.equals("classes2.dex")?"base-":prefix)+n).values())if(m.put(c.getType(),c)!=null)throw new Exception("duplicate cross-dex "+c.getType());return m;}
    static String labels(String s){return s.replace("CarConnect-0.1.18-SD8227-Unified-BC03-FirstFrame30s-AllLogs-Android4.2plus-ARMv7","CarConnect-0.1.19-SD8227-BC03-DeviceRebuild-FirstFrame30s-AllLogs-Android4.2plus-ARMv7").replace("CarConnect 0.1.18","CarConnect 0.1.19").replace("CarConnect 0.1.16","CarConnect 0.1.19").replace("0.1.18-SD8227","0.1.19-SD8227");}
    static boolean owned(String s){for(String n:new String[]{"ManualRecovery","SppRecoverySettings","RebuildAccess","RebuildSchema","RebuildSequence","DeviceRebuild"})if(s.equals(P+n+";")||s.startsWith(P+n+"$"))return true;return false;}
    public static void main(String[] args)throws Exception{
        String w=args[0];Map<String,ClassDef> before=combined(w,"base-"),after=combined(w,"patched-"),authored=read(w+"/feature.dex");int same=0,changed=0;
        for(String type:before.keySet()){
            ClassDef n=after.remove(type);if(n==null)throw new Exception("Removed baseline class "+type);
            String b=StartupAudit.canonical(before.get(type)),a=StartupAudit.canonical(n);
            if(a.equals(b)){same++;continue;}
            if(authored.containsKey(type)){
                if(!owned(type)||!a.equals(StartupAudit.canonical(authored.get(type))))throw new Exception("Unexpected authored change "+type);
            }else if(type.equals(P+"OemTransport;")){
                Map<String,String> bm=StartupAudit.methods(labels(b)),am=StartupAudit.methods(a);
                for(String key:bm.keySet())if(!bm.get(key).equals(am.remove(key)))throw new Exception("Original transport method changed "+key);
                if(!am.keySet().equals(new TreeSet<>(Arrays.asList("static reserveRebuild()V","static releaseRebuild()V","static rebuildCooldownMillis()J"))))throw new Exception("Unexpected transport method additions "+am.keySet());
                String reserve=am.get("static reserveRebuild()V");if(!reserve.contains("compareAndSet(ZZ)Z")||!reserve.contains("Owner;->closed"))throw new Exception("Missing owned transport mutex checks");
            }else if(!labels(b).equals(a))throw new Exception("Unrelated baseline code changed "+type);
            changed++;
        }
        for(String type:after.keySet())if(!authored.containsKey(type)||!owned(type)||!StartupAudit.canonical(after.get(type)).equals(StartupAudit.canonical(authored.get(type))))throw new Exception("Unexpected new class "+type);
        for(String type:authored.keySet()){
            if(!owned(type))throw new Exception("Compile-only dependency packaged "+type);
            for(Method method:authored.get(type).getMethods())if(method.getImplementation()!=null)for(Instruction i:method.getImplementation().getInstructions())if(i instanceof ReferenceInstruction){
                Reference r=((ReferenceInstruction)i).getReference();
                if(r instanceof MethodReference){String name=((MethodReference)r).getName();if(Arrays.asList("btReset","stopBlueTooth_BC","startBlueTooth_BC","setPower","removeBond","clearApplicationUserData","exec").contains(name))throw new Exception("Prohibited recovery call "+name);}
            }
        }
        ClassDef frame=combined(w,"patched-").get(P+"FirstFramePolicy;");boolean field=false,deadline=false;
        for(Field f:frame.getFields())if(f.getName().equals("WAIT_MS"))field=((com.android.tools.smali.dexlib2.iface.value.LongEncodedValue)f.getInitialValue()).getValue()==30000;
        for(Method m:frame.getMethods())if(m.getName().equals("check"))for(Instruction i:m.getImplementation().getInstructions())if(i instanceof WideLiteralInstruction&&((WideLiteralInstruction)i).getWideLiteral()==30000)deadline=true;
        if(!field||!deadline)throw new Exception("First-frame policy changed");
        if(!StartupAudit.canonical(before.get("Lcom/shilapi/xcertplay/legacy/LegacyActivity;")).equals(StartupAudit.canonical(combined(w,"patched-").get("Lcom/shilapi/xcertplay/legacy/LegacyActivity;"))))throw new Exception("Original activity/lifecycle changed");
        System.out.println("All 0.1.18 classes retained: unchanged="+same+" permittedChanges="+changed+" newHelpers="+after.size());
        System.out.println("Original transport methods, SD8227 lifecycle, primary provider, AV/wheel/USB/iAP2 and 30000ms first-frame preserved");
    }
}
