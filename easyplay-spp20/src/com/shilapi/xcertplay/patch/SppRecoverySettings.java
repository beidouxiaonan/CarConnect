package com.shilapi.xcertplay.patch;
import android.app.Activity;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
public final class SppRecoverySettings {
    public static void add(final Activity activity,LinearLayout panel){
        LocalRestart.add(activity,panel);
        ConnectionDiagnostics.add(activity,panel);
        StandbyRecovery.add(activity,panel);
        Button rebuild=new Button(activity);rebuild.setText("完整重建原车蓝牙连接（1.7.9 测试，保留设置）");panel.addView(rebuild);
        rebuild.setOnClickListener(new View.OnClickListener(){public void onClick(View v){ManualRecovery.startRebuild(activity);}});
        final CheckBox clear=new CheckBox(activity);clear.setTextColor(Color.WHITE);
        clear.setText("连接前清理原车 SPP（先等释放，仍占用再清理）");clear.setChecked(SppCleanupPrefs.enabled(activity));panel.addView(clear);
        clear.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){
            public void onCheckedChanged(CompoundButton b,boolean value){SppCleanupPrefs.save(activity,value);}
        });
        final CheckBox nativeRecovery=new CheckBox(activity);nativeRecovery.setTextColor(Color.WHITE);
        nativeRecovery.setText("允许底层 SPP 恢复（实验，默认关闭）");
        nativeRecovery.setChecked(SppRecoveryPrefs.nativeEnabled(activity));panel.addView(nativeRecovery);
        nativeRecovery.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener(){
            private boolean updating;
            public void onCheckedChanged(CompoundButton b,boolean value){
                if(updating)return;
                if(!SppRecoveryPrefs.saveNative(activity,value)){
                    updating=true;nativeRecovery.setChecked(!value);updating=false;
                    Toast.makeText(activity,"设置保存失败，未更改底层恢复选项",Toast.LENGTH_LONG).show();return;
                }
                Toast.makeText(activity,value?"已启用实验底层恢复选项；已暂停时请点击“允许一次恢复并连接”。恢复会断开模块管理的 SPP 投屏连接":"已关闭底层恢复；普通空闲连接不受此选项影响",Toast.LENGTH_LONG).show();
            }
        });
        TextView hint=new TextView(activity);hint.setTextColor(Color.WHITE);hint.setTextSize(14);
        hint.setText("连接时先复查 SPP。若上次清理未确认，应用只等原车释放，不重复清理。重启应用会保留手机和设置。自动连接和连接前清理均开启时，可在重启窗口另选“重启并恢复一次”。若另有投屏应用正在使用蓝牙，请先退出。允许一次恢复可能中断模块上的其他投屏连接。\n"+SppRecoveryPrefs.evidence(activity));panel.addView(hint);
        Button retry=new Button(activity);retry.setText("允许一次恢复并连接");panel.addView(retry);
        retry.setOnClickListener(new View.OnClickListener(){public void onClick(View v){
            ManualRecovery.start(activity);
        }});
    }
}
