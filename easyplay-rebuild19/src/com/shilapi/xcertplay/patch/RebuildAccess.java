package com.shilapi.xcertplay.patch;
import android.content.Context;
import android.os.*;
import java.io.*;

/** Exact 1.7.9 sample only. Typed AIDL, no null/last-phone reconnect and no power/reset calls. */
final class RebuildAccess implements Closeable {
    private static final String D="com.bt.BTFeature";
    final VendorBluetoothStatus.Binding binding;
    final IBinder binder;
    final RebuildSchema schema;
    RebuildAccess(Context c)throws Exception {
        schema=RebuildSchema.read(c.getPackageManager().getApplicationInfo("com.bt.bc03",0).sourceDir);
        binding=new VendorBluetoothStatus.Binding(c,"com.bt.bc03","com.bt.bc03.BTService");
        try{binder=binding.get();if(!D.equals(binder.getInterfaceDescriptor()))throw new IOException("原车服务描述符不匹配");}
        catch(Exception e){binding.close();throw e;}
    }
    private Parcel query(String method)throws Exception {
        Parcel in=Parcel.obtain(),out=Parcel.obtain();boolean returned=false;
        try{
            in.writeInterfaceToken(D);
            if(!binder.transact(schema.code(method),in,out,0))throw new IOException("原车接口未处理："+method);
            out.readException();returned=true;return out;
        }finally{in.recycle();if(!returned)out.recycle();}
    }
    boolean bool(String method)throws Exception{Parcel p=query(method);try{return p.readInt()!=0;}finally{p.recycle();}}
    int callState()throws Exception{Parcel p=query("getCallState");try{return p.readInt();}finally{p.recycle();}}
    String local()throws Exception{Parcel p=query("getLocalDeviceAddress");try{return OemProtocol.normalizeMac(p.readString());}finally{p.recycle();}}
    String[] phone()throws Exception{
        Parcel p=query("getConnectDevice");try{return p.readInt()==0?null:new String[]{OemProtocol.normalizeMac(p.readString()),p.readString()};}
        finally{p.recycle();}
    }
    void disconnect()throws Exception{
        OemTrace.event("DEVICE_REBUILD request disConnectDevice_BC once; response is not confirmation");
        if(!bool("disConnectDevice_BC"))throw new IOException("原车拒绝完整断开请求");
    }
    void reconnect(String phone,String name)throws Exception{
        if(phone==null||!phone.equals(OemProtocol.normalizeMac(phone)))throw new IOException("手机地址无效，未请求回连");
        Parcel in=Parcel.obtain(),out=Parcel.obtain();
        try{
            in.writeInterfaceToken(D);in.writeInt(1);
            // Verified 1.7.9 BTDevice layout: address, name, class, service, paired, index, OBD password.
            // A negative record index and a phone class select the explicit address path, never a stale pair index.
            in.writeString(phone);in.writeString(name);in.writeInt(0);in.writeInt(0);
            in.writeInt(1);in.writeInt(-1);in.writeString(null);
            OemTrace.event("DEVICE_REBUILD request connectDevice_BC once by saved address; response is not confirmation");
            if(!binder.transact(schema.code("connectDevice_BC"),in,out,0))throw new IOException("原车未处理回连请求");
            out.readException();if(out.readInt()==0)throw new IOException("原车拒绝回连请求");
        }finally{in.recycle();out.recycle();}
    }
    public void close(){binding.close();}
}
