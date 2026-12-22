package roomtone.presence;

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

/** One foreground scan, a single fixed service ID per direction, no pairing, GATT or socket. */
final class Beacon {
    interface Receiver {void observation(long at);void error(String reason);}
    private final Handler loop=new Handler(Looper.getMainLooper());
    private final BluetoothLeScanner scanner;
    private final BluetoothLeAdvertiser advertiser;
    private final ScanFilter filter;
    private final AdvertiseData data;
    private final AdvertiseSettings settings;
    private final AdvertisingSetParameters extended;
    private Receiver handler;
    private AdvertiseCallback current;
    private AdvertisingSetCallback currentSet;
    private long first;
    static boolean supportsCoded(BluetoothAdapter adapter){
        return adapter.isLeExtendedAdvertisingSupported() && adapter.isLeCodedPhySupported()
            && adapter.getLeMaximumAdvertisingDataLength()>=18;
    }
    boolean isCoded(){return extended!=null;}
    Beacon(BluetoothAdapter adapter,UUID mine,UUID peer,boolean coded,Receiver handler){
        this.handler=handler;
        scanner=adapter.getBluetoothLeScanner();advertiser=adapter.getBluetoothLeAdvertiser();
        filter=new ScanFilter.Builder().setServiceUuid(new ParcelUuid(peer)).build();
        data=new AdvertiseData.Builder().setIncludeDeviceName(false).setIncludeTxPowerLevel(false)
            .addServiceUuid(new ParcelUuid(mine)).build();
        settings=new AdvertiseSettings.Builder().setConnectable(false)
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH).setTimeout(10000).build();
        extended=!coded?null:new AdvertisingSetParameters.Builder().setLegacyMode(false)
            .setConnectable(false).setScannable(false).setIncludeTxPower(false)
            .setPrimaryPhy(BluetoothDevice.PHY_LE_CODED).setSecondaryPhy(BluetoothDevice.PHY_LE_CODED)
            .setInterval(AdvertisingSetParameters.INTERVAL_LOW)
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH).build();
    }
    private final ScanCallback scan=new ScanCallback(){
        public void onScanResult(int type,ScanResult r){
            if(r==null || !filter.matches(r))return;
            if(isCoded()?(r.isLegacy()||r.getPrimaryPhy()!=BluetoothDevice.PHY_LE_CODED):!r.isLegacy())return;
            long timestamp=r.getTimestampNanos()/1_000_000L;
            loop.post(()->{
                long now=SystemClock.elapsedRealtime();
                if(handler!=null&&timestamp>=first&&timestamp<=now&&now-timestamp<1000)
                    handler.observation(timestamp);
            });
        }
        public void onBatchScanResults(List<ScanResult> results){for(ScanResult r:results)onScanResult(0,r);}
        public void onScanFailed(int code){loop.post(()->{
            if(handler!=null)handler.error("Scan unavailable ("+code+"). Check Bluetooth and wait 30 seconds before retrying.");
        });}
    };
    boolean listen(){
        if(scanner==null||advertiser==null)return false;
        ScanSettings.Builder builder=new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES).setReportDelay(0).setLegacy(!isCoded());
        if(isCoded())builder.setPhy(BluetoothDevice.PHY_LE_CODED);
        ScanSettings config=builder.build();
        first=SystemClock.elapsedRealtime();
        scanner.startScan(Collections.singletonList(filter),config,scan);return true;
    }
    void on(Runnable ready){
        if(handler==null || current!=null || currentSet!=null)return;
        if(isCoded()){startCoded(ready);return;}
        current=new AdvertiseCallback(){
            @Override public void onStartSuccess(AdvertiseSettings active){loop.post(()->{
                if(handler!=null && current==this)ready.run();
                else try{advertiser.stopAdvertising(this);}catch(RuntimeException ignore){}
            });}
            @Override public void onStartFailure(int code){loop.post(()->{
                if(handler!=null &&current==this)handler.error("Could not announce ("+code+"). Check BLE advertising support.");
            });}
        };
        try{advertiser.startAdvertising(settings,data,current);}
        catch(RuntimeException ex){if(handler!=null)handler.error("Could not advertise. Check Bluetooth permissions.");}
    }
    private void startCoded(Runnable ready){
        currentSet=new AdvertisingSetCallback(){
            @Override public void onAdvertisingSetStarted(AdvertisingSet set,int power,int status){
                loop.post(()->{
                    if(handler==null||currentSet!=this){
                        if(status==ADVERTISE_SUCCESS)try{advertiser.stopAdvertisingSet(this);}catch(RuntimeException ignore){}
                    }else if(status!=ADVERTISE_SUCCESS){
                        handler.error("LE Coded start failed ("+status+"). Try standard mode on both phones.");
                    }else ready.run();
                });
            }
        };
        // Duration units are 10 ms. Cap each announcement independently of the UI timer.
        try{advertiser.startAdvertisingSet(extended,data,null,null,null,1000,0,currentSet);}
        catch(RuntimeException problem){if(handler!=null)handler.error("LE Coded unavailable. Try standard mode on both phones.");}
    }
    void off(){
        AdvertiseCallback old=current;current=null;
        if(old!=null)try{advertiser.stopAdvertising(old);}catch(RuntimeException ignore){}
        AdvertisingSetCallback previous=currentSet;currentSet=null;
        if(previous!=null)try{advertiser.stopAdvertisingSet(previous);}catch(RuntimeException ignore){}
    }
    void close(){
        handler=null;off();
        if(scanner!=null)try{scanner.stopScan(scan);}catch(RuntimeException ignore){}
        loop.removeCallbacksAndMessages(null);
    }
}
