package roomtone.note;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.*;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.SystemClock;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Foreground extended BLE advertisements. Never opens a connection or retains an address. */
final class Broadcast {
    interface Owner {void record(byte[] packet);void error(String problem);}
    private final BluetoothLeScanner scanner;
    private final BluetoothLeAdvertiser advertiser;
    private final Handler loop=new Handler(Looper.getMainLooper());
    private final ParcelUuid mine,theirs;
    private final int phy;
    private final AdvertisingSetParameters settings;
    private final ScanFilter filter;
    private Owner owner;
    private long start;
    private byte[] desired,active;
    private boolean waiting;
    private AdvertisingSetCallback current;
    static String support(BluetoothAdapter adapter,boolean coded){
        if(adapter==null||!adapter.isEnabled())return "Turn on Bluetooth in Settings first.";
        if(!adapter.isLeExtendedAdvertisingSupported())return "This phone does not report extended BLE advertising. Try Roomtone Presence in standard mode.";
        if(adapter.getLeMaximumAdvertisingDataLength()<Protocol.MAX_AD_DATA)
            return "This phone reports too little space for an extended announcement.";
        if(coded&&!adapter.isLeCodedPhySupported())return "LE Coded is unavailable here. Uncheck it on both phones.";
        return null;
    }
    Broadcast(BluetoothAdapter adapter,UUID out,UUID in,boolean coded,Owner listener){
        owner=listener;mine=new ParcelUuid(out);theirs=new ParcelUuid(in);
        scanner=adapter.getBluetoothLeScanner();advertiser=adapter.getBluetoothLeAdvertiser();
        phy=coded?BluetoothDevice.PHY_LE_CODED:BluetoothDevice.PHY_LE_1M;
        settings=new AdvertisingSetParameters.Builder().setLegacyMode(false)
            .setConnectable(false).setScannable(false).setIncludeTxPower(false)
            .setPrimaryPhy(phy).setSecondaryPhy(phy)
            .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH).build();
        filter=new ScanFilter.Builder().setServiceUuid(theirs).build();
    }
    private final ScanCallback callback=new ScanCallback(){
        @Override public void onScanResult(int type,ScanResult result){
            if(result==null||result.isLegacy()||result.getPrimaryPhy()!=phy||
                result.getDataStatus()!=ScanResult.DATA_COMPLETE||!filter.matches(result))return;
            ScanRecord record=result.getScanRecord();
            if(record==null)return;
            byte[] data=record.getServiceData(theirs);
            if(data==null||data.length<1||data.length>Protocol.FRAME_LIMIT)return;
            long stamp=result.getTimestampNanos()/1_000_000;
            byte[] packet=data.clone();
            loop.post(()->{
                long t=SystemClock.elapsedRealtime();
                if(owner!=null&&stamp>=start&&stamp<=t&&t-stamp<1500)owner.record(packet);
            });
        }
        @Override public void onBatchScanResults(List<ScanResult> results){for(ScanResult r:results)onScanResult(0,r);}
        @Override public void onScanFailed(int code){
            loop.post(()->fail("Scan failed ("+code+"). Wait 30 seconds before retrying."));
        }
    };
    boolean listen(){
        if(scanner==null||advertiser==null)return false;
        ScanSettings scan=new ScanSettings.Builder().setLegacy(false).setPhy(phy)
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).setReportDelay(0)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES).build();
        start=SystemClock.elapsedRealtime();
        scanner.startScan(Collections.singletonList(filter),scan,callback);
        return true;
    }
    private void fail(String why){if(owner!=null)owner.error(why);}
    private final Runnable stalled=()->fail("The Bluetooth radio did not respond. Check support and try again.");
    private void stop(AdvertisingSetCallback cb){
        if(cb!=null)try{advertiser.stopAdvertisingSet(cb);}catch(RuntimeException e){fail("Could not stop the Bluetooth announcement.");}
    }
    void publish(byte[] frame){
        if(owner==null)return;
        desired=frame;sync();
    }
    private void sync(){
        if(owner==null||waiting||active==desired)return;
        waiting=true;loop.postDelayed(stalled,4000);
        if(current!=null){stop(current);return;}
        if(desired==null){waiting=false;loop.removeCallbacks(stalled);return;}
        active=desired;
        AdvertiseData data=new AdvertiseData.Builder().addServiceUuid(mine).addServiceData(mine,active.clone())
            .setIncludeDeviceName(false).setIncludeTxPowerLevel(false).build();
        current=new AdvertisingSetCallback(){
            @Override public void onAdvertisingSetStarted(AdvertisingSet set,int power,int status){
                loop.post(()->{
                    if(owner==null||current!=this){if(status==ADVERTISE_SUCCESS)stop(this);return;}
                    loop.removeCallbacks(stalled);waiting=false;
                    if(status!=ADVERTISE_SUCCESS){fail("Extended announcement failed ("+status+"). Check phone support.");return;}
                    sync();
                });
            }
            @Override public void onAdvertisingSetStopped(AdvertisingSet set){
                loop.post(()->{
                    if(owner==null||current!=this)return;
                    current=null;active=null;waiting=false;loop.removeCallbacks(stalled);sync();
                });
            }
        };
        // Radio-level fallback timeout in 10 ms units if the app is interrupted.
        int limit=Protocol.isIntroduction(active[0])?9500:active[0]==Protocol.NOTE?1100:450;
        try{advertiser.startAdvertisingSet(settings,data,null,null,null,limit,0,current);}
        catch(RuntimeException e){fail("This phone could not start extended advertising.");}
    }
    void close(){
        owner=null;loop.removeCallbacks(stalled);
        AdvertisingSetCallback old=current;current=null;desired=active=null;waiting=false;stop(old);
        if(scanner!=null)try{scanner.stopScan(callback);}catch(RuntimeException ignored){}
    }
}
