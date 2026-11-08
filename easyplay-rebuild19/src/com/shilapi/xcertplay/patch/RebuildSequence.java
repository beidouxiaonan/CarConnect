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
        await(p,c,false,RELEASE_LIMIT);
        p.progress("原车已上报释放，正在回连已保存的 iPhone");
        c.check();p.validate();c.check();p.reconnect();c.check();
        await(p,c,true,CONNECT_LIMIT);
        c.check();p.validate();c.check();p.complete();c.check();
    }
    private static void await(Port p,Clock c,boolean connecting,long limit)throws Exception {
        long start=c.now(),since=0;boolean stable=false;
        while(true){
            c.check();p.validate();c.check();State s=p.state();c.check();long now=c.now();
            if((s.hfp||s.a2dp)&&s.phoneKnown&&!s.expectedPhone)throw new IOException("原车连接了其他手机，已取消本次重建");
            boolean eligible=connecting?s.ready():s.idle();
            if(!eligible)stable=false;
            else if(!stable){stable=true;since=now;}
            // The deadline wins over a late status that only settled after the stage expired.
            if(now-start>=limit)throw new IOException(connecting?
                "原车回连未确认，或 SPP 再次占用；已停止，请导出全部日志":
                "原车未确认全部连接释放；未继续回连，未发送新的 VF");
            if(stable&&now-since>=SETTLE)return;
            c.pause();
        }
    }
}
