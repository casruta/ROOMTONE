package roomtone.join;

import android.bluetooth.*;
import android.bluetooth.le.*;
import android.content.Context;
import android.os.*;
import java.util.*;

/** Only a consenting iPhone host advertises. This companion scans for one
 * expected room and opens one temporary GATT link. All state is on main. */
final class JoinLink {
    interface Owner { void record(byte[] packet); void error(String why); }
    static final UUID CCCD=UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");
    private final Context context;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final BluetoothLeScanner scan;
    private final UUID peer;
    private final ScanFilter filter;
    private final Fragments reader=new Fragments();
    private Owner owner;
    private BluetoothGatt link;
    private BluetoothGattCharacteristic writer,notify;
    private BluetoothGattDescriptor subscription;
    private boolean looking,ready,writing;
    private int index,transfer,maximum=20;
    private boolean negotiating,discovering;
    private byte[][] chunks;
    private byte[] last;
    private long retry,deadline;
    JoinLink(Context context,BluetoothAdapter adapter,UUID peer,Owner owner){
        this.context=context.getApplicationContext();
        this.peer=peer;
        this.owner=owner;
        scan=adapter.getBluetoothLeScanner();
        filter=new ScanFilter.Builder().setServiceUuid(new ParcelUuid(peer)).build();
    }
    private void dispatch(Runnable event){
        main.post(()->{
            if(owner==null)return;
            try{event.run();}
            catch(RuntimeException lost){fail("Bluetooth interrupted. Start a new session.");}
        });
    }
    private void fail(String reason){
        Owner receiver=owner;
        close();
        if(receiver!=null)receiver.error(reason);
    }
    boolean listen(){
        if(scan==null||looking||owner==null)return false;
        looking=true;
        ScanSettings settings=new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0).setLegacy(false).build();
        scan.startScan(Collections.singletonList(filter),settings,callback);
        return true;
    }
    private final ScanCallback callback=new ScanCallback(){
        @Override public void onScanResult(int type,ScanResult result){
            dispatch(()->{
                if(!looking||result==null||!result.isConnectable()||!filter.matches(result))return;
                looking=false;
                scan.stopScan(this);
                link=result.getDevice().connectGatt(context,false,events,BluetoothDevice.TRANSPORT_LE);
                if(link==null)fail("Could not open this Bluetooth link. Keep the iPhone nearby.");
            });
        }
        @Override public void onBatchScanResults(List<ScanResult> results){
            for(ScanResult result:results)onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES,result);
        }
        @Override public void onScanFailed(int error){
            dispatch(()->{if(looking)fail("Bluetooth scan unavailable. Wait 30 seconds before retrying.");});
        }
    };
    private final BluetoothGattCallback events=new BluetoothGattCallback(){
        @Override public void onConnectionStateChange(BluetoothGatt g,int status,int state){
            dispatch(()->{
                if(g!=link)return;
                if(status!=BluetoothGatt.GATT_SUCCESS||state==BluetoothProfile.STATE_DISCONNECTED){
                    fail("The iPhone disconnected. Session cleared.");return;
                }
                if(state==BluetoothProfile.STATE_CONNECTED&&!negotiating&&!discovering){
                    negotiating=true;
                    // Request enough space for one whole encrypted note. A
                    // refused or unanswered exchange falls back to 20 bytes.
                    if(!g.requestMtu(185))discover(g);
                    else main.postDelayed(()->dispatch(()->discover(g)),1800);
                }
            });
        }
        @Override public void onMtuChanged(BluetoothGatt g,int mtu,int status){
            dispatch(()->{
                if(g!=link)return;
                if(status==BluetoothGatt.GATT_SUCCESS&&mtu>=23)
                    maximum=Math.min(Protocol.FRAME_LIMIT,mtu-3);
                if(negotiating)discover(g);
            });
        }
        @Override public void onServicesDiscovered(BluetoothGatt g,int status){
            dispatch(()->{
                if(g!=link||ready||subscription!=null)return;
                BluetoothGattService service=status==BluetoothGatt.GATT_SUCCESS?g.getService(peer):null;
                if(service==null){fail("Room unavailable. Restart both phones’ sessions.");return;}
                writer=service.getCharacteristic(Fragments.WRITE);
                notify=service.getCharacteristic(Fragments.NOTIFY);
                if(writer==null||notify==null||(writer.getProperties()&BluetoothGattCharacteristic.PROPERTY_WRITE)==0||
                    (notify.getProperties()&BluetoothGattCharacteristic.PROPERTY_NOTIFY)==0){
                    fail("This room does not support notes.");return;
                }
                subscription=notify.getDescriptor(CCCD);
                if(subscription==null||!g.setCharacteristicNotification(notify,true)||!subscribe(g))
                    fail("Could not listen for replies. Start again.");
            });
        }
        @Override public void onDescriptorWrite(BluetoothGatt g,BluetoothGattDescriptor descriptor,int status){
            dispatch(()->{
                if(g!=link||descriptor!=subscription)return;
                if(status!=BluetoothGatt.GATT_SUCCESS){fail("The iPhone could not open the return channel.");return;}
                ready=true;
            });
        }
        @Override public void onCharacteristicWrite(BluetoothGatt g,BluetoothGattCharacteristic c,int status){
            dispatch(()->{
                if(g!=link||c!=writer||!writing)return;
                if(status!=BluetoothGatt.GATT_SUCCESS){fail("Bluetooth write failed. Session cleared.");return;}
                writing=false;
                pump();
            });
        }
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){
            arrived(g,c,value);
        }
        @SuppressWarnings("deprecation")
        @Override public void onCharacteristicChanged(BluetoothGatt g,BluetoothGattCharacteristic c){
            arrived(g,c,c.getValue());
        }
        @Override public void onServiceChanged(BluetoothGatt g){
            dispatch(()->{if(g==link&&ready)fail("The host changed or closed the room. Session cleared.");});
        }
    };
    private void discover(BluetoothGatt g){
        if(g!=link||discovering||owner==null)return;
        negotiating=false;
        discovering=true;
        if(!g.discoverServices())fail("Could not discover the room. Check that the iPhone chose Host.");
    }
    private void arrived(BluetoothGatt g,BluetoothGattCharacteristic c,byte[] value){
        if(value==null||value.length<3||value.length>Protocol.FRAME_LIMIT)return;
        final byte[] copy=value.clone();
        dispatch(()->{
            if(g!=link||c!=notify)return;
            byte[] packet=reader.receive(copy,SystemClock.elapsedRealtime());
            if(packet!=null)owner.record(packet);
        });
    }
    @SuppressWarnings("deprecation")
    private boolean subscribe(BluetoothGatt g){
        byte[] value=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE;
        if(Build.VERSION.SDK_INT>=33)return g.writeDescriptor(subscription,value)==BluetoothStatusCodes.SUCCESS;
        return subscription.setValue(value)&&g.writeDescriptor(subscription);
    }
    @SuppressWarnings("deprecation")
    private boolean write(byte[] chunk){
        if(Build.VERSION.SDK_INT>=33)
            return link.writeCharacteristic(writer,chunk,BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)==BluetoothStatusCodes.SUCCESS;
        writer.setWriteType(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT);
        return writer.setValue(chunk)&&link.writeCharacteristic(writer);
    }
    private void pump(){
        if(owner==null||writing||chunks==null)return;
        if(index==chunks.length){chunks=null;return;}
        writing=true;
        if(!write(chunks[index++]))fail("Bluetooth was unable to send this value.");
    }
    void publish(byte[] packet){
        if(!ready||owner==null)return;
        long now=SystemClock.elapsedRealtime();
        if(writing||chunks!=null){
            if(now>=deadline)fail("Bluetooth stopped responding. Session cleared.");
            return;
        }
        if(packet==null){Protocol.clear(last);last=null;return;}
        if(now<retry&&Arrays.equals(last,packet))return;
        Protocol.clear(last);last=packet.clone();
        retry=now+(packet.length==Protocol.INTRO_LEN?4000:1400);deadline=now+4000;
        chunks=Fragments.split(packet,transfer++,maximum);index=0;
        pump();
    }
    void close(){
        owner=null;
        main.removeCallbacksAndMessages(null);
        if(looking)try{scan.stopScan(callback);}catch(RuntimeException ignored){}
        looking=false;ready=false;writing=false;
        if(link!=null){
            try{link.disconnect();}catch(RuntimeException ignored){}
            try{link.close();}catch(RuntimeException ignored){}
            link=null;
        }
        writer=notify=null;subscription=null;
        Protocol.clear(last);last=null;chunks=null;
        reader.clear();
    }
}
