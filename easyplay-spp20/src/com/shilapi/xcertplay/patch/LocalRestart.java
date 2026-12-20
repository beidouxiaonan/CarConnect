package com.shilapi.xcertplay.patch;

import android.app.*;
import android.content.*;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;
import android.widget.*;
import com.shilapi.xcertplay.legacy.LegacyActivity;
import com.shilapi.xcertplay.legacy.LegacySessionService;
import java.io.IOException;

/** A foreground-only user action. Never kill the Bluetooth service or clear app data. */
final class LocalRestart implements Runnable {
    private static final String STORE="carconnect_local_restart_20";
    private static final String ENTRY="io.github.beidouxiaonan.carconnect.startup.EntryActivity";
    private final Activity activity;
    private final String saved;
    private final LegacySessionService service;
    private final Handler main=new Handler(Looper.getMainLooper());
    private long started;
    private final boolean auto;
    private int generation;
    private ProgressDialog progress;
    private boolean cancelled,once;
    private LocalRestart(Activity a){
        activity=a;service=StandbyRecovery.currentService();
        saved=RememberedPhone.address(a);auto=automatic(a);
    }
    private static boolean automatic(Context c){
        return c.getSharedPreferences("legacy-settings",0).getBoolean("autoConnect",true);
    }
    static void add(final Activity a,LinearLayout panel){
        Button button=new Button(a);button.setText("仅重启 CarConnect（保留手机和设置）");
        panel.addView(button);
        button.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
            final LocalRestart operation=new LocalRestart(a);
            AlertDialog.Builder prompt=new AlertDialog.Builder(a).setTitle("仅重启 CarConnect")
                .setMessage("停车后操作。将结束本应用的旧连接和进程，再尝试重新打开。保留所选手机、配对、热点、音量及按键设置，车机和原车蓝牙继续运行。\n\n"
                    +(operation.auto?"启动后按原设置自动连接。":"自动连接已关闭，重新打开后请手动连接。")
                    +"选“重启应用”只复查 SPP，不发断开命令。若未自动打开，请点桌面图标。")
                .setNegativeButton("取消",null)
                .setPositiveButton("重启应用",new DialogInterface.OnClickListener(){
                    public void onClick(DialogInterface d,int which){operation.start();}
                });
            if(operation.auto&&SppCleanupPrefs.enabled(a)){
                prompt.setNeutralButton("重启并恢复一次",new DialogInterface.OnClickListener(){
                    public void onClick(DialogInterface d,int which){
                        new AlertDialog.Builder(a).setTitle("允许一次原车 SPP 释放？")
                          .setMessage("请先退出其他投屏。重启后，若同一部 iPhone 仍报占用，将向原车请求一次普通 SPP 断开，可能中断其他投屏。此次不调用底层全局断开，也不清除配对。若仍占用会暂停。")
                          .setNegativeButton("取消",null).setPositiveButton("同意并重启",new DialogInterface.OnClickListener(){
                            public void onClick(DialogInterface d,int which){operation.once=true;operation.start();}
                          }).show();
                    }
                });
            }
            prompt.show();
        }});
    }
    private String invalid(boolean stopped){
        if(!(activity instanceof LegacyActivity)||activity.isFinishing()||activity.isDestroyed())return "请在 CarConnect 无线设置中操作";
        PowerManager power=(PowerManager)activity.getSystemService(Context.POWER_SERVICE);
        if(power==null||!power.isScreenOn())return "车机已灭屏";
        if(saved==null||!saved.equals(RememberedPhone.address(activity))||!EnhancementPrefs.getOemBluetooth(activity))
            return "请启用原车蓝牙并选好 iPhone";
        if(automatic(activity)!=auto||activity.getSharedPreferences("legacy-settings",0).getBoolean("wired",false))
            return "请确认无线模式及自动连接选项";
        if(once&&(!auto||!SppCleanupPrefs.enabled(activity)))return "恢复选项已改变，已取消";
        if(!RestartPermit.previousServiceOnly(service,StandbyRecovery.currentService(),stopped,
            service!=null&&LegacySessionService.access$getDestroyed$p(service)))return "连接服务已变化，请重新操作";
        if(service!=null){
            if(service.getWired$legacy()||service.getActive()||LegacySessionService.access$getVideoFrameSeen$p(service))
                return "当前会话正在使用，请先正常断开";
            if(stopped&&(generation!=LegacySessionService.access$getGeneration$p(service)||service.getController()!=null))
                return "检测到其他连接任务，取消重启";
        }
        try{StandbyRecovery.check();}catch(IOException e){return e.getMessage();}
        return null;
    }
    private void start(){
        String error=invalid(false);
        if(error!=null){toast(error);return;}
        if(!ManualRecovery.reserveRestart()){toast("恢复任务正在运行，请等待结束");return;}
        try{
            started=SystemClock.elapsedRealtime();
            OemTrace.install(activity);
            if(service!=null){
                service.stopSession(true,false);
                generation=LegacySessionService.access$getGeneration$p(service);
            }
            progress=new ProgressDialog(activity);
            progress.setMessage("正在结束本应用的旧连接，原车蓝牙保持运行");
            progress.setCancelable(true);progress.setCanceledOnTouchOutside(false);
            progress.setOnCancelListener(new DialogInterface.OnCancelListener(){
                public void onCancel(DialogInterface d){abort("已取消重启，手机及设置保留");}
            });
            progress.show();main.postDelayed(this,250);
        }catch(RuntimeException error2){abort("未能结束旧会话，已取消重启");}
    }
    private void toast(String msg){
        Toast.makeText(activity.getApplicationContext(),msg,Toast.LENGTH_LONG).show();
    }
    private void abort(String msg){
        if(cancelled)return;
        cancelled=true;main.removeCallbacks(this);ManualRecovery.cancelRestart();
        try{if(progress!=null)progress.dismiss();}catch(RuntimeException ignored){}
        toast(msg);
    }
    public void run(){
        if(cancelled)return;
        try{
            String error=invalid(true);
            if(error!=null){abort(error);return;}
            if(progress==null||!progress.isShowing()||!progress.getWindow().getDecorView().hasWindowFocus()){
                if(progress!=null&&progress.isShowing()&&SystemClock.elapsedRealtime()-started<1500L){main.postDelayed(this,150);return;}
                abort("页面已离开，取消重启");return;
            }
            if(service!=null&&service.getClosing()&&SystemClock.elapsedRealtime()-started<7000L){
                main.postDelayed(this,200);return;
            }
            // An orphaned local worker may never finish. After a bounded wait the OS closes
            // this process's file descriptors. Preserve a full cooldown if a request could race.
            boolean stalled=service!=null&&service.getClosing();
            long cooldown=Math.max(SppRecoveryPrefs.cooldownMillis(activity),OemTransport.rebuildCooldownMillis());
            if(stalled)cooldown=RestartPermit.MAX_COOLDOWN;
            Intent launch=launcher(activity);
            AlarmManager alarms=(AlarmManager)activity.getSystemService(Context.ALARM_SERVICE);
            if(alarms==null||launch.resolveActivity(activity.getPackageManager())==null){
                abort("未找到应用启动入口，已保留当前进程");return;
            }
            PendingIntent launchOnce=PendingIntent.getActivity(activity,20063,launch,launchFlags()|PendingIntent.FLAG_CANCEL_CURRENT);
            if(launchOnce==null){abort("无法安排重新启动，已保留当前进程");return;}
            long now=SystemClock.elapsedRealtime();
            if(!activity.getSharedPreferences(STORE,0).edit().putLong("issued",now)
                .putLong("wall",System.currentTimeMillis()).putBoolean("once",this.once)
                .putString("target",this.once?saved:null)
                .putLong("delay",cooldown).putInt("previous",android.os.Process.myPid()).commit()){
                launchOnce.cancel();revoke(activity);abort("保存复查记录失败，未退出应用");return;
            }
            OemTrace.event("SPP_RESTART user request, once="+this.once+" staleClose="+stalled+" cooldownMs="+cooldown+" pending="+SppRecoveryPrefs.pending(activity));
            try{alarms.set(AlarmManager.ELAPSED_REALTIME,SystemClock.elapsedRealtime()+1500L,launchOnce);}
            catch(RuntimeException unavailable){launchOnce.cancel();revoke(activity);throw unavailable;}
            android.os.Process.killProcess(android.os.Process.myPid());
        }catch(RuntimeException failure){
            revoke(activity);OemTrace.error("SPP_RESTART unavailable",failure);abort("系统不允许本次重启，未清除任何配置");
        }
    }
    private static Intent launcher(Context c){
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setClassName(c,ENTRY).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);
    }
    private static int launchFlags(){
        return PendingIntent.FLAG_ONE_SHOT|(android.os.Build.VERSION.SDK_INT>=23?0x04000000:0); // FLAG_IMMUTABLE
    }
    // A manual tap of the launcher should supersede a delayed, one-shot system alarm.
    static void launched(Context c){
        try{
            SharedPreferences p=c.getSharedPreferences(STORE,0);
            if(!p.contains("issued")||p.getInt("previous",-1)==android.os.Process.myPid())return;
            PendingIntent old=PendingIntent.getActivity(c,20063,launcher(c),launchFlags()|PendingIntent.FLAG_NO_CREATE);
            if(old!=null)old.cancel();
            OemTrace.install(c);OemTrace.event("SPP_RESTART application entered new process, waiting for matching phone");
        }catch(RuntimeException e){OemTrace.error("SPP_RESTART delayed intent",e);}
    }
    private static boolean revoke(Context c){
        return c.getSharedPreferences(STORE,0).edit().remove("once").remove("target").remove("wall").commit();
    }
    static RestartPermit read(Context c,boolean enabled)throws IOException{
        SharedPreferences p=c.getSharedPreferences(STORE,0);
        long at=p.getLong("issued",-1);
        long now=SystemClock.elapsedRealtime();
        RestartPermit permit=RestartPermit.read(at,p.getLong("delay",0),now);
        boolean changed=p.getInt("previous",-1)>0&&p.getInt("previous",-1)!=android.os.Process.myPid();
        if(p.getBoolean("once",false)){
            String target=p.getString("target",null);
            long wallAge=System.currentTimeMillis()-p.getLong("wall",-1);
            // OemTransport.open serializes claims. Drop consent on disk before any wait or I/O.
            if(!revoke(c))throw new SppRelease.BlockedException("无法保存一次恢复记录，已暂停");
            permit=permit.confirmed(true,changed,target!=null&&target.equals(RememberedPhone.address(c)),
                enabled&&automatic(c)&&SppCleanupPrefs.enabled(c),now-at,wallAge);
        }
        if(permit.passive)OemTrace.event("SPP_RESTART processChanged="+changed+" once="+permit.once
            +" cooldownMs="+permit.delayMs+" pending="+SppRecoveryPrefs.pending(c));
        return permit;
    }
    static void completed(Context c)throws IOException{
        if(!c.getSharedPreferences(STORE,0).edit().remove("issued").remove("delay").remove("previous").commit())
            throw new SppRelease.BlockedException("未能保存只读复查结果，暂停连接");
        OemTrace.event("SPP_RESTART verified free, normal handshake may follow");
    }
}
