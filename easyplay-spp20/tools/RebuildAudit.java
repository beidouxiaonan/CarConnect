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
    static String labels(String s){return s.replace("CarConnect-0.1.19-SD8227-BC03-DeviceRebuild-FirstFrame30s-AllLogs-Android4.2plus-ARMv7","CarConnect-0.1.20-SD8227-BC03-SPPRecovery-FirstFrame30s-AllLogs-Android4.2plus-ARMv7").replace("0.1.19","0.1.20").replace("bundle=0.1.18","bundle=0.1.20");}
    static String allowedHooks(String b){
        String s=labels(b)
            .replace("    move/from16 v15, v17","    iget-object v15, v6, "+P+"OemTransport$Run;->context:Landroid/content/Context;")
            .replace("    invoke-static/range {v13 .. v20}, "+P+"OemSppGate;->prepare("+P+"SppRelease;ZZ",
                     "    move-object v12, v5\n\n    invoke-static/range {v11 .. v20}, "+P+"SppReentry;->prepare("+P+"Bc03Access$Snapshot;"+P+"Bc03Access;"+P+"SppRelease;ZLandroid/content/Context;")
            .replace("invoke-virtual/range {v21 .. v21}, "+P+"OemTransport$Owner;->close()V","invoke-static/range {v21 .. v21}, "+P+"SppReentry;->close(Ljava/io/Closeable;)V");
        for(int i=0;i<16;i++)s=s.replace("invoke-virtual {v"+i+"}, "+P+"Bc03Access;->close()V","invoke-static {v"+i+"}, "+P+"SppReentry;->close(Ljava/io/Closeable;)V");
        return s;
    }
    static String featureCode(ClassDef c)throws Exception{
        String s=StartupAudit.canonical(c);
        // Merging string pools may introduce const-string/jumbo and widen this backward goto.
        // Keep the sequential target, all branch conditions and every other instruction intact.
        if(c.getType().equals(P+"RebuildSequence;"))
            return s.replace("\n    goto/16 :goto_0\n","\n    goto :goto_0\n");
        return s;
    }
    static boolean owned(String s){for(String n:new String[]{"ManualRecovery","SppRecoverySettings","RebuildAccess","RebuildSchema","RebuildSequence","DeviceRebuild","LocalRestart","RestartPermit","SppReentry"})if(s.equals(P+n+";")||s.startsWith(P+n+"$"))return true;return false;}
    public static void main(String[] args)throws Exception{
        String w=args[0];Map<String,ClassDef> before=combined(w,"base-"),after=combined(w,"patched-"),authored=read(w+"/feature.dex");int same=0,changed=0;
        for(String type:before.keySet()){
            ClassDef n=after.remove(type);if(n==null)throw new Exception("Removed baseline class "+type);
            String b=StartupAudit.canonical(before.get(type)),a=StartupAudit.canonical(n);
            if(a.equals(b)){same++;continue;}
            if(authored.containsKey(type)){
                if(!owned(type)||!featureCode(n).equals(featureCode(authored.get(type))))throw new Exception("Unexpected authored change "+type);
            }else if(type.equals(P+"EnhancementPanel;")){
                String hook="    invoke-static {p0}, "+P+"OemTransport;->startup(Landroid/content/Context;)V";
                String prefix="    invoke-static {p0}, "+P+"LocalRestart;->launched(Landroid/content/Context;)V\n\n";
                if(!labels(b).replace(hook,prefix+hook).equals(a)||!a.contains(prefix))throw new Exception("Unexpected launcher hook");
            }else if(type.equals(P+"OemTransport;")){
                if(!allowedHooks(b).equals(a)||!a.contains("SppReentry;->prepare(")||!a.contains("SppReentry;->close("))throw new Exception("Unexpected transport diff");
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
        Map<String,ClassDef> finalClasses=combined(w,"patched-");
        if(!finalClasses.get(P+"Bc03Access;").getInterfaces().contains("Ljava/io/Closeable;")
            ||!finalClasses.get(P+"OemTransport$Owner;").getInterfaces().contains(P+"OemSocketOutput$Guard;")
            ||!finalClasses.get(P+"OemSocketOutput$Guard;").getInterfaces().contains("Ljava/io/Closeable;"))
            throw new Exception("Cleanup target does not implement Closeable");
        if(!StartupAudit.canonical(finalClasses.get("Lcom/shilapi/xcertplay/legacy/LegacySessionService;")).contains(".method public final getActive()Z"))
            throw new Exception("Service active guard unavailable");
        // Verify the exact descriptors at each handwritten transport call site.
        Set<String> implemented=new HashSet<>();
        for(String owner:new String[]{"SppReentry","LocalRestart"}){
            for(Method method:finalClasses.get(P+owner+";").getMethods()){
                StringBuilder d=new StringBuilder(method.getDefiningClass()+"->"+method.getName()+"(");
                for(CharSequence param:method.getParameterTypes())d.append(param);
                implemented.add(d+")"+method.getReturnType());
            }
        }
        int hooks=0;
        for(String patched:new String[]{"OemTransport","EnhancementPanel"}){
            String body=StartupAudit.canonical(finalClasses.get(P+patched+";"));
            for(String line:body.split("\n"))if(line.contains("invoke-static")&&(line.contains(P+"SppReentry;")||line.contains(P+"LocalRestart;"))){
                if(!implemented.contains(line.substring(line.indexOf(P))))throw new Exception("Missing hook "+line);
                hooks++;
            }
        }
        if(hooks!=13)throw new Exception("Unexpected number of hooks "+hooks);
        String reboot=StartupAudit.canonical(finalClasses.get(P+"LocalRestart;"));
        if(!reboot.contains("Process;->myPid()I")||!reboot.contains("Process;->killProcess(I)V")||
            !reboot.contains("io.github.beidouxiaonan.carconnect.startup.EntryActivity"))throw new Exception("Local relaunch target missing");
        if(!StartupAudit.canonical(finalClasses.get(P+"SppRecoverySettings;")).contains("LocalRestart;->add("))
            throw new Exception("Missing restart control");
        String gate=StartupAudit.canonical(finalClasses.get(P+"SppReentry;"));
        if(!gate.contains("OemSppGate;->prepare(")||!gate.contains("LocalRestart;->read("))
            throw new Exception("Missing native gate or restart restriction");
        ClassDef frame=combined(w,"patched-").get(P+"FirstFramePolicy;");boolean field=false,deadline=false;
        for(Field f:frame.getFields())if(f.getName().equals("WAIT_MS"))field=((com.android.tools.smali.dexlib2.iface.value.LongEncodedValue)f.getInitialValue()).getValue()==30000;
        for(Method m:frame.getMethods())if(m.getName().equals("check"))for(Instruction i:m.getImplementation().getInstructions())if(i instanceof WideLiteralInstruction&&((WideLiteralInstruction)i).getWideLiteral()==30000)deadline=true;
        if(!field||!deadline)throw new Exception("First-frame policy changed");
        if(!StartupAudit.canonical(before.get("Lcom/shilapi/xcertplay/legacy/LegacyActivity;")).equals(StartupAudit.canonical(combined(w,"patched-").get("Lcom/shilapi/xcertplay/legacy/LegacyActivity;"))))throw new Exception("Original activity/lifecycle changed");
        System.out.println("All 0.1.19 classes retained: unchanged="+same+" permittedChanges="+changed+" newHelpers="+after.size());
        System.out.println("Restricted transport hooks, SD8227 lifecycle, primary provider, AV/wheel/USB/iAP2 and 30000ms first-frame preserved");
    }
}
