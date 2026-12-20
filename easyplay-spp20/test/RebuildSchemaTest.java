package com.shilapi.xcertplay.patch;
import java.io.IOException;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class RebuildSchemaTest {
    Map<String,String> signatures(){
        Map<String,String> s=new LinkedHashMap<String,String>();
        for(String n:new String[]{"isBlueToothPowerOn","isConnectDevice","isConnectHFP","isConnectA2DP","isHIDConnect","isSppConnect","disConnectDevice_BC"})s.put(n,"()Z");
        s.put("getLocalDeviceName","()Ljava/lang/String;");s.put("getLocalDeviceAddress","()Ljava/lang/String;");
        s.put("getConnectDevice","()Lcom/bt/BTDevice;");s.put("connectDevice_BC","(Lcom/bt/BTDevice;)Z");s.put("getCallState","()I");return s;
    }
    Map<String,Object> codes(Map<String,String> s){Map<String,Object> c=new HashMap<String,Object>();c.put("DESCRIPTOR","com.bt.BTFeature");int n=100;for(String k:s.keySet())c.put("TRANSACTION_"+k,n++);return c;}
    void reject(Map<String,String>s,Map<String,Object>c,boolean peer)throws Exception{try{RebuildSchema.validate(s,c,peer);fail();}catch(IOException expected){}}
    @Test public void validShiftedTransactionNumbersAreReadFromSchema()throws Exception{Map<String,String>s=signatures();Map<String,Object>c=codes(s);assertEquals(c.get("TRANSACTION_connectDevice_BC"),Integer.valueOf(RebuildSchema.validate(s,c,true).code("connectDevice_BC")));}
    @Test public void disconnectSignatureCannotSilentlyChange()throws Exception{Map<String,String>s=signatures();Map<String,Object>c=codes(s);s.put("disConnectDevice_BC","(I)Z");reject(s,c,true);}
    @Test public void reconnectMustUseVerifiedParcelable()throws Exception{Map<String,String>s=signatures();Map<String,Object>c=codes(s);s.put("connectDevice_BC","(Ljava/lang/String;)Z");reject(s,c,true);}
    @Test public void missingCallStateCannotBeAssumedIdle()throws Exception{Map<String,String>s=signatures();Map<String,Object>c=codes(s);s.remove("getCallState");reject(s,c,true);}
    @Test public void missingHidStatusCannotBeAssumedReleased()throws Exception{Map<String,String>s=signatures();Map<String,Object>c=codes(s);s.remove("isHIDConnect");reject(s,c,true);}
    @Test public void duplicateCodesAreRejected()throws Exception{Map<String,String>s=signatures();Map<String,Object>c=codes(s);c.put("TRANSACTION_connectDevice_BC",c.get("TRANSACTION_disConnectDevice_BC"));reject(s,c,true);}
    @Test public void unverifiedPhoneLayoutIsRejected()throws Exception{Map<String,String>s=signatures();reject(s,codes(s),false);}
    @Test public void supplied179ApkHasActualExpectedSignatures()throws Exception{
        String path=System.getProperty("vendor179");assertNotNull("Exact supplied sample required",path);RebuildSchema s=RebuildSchema.read(path);
        assertTrue(s.peerLayoutVerified);assertEquals(4,s.code("connectDevice_BC"));assertEquals(5,s.code("disConnectDevice_BC"));assertEquals(52,s.code("getCallState"));
    }
}
