package com.shilapi.xcertplay.patch;

import org.junit.Test;
import static org.junit.Assert.*;
public class RestartPermitTest {
    @Test public void noMarkerOrNewBootDoesNothing(){
        assertFalse(RestartPermit.read(-1,100,200).passive);
        assertFalse(RestartPermit.read(201,100,200).passive);
    }
    @Test public void markerExpiresAndNeverGrantsNewPermissions(){
        assertTrue(RestartPermit.read(0,0,119999).passive);
        assertFalse(RestartPermit.read(0,100,120000).passive);
    }
    @Test public void oldCooldownDecaysFromStoredElapsedTime(){
        assertEquals(34900,RestartPermit.read(1000,35000,1100).delayMs);
        assertEquals(0,RestartPermit.read(1000,35000,40000).delayMs);
    }
    @Test public void invalidCooldownValuesAreBounded(){
        assertEquals(45000,RestartPermit.read(1000,Long.MAX_VALUE,1000).delayMs);
        assertEquals(0,RestartPermit.read(1000,-1000,1000).delayMs);
    }

    @Test public void requiresRecentExplicitSamePhoneProcessAndOptions(){
        RestartPermit token=RestartPermit.read(10,8000,1000);
        assertTrue(token.confirmed(true,true,true,true,990,990).once);
        assertFalse(token.confirmed(false,true,true,true,990,990).once);
        assertFalse(token.confirmed(true,false,true,true,990,990).once);
        assertFalse(token.confirmed(true,true,false,true,990,990).once);
        assertFalse(token.confirmed(true,true,true,false,990,990).once);
        assertFalse(token.once);
    }
    @Test public void staleOrClockShiftedRequestRemainsReadOnly(){
        RestartPermit token=RestartPermit.read(10,8000,1000);
        assertFalse(token.confirmed(true,true,true,true,60000,60000).once);
        assertFalse(token.confirmed(true,true,true,true,5000,0).once);
        assertFalse(token.confirmed(true,true,true,true,-1,900).once);
        assertFalse(RestartPermit.NONE.confirmed(true,true,true,true,10,10).once);
    }

    @Test public void normalStopSelfIsAllowedOnlyDuringOwnStop(){
        Object service=new Object();
        assertTrue(RestartPermit.previousServiceOnly(service,null,true,true));
        assertFalse(RestartPermit.previousServiceOnly(service,null,false,true));
        assertFalse(RestartPermit.previousServiceOnly(service,null,true,false));
        assertTrue(RestartPermit.previousServiceOnly(null,null,true,false));
    }
    @Test public void newServiceCancelsEvenAfterOldServiceDestroyed(){
        Object a=new Object(),b=new Object();
        assertFalse(RestartPermit.previousServiceOnly(a,b,true,true));
        assertFalse(RestartPermit.previousServiceOnly(null,b,true,false));
        assertTrue(RestartPermit.previousServiceOnly(a,a,true,false));
    }
}
