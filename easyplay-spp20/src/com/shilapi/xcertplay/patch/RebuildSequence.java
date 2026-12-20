package com.shilapi.xcertplay.patch;
import java.io.IOException;

/** One full-profile disconnect, observed release, one addressed reconnect. No power/reset API. */
final class RebuildSequence {
    static final long SETTLE=600000000L, RELEASE_LIMIT=12000000000L, CONNECT_LIMIT=30000000000L;
    interface Clock { long now(); void pause()throws Exception; void check()throws Exception; }
    interface Port {
        void validate()throws Exception;
        void journal()throws Exception;
        void disconnect()throws Exception;
        State state()throws Exception;
        void reconnect()throws Exception;
        void complete()throws Exception;
        void progress(String message);
    }
    static final class State {
        final boolean hfp,a2dp,hid,spp,expectedPhone,phoneKnown;
        State(boolean h,boolean a,boolean s,boolean expected){this(h,a,s,expected,true);}
        State(boolean h,boolean a,boolean s,boolean expected,boolean known){this(h,a,false,s,expected,known);}
        State(boolean h,boolean a,boolean i,boolean s,boolean expected,boolean known){hfp=h;a2dp=a;hid=i;spp=s;expectedPhone=expected;phoneKnown=known;}
        boolean idle(){return !hfp&&!a2dp&&!hid&&!spp;}
        boolean ready(){return hfp&&!hid&&!spp&&phoneKnown&&expectedPhone;}
    }
    static void run(Port p,Clock c)throws Exception {
        c.check();p.validate();c.check();p.journal();c.check();p.validate();c.check();
        p.progress("正在请求断开原车蓝牙连接，等待原车上报释放");
        p.disconnect();c.check();
        if(await(p,c,false,RELEASE_LIMIT)){
            p.progress("已观察到全部断开，原车已自动连回同一部 iPhone，跳过重复回连");
        }else{
            p.progress("原车已上报释放，正在回连已保存的 iPhone");
            c.check();p.validate();c.check();p.reconnect();c.check();
            await(p,c,true,CONNECT_LIMIT);
        }
        c.check();p.validate();c.check();
        if(!p.state().ready())throw new IOException("最终复查时手机或通道状态改变，已停止重建");
        c.check();p.complete();c.check();
    }
    // True only for a stable, identified HFP connection after witnessing a complete release.
    private static boolean await(Port p,Clock c,boolean connecting,long limit)throws Exception {
        long start=c.now(),since=0;
        boolean released=connecting;
        int previous=0;
        while(true){
            c.check();p.validate();c.check();State s=p.state();c.check();long now=c.now();
            if((s.hfp||s.a2dp)&&s.phoneKnown&&!s.expectedPhone)
                throw new IOException("原车连接了其他手机，已取消本次重建");
            if(now-start>=limit)throw new IOException(connecting?
                "原车回连未确认，或 SPP 再次占用，请导出全部日志":
                "原车未确认全部连接释放，未继续回连，未发送新的 VF");
            if(!connecting){
                if(s.idle())released=true;
                else if(s.spp||s.hid)released=false;
            }
            // Do not combine partial idle and HFP periods into one settling interval.
            int candidate=(!connecting&&s.idle())?1:((released&&s.ready())?2:0);
            if(candidate!=previous){since=now;previous=candidate;}
            if(candidate!=0&&now-since>=SETTLE)return candidate==2;
            c.pause();
        }
    }
}
