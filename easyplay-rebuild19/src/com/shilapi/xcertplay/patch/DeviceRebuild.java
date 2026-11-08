package com.shilapi.xcertplay.patch;
import android.content.Context;
import java.io.*;
import java.security.MessageDigest;

/** Foreground manual recovery. Keeps phone/settings, and shares the normal transport mutex. */
final class DeviceRebuild {
    static final String APK179="079e6446c475eaf7d067853cf525feedbf9a9619408db6df83d873c200616326";
    static void verify(Context c)throws Exception{
        String version=c.getPackageManager().getPackageInfo("com.bt.bc03",0).versionName;
        String apk=c.getPackageManager().getApplicationInfo("com.bt.bc03",0).sourceDir;
        Bc03Profiles.Profile p=Bc03Profiles.verified(version,digest(apk),digest("/system/bin/gocsdk"));
        if(!"1.7.9".equals(p.version)||!APK179.equals(p.apkSha))
            throw new IOException("完整连接重建暂只支持已核对的 BC03 1.7.9；其他版本保留原接入方式");
        OemTrace.event("DEVICE_REBUILD exact 1.7.9 profile verified; no power/reset/pair deletion API");
    }
    private static String digest(String name)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");InputStream in=new FileInputStream(name);
        try{byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)md.update(b,0,n);}finally{in.close();}
        StringBuilder s=new StringBuilder();for(byte b:md.digest())s.append(String.format(java.util.Locale.US,"%02x",b&255));return s.toString();
    }
    static Bc03Access.Snapshot run(final Context app,final String saved,final SppIdleRecovery.Clock guard)throws Exception {
        OemTrace.install(app);guard.check();StandbyRecovery.check();OemTransport.reserveRebuild();
        RebuildAccess access=null;
        try{
            verify(app);guard.check();access=new RebuildAccess(app);final RebuildAccess bc=access;
            long previous=-1;
            while(true){
                guard.check();long wait=Math.max(SppRecoveryPrefs.cooldownMillis(app),OemTransport.rebuildCooldownMillis());
                if(wait<=0)break;
                long seconds=(wait+999)/1000;
                if(seconds!=previous){ManualRecovery.progress("等待上次连接请求退出，约 "+seconds+" 秒后开始重建");previous=seconds;}
                guard.pause();
            }
            if(!bc.bool("isBlueToothPowerOn"))throw new IOException("原车蓝牙尚未就绪，未请求重建");
            if(bc.callState()!=0)throw new IOException("原车正在通话或呼叫，请结束通话后再恢复");
            final String[] phone=bc.phone();final String local=bc.local();
            if(!bc.bool("isConnectHFP")||phone==null||!saved.equals(phone[0])||local==null)
                throw new IOException("请先在原车蓝牙连接已保存的 iPhone，未请求断开其他设备");
            RebuildSequence.run(new RebuildSequence.Port(){
                String last;
                public void validate()throws Exception{
                    guard.check();StandbyRecovery.check();
                    if(!EnhancementPrefs.getOemBluetooth(app)||!saved.equals(RememberedPhone.address(app))
                        ||app.getSharedPreferences("legacy-settings",0).getBoolean("wired",false))throw new IOException("通道或手机选项改变，已取消重建");
                    if(!bc.bool("isBlueToothPowerOn")||!local.equals(bc.local()))throw new IOException("原车模块尚未就绪或已经改变");
                    if(bc.callState()!=0)throw new IOException("检测到呼叫，已取消后续重建操作");
                    if(bc.bool("isConnectHFP")||bc.bool("isConnectA2DP")){
                        String[] now=bc.phone();if(now!=null&&now[0]!=null&&!saved.equals(now[0]))throw new IOException("原车当前手机改变，已取消重建");
                    }
                    guard.check();
                }
                public void journal()throws Exception{
                    guard.check();if(!SppRecoveryPrefs.begin(app,"explicit-full-device-rebuild"))throw new IOException("恢复记录保存失败，未请求断开");
                }
                public void disconnect()throws Exception{
                    validate();String[] now=bc.phone();
                    if(!bc.bool("isConnectHFP")||now==null||!saved.equals(now[0]))throw new IOException("断开前手机身份未确认，未请求完整断开");
                    guard.check();bc.disconnect();guard.check();
                }
                public RebuildSequence.State state()throws Exception{
                    boolean h=bc.bool("isConnectHFP"),a=bc.bool("isConnectA2DP"),i=bc.bool("isHIDConnect"),s=bc.bool("isSppConnect");
                    String[] now=(h||a)?bc.phone():null;boolean same=now!=null&&saved.equals(now[0]);
                    String state="hfp="+h+" a2dp="+a+" hid="+i+" spp="+s+" expectedPhone="+same;
                    if(!state.equals(last)){OemTrace.event("DEVICE_REBUILD observation "+state);last=state;}
                    return new RebuildSequence.State(h,a,i,s,same,now!=null&&now[0]!=null);
                }
                public void reconnect()throws Exception{
                    validate();if(bc.bool("isSppConnect")||bc.bool("isHIDConnect"))throw new IOException("回连前投屏通道再次占用，停止本次操作");
                    if(bc.bool("isConnectHFP")||bc.bool("isConnectA2DP")){
                        String[] now=bc.phone();if(now==null||!saved.equals(now[0]))throw new IOException("回连前手机身份未确认，停止本次操作");
                        if(bc.bool("isConnectHFP")){OemTrace.event("DEVICE_REBUILD target HFP already reconnected; no duplicate request");return;}
                    }
                    guard.check();bc.reconnect(saved,phone[1]);guard.check();
                }
                public void complete()throws Exception{
                    guard.check();if(!SppRecoveryPrefs.released(app))throw new IOException("释放结果保存失败，停止本次接入");
                    OemTrace.event("DEVICE_REBUILD observed release and target HFP reconnect; SPP idle settled; normal handshake follows");
                }
                public void progress(String text){OemTrace.event("DEVICE_REBUILD "+text);ManualRecovery.progress(text);}
            },new RebuildSequence.Clock(){
                public long now(){return guard.now();}
                public void pause()throws Exception{guard.pause();}
                public void check()throws Exception{guard.check();}
            });
            guard.check();return new Bc03Access.Snapshot(saved,local,phone[1]);
        }catch(Exception error){OemTrace.error("DEVICE_REBUILD",error);throw error;}
        finally{try{if(access!=null)access.close();}finally{OemTransport.releaseRebuild();}}
    }
}
