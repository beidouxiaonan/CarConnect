package com.shilapi.xcertplay.patch;

import java.io.Closeable;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public class SppReentryTest {
    static class Fake implements SppRelease.NativePort,SppRelease.Monitor,SppRelease.Time,
            SppRelease.Control,SppReentry.Identity{
        long ms,free=Long.MAX_VALUE,until=Long.MAX_VALUE,cancel=Long.MAX_VALUE,switchPhone=Long.MAX_VALUE;
        int binder,nativeCount,journals,clears,validations,reads;
        boolean pending,nativeOn,failRecord,failClear;
        final OemSppGate.RetryWindow retry=new OemSppGate.RetryWindow();
        public void validate()throws Exception{validations++;if(ms>=switchPhone)throw new IOException("switch");}
        public boolean connected()throws Exception{reads++;return ms<free||ms>=until;}
        public void disconnect(){binder++;}
        public void disconnectAll(){nativeCount++;}
        public void check()throws Exception{if(ms>=cancel)throw new IOException("cancel");}
        public void log(String m){}
        public long now(){return ms*1000000;}
        public void pause(){ms+=150;}
        public boolean pending(){return pending;}
        public boolean nativeEnabled(){return nativeOn;}
        public void beforeRequest()throws Exception{
            if(failRecord)throw new SppRelease.BlockedException("journal");
            journals++;pending=true;
        }
        public void released()throws Exception{
            if(failClear)throw new SppRelease.BlockedException("clear");
            clears++;pending=false;
        }
        boolean run(boolean enabled,RestartPermit permit)throws Exception{
            return SppReentry.run(new SppRelease(),enabled,this,this,this,retry,this,this,permit);
        }
        void failGate(boolean enabled,RestartPermit permit)throws Exception{
            try{run(enabled,permit);fail("gate must remain blocked");}catch(IOException expected){}
            assertEquals(0,clears);
        }
        void noRequests(){assertEquals(0,binder);assertEquals(0,nativeCount);assertEquals(0,journals);}
    }
    @Test public void cleanAtEntryRequiresStableIdentity()throws Exception{
        Fake f=new Fake();f.free=0;assertFalse(f.run(true,RestartPermit.NONE));f.noRequests();
        assertEquals(600,f.ms);assertEquals(1,f.validations);assertEquals(1,f.clears);
    }
    @Test public void delayedNaturalReleaseDoesNotDisruptCar()throws Exception{
        Fake f=new Fake();f.free=600;assertFalse(f.run(true,RestartPermit.NONE));f.noRequests();assertEquals(1200,f.ms);
    }
    @Test public void pendingMarkerCanRecoverAfterDelayedReleaseWithoutDisconnect()throws Exception{
        Fake f=new Fake();f.pending=true;f.nativeOn=true;f.free=11100;
        assertFalse(f.run(true,RestartPermit.NONE));assertFalse(f.pending);f.noRequests();assertEquals(11700,f.ms);
    }
    @Test public void pendingAndBusyIsBoundedAndReadOnly()throws Exception{
        Fake f=new Fake();f.pending=true;f.nativeOn=true;
        f.failGate(true,RestartPermit.NONE);f.noRequests();assertTrue(f.pending);assertEquals(15000,f.ms);
    }
    @Test public void disabledCleanupCanWaitForNaturalRelease()throws Exception{
        Fake f=new Fake();f.free=3150;assertFalse(f.run(false,RestartPermit.NONE));f.noRequests();
    }
    @Test public void freshlyRestartedBusyNeverTriggersCleanup()throws Exception{
        Fake f=new Fake();f.nativeOn=true;f.failGate(true,RestartPermit.read(1,0,2));f.noRequests();
    }
    @Test public void restartHonorsPreviousCooldownAndObservesRelease()throws Exception{
        Fake f=new Fake();f.free=36300;
        assertFalse(f.run(true,RestartPermit.read(1000,40000,5000)));f.noRequests();assertEquals(36900,f.ms);
    }
    @Test public void failedPersistenceMustNotContinueOrClear()throws Exception{
        Fake f=new Fake();f.failRecord=true;f.free=3000;f.failGate(true,RestartPermit.NONE);
        f.noRequests();assertTrue(f.ms<3000);
    }
    @Test public void failedReleaseSaveCannotDispatch()throws Exception{
        Fake f=new Fake();f.free=0;f.pending=true;f.failClear=true;f.failGate(true,RestartPermit.NONE);
        f.noRequests();assertTrue(f.pending);
    }
    @Test public void busyDuringFinalValidationRetainsPending()throws Exception{
        Fake f=new Fake(){public void validate(){until=ms;}};f.pending=true;f.free=0;
        f.failGate(true,RestartPermit.NONE);f.noRequests();assertTrue(f.pending);
    }
    @Test public void lateReleaseAfterOneBinderRequestNoSecondDisconnect()throws Exception{
        Fake f=new Fake();f.free=9200;assertTrue(f.run(true,RestartPermit.NONE));
        assertEquals(1,f.binder);assertEquals(0,f.nativeCount);assertEquals(1,f.clears);assertFalse(f.pending);
    }
    @Test public void evenWithOptInNativeCommandIsNeverRepeated()throws Exception{
        Fake f=new Fake();f.nativeOn=true;f.failGate(true,RestartPermit.NONE);
        assertEquals(1,f.binder);assertEquals(1,f.nativeCount);assertEquals(1,f.journals);assertTrue(f.pending);
        f.failGate(true,RestartPermit.NONE);assertEquals(1,f.binder);assertEquals(1,f.nativeCount);
    }
    @Test public void pendingCancelEarlyDoesNotSendOrClear()throws Exception{
        Fake f=new Fake();f.pending=true;f.free=9000;f.cancel=4400;f.failGate(true,RestartPermit.NONE);f.noRequests();
        assertTrue(f.pending);assertTrue(f.ms<4600);
    }
    @Test public void phoneChangedWhileFinalizingKeepsGuard()throws Exception{
        Fake f=new Fake();f.free=300;f.pending=true;f.switchPhone=750;f.failGate(true,RestartPermit.NONE);
        f.noRequests();assertTrue(f.pending);
    }
    @Test public void coldCooldownCanBeCancelledWithoutAnyQuery()throws Exception{
        Fake f=new Fake();f.cancel=150;f.failGate(true,RestartPermit.read(100,9000,130));f.noRequests();assertEquals(0,f.reads);
    }
    @Test public void originalCooldownIsRespected()throws Exception{
        Fake f=new Fake();f.retry.sent(0);f.free=20000;assertFalse(f.run(true,RestartPermit.NONE));f.noRequests();assertEquals(45600,f.ms);
    }
    @Test public void unstableUntilDeadlineCannotPass()throws Exception{
        Fake f=new Fake();f.pending=true;f.free=14400;f.failGate(true,RestartPermit.NONE);f.noRequests();
    }
    @Test public void secondExceptionCannotSkipFinallyUnlock(){
        final int[] closed={0};
        SppReentry.close(new Closeable(){public void close()throws IOException{closed[0]++;throw new IOException("closed");}});
        SppReentry.close(new Closeable(){public void close(){closed[0]++;throw new IllegalStateException("unbound");}});
        assertEquals(2,closed[0]);
    }

    static RestartPermit approved(){
        return RestartPermit.read(1,3000,1001).confirmed(true,true,true,true,1000,1000);
    }
    @Test public void approvedAttemptKeepsOldRecordUntilActualRelease()throws Exception{
        Fake f=new Fake(){
            public void beforeRequest()throws Exception{assertTrue(pending);assertTrue(ms>=3500);super.beforeRequest();}
        };
        f.pending=true;f.nativeOn=true;f.free=10600;
        assertTrue(f.run(true,approved()));assertEquals(1,f.binder);assertEquals(0,f.nativeCount);
        assertEquals(1,f.clears);assertFalse(f.pending);
    }
    @Test public void approvedAttemptCannotSendGlobalVhOrRepeatAfterFailure()throws Exception{
        Fake f=new Fake();f.pending=true;f.nativeOn=true;
        f.failGate(true,approved());assertEquals(1,f.binder);assertEquals(0,f.nativeCount);
        assertTrue(f.pending);f.failGate(true,RestartPermit.read(1,0,2));
        assertEquals(1,f.binder);assertEquals(0,f.nativeCount);
    }
    @Test public void noDisconnectIfFreeAfterLocalRestart()throws Exception{
        Fake f=new Fake();f.pending=true;f.nativeOn=true;f.free=1500;
        assertFalse(f.run(true,approved()));f.noRequests();assertFalse(f.pending);
    }
    @Test public void changingPhoneOrDisablingCleanupCancelsOneShot()throws Exception{
        Fake f=new Fake();f.pending=true;f.switchPhone=2200;f.failGate(true,approved());f.noRequests();
        Fake g=new Fake();g.pending=true;g.failGate(false,approved());g.noRequests();
    }
    @Test public void failedApprovalJournalStopsEvenAfterCooldown()throws Exception{
        Fake f=new Fake();f.pending=true;f.failRecord=true;f.failGate(true,approved());f.noRequests();assertTrue(f.pending);
    }
}
