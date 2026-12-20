package com.shilapi.xcertplay.patch;

import android.content.Context;
import java.io.Closeable;
import java.io.IOException;

/** The caller holds the original transport mutex throughout. No new worker or retry loop. */
final class SppReentry {
    static final long SETTLE=600000000L, GRACE=1500000000L, WAIT=15000000000L;
    interface Identity { void validate() throws Exception; }
    private SppReentry(){}

    // Keep a failed socket close from skipping the old finally block's opening.set(false).
    // A secondary cleanup error must not hide the original connection error.
    static void close(Closeable resource){
        try{resource.close();}
        catch(Exception error){
            try{OemTrace.error("SPP_CLEANUP close failed, releasing local operation lock",error);}
            catch(RuntimeException ignored){}
        }
    }

    static boolean prepare(final Bc03Access.Snapshot target,final Bc03Access bc,
            SppRelease release,boolean enabled,final Context context,SppRelease.Port port,
            final SppRelease.Monitor monitor,SppRelease.Time time,OemSppGate.RetryWindow retry,
            SppRelease.Control journal)throws Exception {
        monitor.check();
        final RestartPermit restart=LocalRestart.read(context,enabled);
        final long claimedAt=android.os.SystemClock.elapsedRealtime();
        final Identity identity=new Identity(){
            public void validate()throws Exception{
                monitor.check();
                if(context.getSharedPreferences("legacy-settings",0).getBoolean("wired",false))
                    throw new IOException("已切换有线连接，停止本轮无线复查");
                if(restart.once){
                    android.os.PowerManager pm=(android.os.PowerManager)context.getSystemService(Context.POWER_SERVICE);
                    if(pm==null||!pm.isScreenOn()||!context.getSharedPreferences("legacy-settings",0).getBoolean("autoConnect",true)
                        ||android.os.SystemClock.elapsedRealtime()-claimedAt>=90000L)
                        throw new SppRelease.BlockedException("一次恢复已取消或超时");
                }
                Bc03Access.Snapshot now=bc.snapshot();
                monitor.check();
                if(!target.phone.equals(now.phone)||!target.local.equals(now.local)
                    ||!RememberedPhone.matches(context,now.phone))
                    throw new SppRelease.BlockedException("复查时原车手机或蓝牙模块已更换，已暂停");
            }
        };
        if(restart.passive)monitor.log("SPP_RESTART "+(restart.once?"用户确认一次普通恢复":"只读复查")+"，剩余冷却 "+restart.delayMs+" ms");
        boolean result=run(release,enabled,port,monitor,time,retry,journal,identity,restart);
        if(restart.passive)LocalRestart.completed(context);
        return result;
    }

    static boolean run(SppRelease release,boolean enabled,SppRelease.Port port,
            final SppRelease.Monitor monitor,SppRelease.Time time,OemSppGate.RetryWindow retry,
            final SppRelease.Control journal,Identity identity,RestartPermit restart)throws Exception {
        monitor.check();
        long start=time.now(),hold=Math.max(restart.delayMs,retry.remainingMillis(start));
        if(hold>0){
            monitor.log("SPP_WAIT 等待上次 VF 请求冷却 "+hold+" ms，不发送新请求");
            while(time.now()-start<hold*1000000L){
                monitor.check();time.pause();monitor.check();
            }
        }
        monitor.check();
        if(retry.remainingMillis(time.now())!=0)throw new SppRelease.BlockedException("VF 冷却未完成，请稍后复查");
        final boolean single=restart.once&&enabled;
        final boolean passive=!single&&(restart.passive||journal.pending()||!enabled);
        final boolean[] dispatched={false};
        boolean cleaned=false;
        // Ordinary restarts retain the pending guard. One user confirmation authorizes at most one binder request.
        // A busy reading that clears of its own accord must not trigger a disconnect.
        if(!observe(port,monitor,time,identity,passive?WAIT:GRACE)){
            if(passive)throw occupied();
            monitor.check();identity.validate();monitor.check();
            if(!single&&journal.pending())throw occupied();
            try{
                cleaned=OemSppGate.prepare(release,true,false,port,monitor,time,retry,new SppRelease.Control(){
                    public boolean pending(){return !single&&journal.pending();}
                    public boolean nativeEnabled(){return !single&&journal.nativeEnabled();}
                    public void beforeRequest()throws Exception{
                        identity.validate();monitor.check();
                        journal.beforeRequest();
                        dispatched[0]=true;
                    }
                    // Only finish after a fresh identity check and a stable free channel below.
                    public void released()throws Exception{monitor.check();}
                });
            }catch(SppRelease.BlockedException blocked){
                if(!dispatched[0])throw blocked;
                monitor.check();
                monitor.log("SPP_WAIT 释放暂未确认，继续只读复查一次。"+blocked.getMessage());
                cleaned=true;
            }
            if(!observe(port,monitor,time,identity,WAIT))throw occupied();
        }
        monitor.check();
        if(retry.remainingMillis(time.now())>0)throw new SppRelease.BlockedException("VF 冷却已变化，取消接入");
        journal.released();
        monitor.check();
        monitor.log("SPP_WAIT 同一手机和模块已确认，通道空闲稳定 600 ms，交回原连接流程");
        return cleaned;
    }

    private static SppRelease.BlockedException occupied(){
        return new SppRelease.BlockedException("原车持续上报 SPP 占用或状态反复，已暂停。可在无线设置中选择“仅重启 CarConnect”，仍失败请导出全部日志");
    }

    private static boolean observe(SppRelease.Port port,SppRelease.Monitor monitor,
            SppRelease.Time time,Identity identity,long limit)throws Exception{
        long start=time.now(),since=0,lastCheck=start;
        boolean settling=false,reported=false;
        while(true){
            monitor.check();
            long now=time.now();
            if(now-start>=limit)return false;
            if(now-lastCheck>=2000000000L){identity.validate();lastCheck=time.now();monitor.check();}
            boolean busy=port.connected();monitor.check();now=time.now();
            if(now-start>=limit)return false;
            if(busy){
                settling=false;
                if(!reported){
                    monitor.log("SPP_WAIT 原车仍报占用，先只读观察 "+(limit/1000000L)+" ms");
                    reported=true;
                }
            }else if(!settling){since=now;settling=true;}
            else if(now-since>=SETTLE){
                identity.validate();monitor.check();
                boolean again=port.connected();monitor.check();
                if(time.now()-start>=limit)return false;
                if(!again)return true;
                settling=false;
            }
            time.pause();
        }
    }
}
