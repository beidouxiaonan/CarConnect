package com.shilapi.xcertplay.patch;
import java.io.IOException;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RebuildSequenceTest {
    static class Fake implements RebuildSequence.Port,RebuildSequence.Clock {
        long time,releaseAt=200000000L,connectAt=1200000000L;
        int disconnects,reconnects,clears,validations,reads;
        boolean pending,cancel,failJournal,failDisconnect,failReconnect,failComplete,wrongPhone,call;
        long cancelAt=Long.MAX_VALUE,callAt=Long.MAX_VALUE;
        public long now(){return time;}
        public void pause(){time+=100000000L;}
        public void check()throws Exception{if(cancel||time>=cancelAt)throw new IOException("cancelled");}
        public void validate()throws Exception{validations++;if(call||time>=callAt)throw new IOException("call active");}
        public void journal()throws Exception{if(failJournal)throw new IOException("disk full");pending=true;}
        public void disconnect()throws Exception{disconnects++;if(failDisconnect)throw new IOException("disconnect failed");}
        public RebuildSequence.State state(){
            reads++;boolean h= time<releaseAt || (reconnects>0&&time>=connectAt);
            boolean spp=time<releaseAt;
            return new RebuildSequence.State(h,h,spp,!wrongPhone);
        }
        public void reconnect()throws Exception{reconnects++;if(failReconnect)throw new IOException("reconnect failed");}
        public void complete()throws Exception{if(failComplete)throw new IOException("disk full");clears++;pending=false;}
        public void progress(String m){}
        void expectFailure()throws Exception{try{RebuildSequence.run(this,this);fail("must fail");}catch(IOException expected){}}
    }
    @Test public void successRequiresObservedReleaseThenCorrectPhoneSettled()throws Exception{
        Fake f=new Fake();RebuildSequence.run(f,f);assertEquals(1,f.disconnects);assertEquals(1,f.reconnects);assertEquals(1,f.clears);assertFalse(f.pending);assertTrue(f.time>=1800000000L);
    }
    @Test public void disconnectReturnDoesNotMeanReleased()throws Exception{
        Fake f=new Fake();f.releaseAt=Long.MAX_VALUE;f.expectFailure();assertEquals(1,f.disconnects);assertEquals(0,f.reconnects);assertTrue(f.pending);assertEquals(0,f.clears);
    }
    @Test public void journalFailureSendsNoRequest()throws Exception{Fake f=new Fake();f.failJournal=true;f.expectFailure();assertEquals(0,f.disconnects);assertEquals(0,f.reconnects);}
    @Test public void cancelledBeforeStartTouchesNothing()throws Exception{Fake f=new Fake();f.cancel=true;f.expectFailure();assertEquals(0,f.disconnects);assertFalse(f.pending);}
    @Test public void activeCallBeforeStartSendsNoRequest()throws Exception{Fake f=new Fake();f.call=true;f.expectFailure();assertEquals(0,f.disconnects);assertFalse(f.pending);}
    @Test public void newCallDuringReleaseCancelsReconnect()throws Exception{Fake f=new Fake();f.callAt=400000000L;f.expectFailure();assertEquals(1,f.disconnects);assertEquals(0,f.reconnects);assertTrue(f.pending);}
    @Test public void cancelledDuringReleaseDoesNotReconnectOrClear()throws Exception{Fake f=new Fake();f.cancelAt=400000000L;f.expectFailure();assertEquals(0,f.reconnects);assertEquals(0,f.clears);assertTrue(f.pending);}
    @Test public void disconnectFailureIsNotSuccess()throws Exception{Fake f=new Fake();f.failDisconnect=true;f.expectFailure();assertEquals(0,f.reconnects);assertTrue(f.pending);}
    @Test public void otherPhoneStopsOperation()throws Exception{Fake f=new Fake();f.wrongPhone=true;f.expectFailure();assertEquals(0,f.reconnects);assertTrue(f.pending);}
    @Test public void reconnectReturnIsNotConnectionConfirmation()throws Exception{Fake f=new Fake();f.connectAt=Long.MAX_VALUE;f.expectFailure();assertEquals(1,f.reconnects);assertTrue(f.pending);assertEquals(0,f.clears);}
    @Test public void failedReconnectKeepsJournal()throws Exception{Fake f=new Fake();f.failReconnect=true;f.expectFailure();assertEquals(1,f.reconnects);assertTrue(f.pending);}
    @Test public void cancelledAfterReconnectDoesNotDeliverSuccess()throws Exception{Fake f=new Fake();f.cancelAt=1400000000L;f.expectFailure();assertEquals(1,f.reconnects);assertEquals(0,f.clears);assertTrue(f.pending);}
    @Test public void failedFinalCommitDoesNotDeliverSuccess()throws Exception{Fake f=new Fake();f.failComplete=true;f.expectFailure();assertEquals(0,f.clears);assertTrue(f.pending);}
    @Test public void a2dpAlonePreventsRelease()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){return new RebuildSequence.State(false,true,false,true);}};
        f.expectFailure();assertEquals(0,f.reconnects);assertTrue(f.pending);
    }
    @Test public void sppAlonePreventsRelease()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){return new RebuildSequence.State(false,false,true,true);}};
        f.expectFailure();assertEquals(0,f.reconnects);
    }
    @Test public void sppReoccupiedAfterReconnectPreventsSuccess()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){return reconnects==0?super.state():new RebuildSequence.State(true,true,true,true);}};
        f.expectFailure();assertEquals(1,f.reconnects);assertEquals(0,f.clears);
    }
    @Test public void releaseFlappingRestartsSettleWindow()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){if(reconnects==0&&time>=500000000L&&time<600000000L)return new RebuildSequence.State(false,true,false,true);return super.state();}};
        RebuildSequence.run(f,f);assertTrue(f.time>=1800000000L);assertEquals(1,f.reconnects);
    }
    @Test public void statusOnlySettledAtDeadlineCannotBypassTimeout()throws Exception{
        Fake f=new Fake();f.releaseAt=RebuildSequence.RELEASE_LIMIT-RebuildSequence.SETTLE;f.expectFailure();assertEquals(0,f.reconnects);
    }
    @Test public void partialDisconnectWithTemporarilyMissingPhoneIsAllowedToSettle()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){
            if(reconnects==0&&time<500000000L)return new RebuildSequence.State(false,true,false,false,false);
            return super.state();
        }};
        RebuildSequence.run(f,f);assertEquals(1,f.reconnects);assertEquals(1,f.clears);
    }
    @Test public void hfpWithoutIdentityDoesNotDeliverSuccessEarly()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){
            if(reconnects>0&&time<2000000000L)return new RebuildSequence.State(true,true,false,false,false);
            return super.state();
        }};
        RebuildSequence.run(f,f);assertTrue(f.time>=2600000000L);assertEquals(1,f.clears);
    }
    @Test public void identityThatNeverArrivesKeepsProtection()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){return reconnects>0?new RebuildSequence.State(true,true,false,false,false):super.state();}};
        f.expectFailure();assertEquals(0,f.clears);assertTrue(f.pending);
    }
    @Test public void hidAlonePreventsRelease()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){return new RebuildSequence.State(false,false,true,false,true,true);}};
        f.expectFailure();assertEquals(0,f.reconnects);assertTrue(f.pending);
    }
    @Test public void hidReoccupationAfterReconnectPreventsSuccess()throws Exception{
        Fake f=new Fake(){public RebuildSequence.State state(){return reconnects>0?new RebuildSequence.State(true,true,true,false,true,true):super.state();}};
        f.expectFailure();assertEquals(1,f.reconnects);assertEquals(0,f.clears);
    }

    static class Fast extends Fake {
        public RebuildSequence.State state(){
            if(time<300000000L)return super.state();
            return new RebuildSequence.State(true,true,false,true);
        }
    }
    @Test public void samePhoneReturnsAfterOneReleaseSample()throws Exception{
        Fast f=new Fast();RebuildSequence.run(f,f);
        assertEquals(0,f.reconnects);assertEquals(1,f.disconnects);
        assertEquals(1,f.clears);assertEquals(900000000L,f.time);
    }
    @Test public void noReleaseIsNotAnAutomaticReconnect()throws Exception{
        Fast f=new Fast();f.releaseAt=400000000L;f.expectFailure();assertEquals(0,f.reconnects);assertTrue(f.pending);
    }
    @Test public void fastUnknownPhoneNeverClears()throws Exception{
        Fast f=new Fast(){public RebuildSequence.State state(){
            return time<300000000L?super.state():new RebuildSequence.State(true,true,false,false,false);
        }};f.expectFailure();assertTrue(f.pending);
    }
    @Test public void occupiedAgainInvalidatesBriefRelease()throws Exception{
        Fast f=new Fast(){public RebuildSequence.State state(){
            return time==400000000L?new RebuildSequence.State(true,false,true,true):super.state();
        }};f.expectFailure();assertEquals(0,f.clears);assertEquals(0,f.reconnects);
    }
    @Test public void otherPhoneOnFastReturnDoesNotGetDisconnectedOrAccepted()throws Exception{
        Fast f=new Fast(){public RebuildSequence.State state(){
            return time<300000000L?super.state():new RebuildSequence.State(true,true,false,false);
        }};f.expectFailure();assertEquals(1,f.disconnects);assertEquals(0,f.reconnects);assertTrue(f.pending);
    }
    @Test public void newOccupantDuringFinalValidationKeepsJournal()throws Exception{
        Fast f=new Fast(){boolean last;public void progress(String s){if(s.contains("自动连回"))last=true;}
            public RebuildSequence.State state(){return last?new RebuildSequence.State(true,true,true,true):super.state();}
        };f.expectFailure();assertTrue(f.pending);
    }
}
