package roomtone.presence;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.le.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.*;
import android.view.View;
import android.widget.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowBluetoothLeAdvertiser;
import java.nio.*;
import java.util.*;
import java.time.Duration;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={31,35},manifest=Config.NONE,shadows=BleTest.Sender.class,qualifiers="w390dp-h844dp-normal-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BleTest {
    @Implements(BluetoothLeAdvertiser.class)
    public static class Sender extends ShadowBluetoothLeAdvertiser {
        static final Map<AdvertiseCallback,AdvertiseData> active=new HashMap<>();
        static final Map<AdvertisingSetCallback,AdvertiseData> extended=new HashMap<>();
        static final List<AdvertiseData> all=new ArrayList<>();
        @Implementation protected void startAdvertising(AdvertiseSettings settings,AdvertiseData data,AdvertiseCallback cb){
            assertFalse(settings.isConnectable());assertFalse(data.getIncludeDeviceName());
            assertEquals(1,data.getServiceUuids().size());
            assertTrue(data.getManufacturerSpecificData().size()==0);
            assertTrue(data.getServiceData().isEmpty());
            active.put(cb,data);all.add(data);cb.onStartSuccess(settings);
        }
        @Implementation protected void stopAdvertising(AdvertiseCallback cb){active.remove(cb);}
        @Implementation protected void startAdvertisingSet(AdvertisingSetParameters settings,AdvertiseData data,
            AdvertiseData response,PeriodicAdvertisingParameters periodic,AdvertiseData periodData,int duration,
            int maxEvents,AdvertisingSetCallback cb){
            assertFalse(settings.isConnectable());assertFalse(settings.isScannable());
            assertFalse(settings.isLegacy());assertNull(response);assertNull(periodic);assertNull(periodData);
            assertEquals(1000,duration);assertEquals(0,maxEvents);
            assertEquals(BluetoothDevice.PHY_LE_CODED,settings.getPrimaryPhy());
            assertEquals(BluetoothDevice.PHY_LE_CODED,settings.getSecondaryPhy());
            assertFalse(data.getIncludeDeviceName());assertEquals(1,data.getServiceUuids().size());
            assertTrue(data.getManufacturerSpecificData().size()==0);assertTrue(data.getServiceData().isEmpty());
            extended.put(cb,data);all.add(data);cb.onAdvertisingSetStarted(null,0,AdvertisingSetCallback.ADVERTISE_SUCCESS);
        }
        @Implementation protected void stopAdvertisingSet(AdvertisingSetCallback cb){extended.remove(cb);}
    }
    static Object get(Main a,String id)throws Exception{
        Field f=Main.class.getDeclaredField(id);f.setAccessible(true);return f.get(a);
    }
    static TextView view(Main a,String id)throws Exception{return (TextView)get(a,id);}
    static void tick(long ms){shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    static void snap(Main a,String name)throws Exception{
        String path=System.getProperty("roomtone.frames");if(path==null||Build.VERSION.SDK_INT!=35)return;
        View v=(View)get(a,"root");int sw=390,sh=800;
        v.measure(View.MeasureSpec.makeMeasureSpec(sw,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(sh,View.MeasureSpec.EXACTLY));
        v.layout(0,0,sw,sh);
        Bitmap image=Bitmap.createBitmap(sw,sh,Bitmap.Config.ARGB_8888);v.draw(new Canvas(image));
        try(FileOutputStream stream=new FileOutputStream(path+"/"+name+".png")){
            image.compress(Bitmap.CompressFormat.PNG,100,stream);
        }
    }
    static void launch(Main a,String me,String partner)throws Exception{
        shadowOf(a.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_ADVERTISE);
        BluetoothAdapter adapter=(BluetoothAdapter)get(a,"adapter");
        shadowOf(adapter).setEnabled(true);
        view(a,"name").setText(me);view(a,"other").setText(partner);view(a,"code").setText("474839");
        view(a,"start").performClick();tick(0);
        assertNotNull(get(a,"beacon"));
    }
    static void deliver(BluetoothAdapter adapter,UUID marker){
        deliver(adapter,marker,false);
    }
    static void deliver(BluetoothAdapter adapter,UUID marker,boolean coded){
        byte[] payload=ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN)
            .put((byte)17).put((byte)7).putLong(marker.getLeastSignificantBits()).putLong(marker.getMostSignificantBits()).array();
        ScanRecord record=ScanRecord.parseFromBytes(payload);
        BluetoothDevice dev=adapter.getRemoteDevice("00:01:02:03:04:05");
        ScanResult r=coded?new ScanResult(dev,0,BluetoothDevice.PHY_LE_CODED,BluetoothDevice.PHY_LE_CODED,1,3,-75,0,record,SystemClock.elapsedRealtimeNanos())
            :new ScanResult(dev,record,-60,SystemClock.elapsedRealtimeNanos());
        for(ScanCallback cb:shadowOf(adapter.getBluetoothLeScanner()).getScanCallbacks())
            cb.onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES,r);
    }
    static void simulate(BluetoothAdapter adapter,int ms){
        for(int t=0;t<ms;t+=100){
            for(AdvertiseData data:Sender.active.values())
                deliver(adapter,data.getServiceUuids().get(0).getUuid());
            for(AdvertiseData data:Sender.extended.values())
                deliver(adapter,data.getServiceUuids().get(0).getUuid(),true);
            tick(100);
        }
    }
    @Test @Config(sdk=35) public void codedDelivery()throws Exception{
        Sender.all.clear();Sender.active.clear();Sender.extended.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();
        ((CheckBox)get(a,"coded")).setChecked(true);((CheckBox)get(b,"coded")).setChecked(true);
        launch(a,"Anna","Leo");launch(b,"Leo","Anna");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        for(org.robolectric.shadows.ShadowBluetoothLeScanner.ScanParams p:shadowOf(ad.getBluetoothLeScanner()).getActiveScans()){
            assertFalse(p.scanSettings().getLegacy());
            assertEquals(BluetoothDevice.PHY_LE_CODED,p.scanSettings().getPhy());
        }
        Timing.Decoder rb=(Timing.Decoder)get(b,"decoder");
        deliver(ad,Timing.marker("474839","Anna","Leo"),false);tick(0);assertEquals(0,rb.bursts());
        view(a,"letter").setText("B");view(a,"send").performClick();tick(0);
        simulate(ad,1100);assertTrue(Sender.active.isEmpty());assertEquals(1,Sender.extended.size());
        snap(b,"coded");
        simulate(ad,18000);
        assertEquals(3,Sender.all.size());assertEquals('B',rb.byCount);assertTrue(Sender.extended.isEmpty());
        view(a,"announce").performClick();tick(0);assertEquals(1,Sender.extended.size());
        ac.pause().stop().destroy();bc.pause().stop().destroy();assertTrue(Sender.extended.isEmpty());
    }
    @Test public void unsupportedCoded()throws Exception{
        Sender.all.clear();Sender.active.clear();Sender.extended.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        shadowOf(a.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_ADVERTISE);
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        shadowOf(ad).setEnabled(true);shadowOf(ad).setIsLeExtendedAdvertisingSupported(false);
        view(a,"name").setText("Anna");view(a,"other").setText("Leo");view(a,"code").setText("474839");
        ((CheckBox)get(a,"coded")).setChecked(true);
        view(a,"start").performClick();tick(0);assertNull(get(a,"beacon"));assertTrue(Sender.all.isEmpty());
        assertTrue(view(a,"note").getText().toString().contains("Uncheck"));
        ((CheckBox)get(a,"coded")).setChecked(false);view(a,"start").performClick();tick(0);
        assertNotNull(get(a,"beacon"));assertFalse(((Beacon)get(a,"beacon")).isCoded());
        shadowOf(ad).setIsLeExtendedAdvertisingSupported(true);
        ac.pause().stop().destroy();
    }
    @Test public void invalidInputAndScannerFailure()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get();
        view(a,"name").setText("Anna");view(a,"other").setText("ANNA");view(a,"code").setText("474839");
        view(a,"start").performClick();tick(0);
        assertNull(get(a,"beacon"));assertTrue(view(a,"note").getText().toString().contains("different"));
        view(a,"other").setText("Leo");view(a,"code").setText("4748");
        view(a,"start").performClick();tick(0);
        assertNull(get(a,"beacon"));assertTrue(view(a,"note").getText().toString().contains("six digits"));
        assertTrue(Sender.all.isEmpty());
        launch(a,"Anna","Leo");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        view(a,"announce").performClick();tick(0);assertEquals(1,Sender.active.size());
        ScanCallback cb=shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().iterator().next();
        cb.onScanFailed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR);tick(0);
        assertNull(get(a,"beacon"));assertTrue(Sender.active.isEmpty());
        assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
        assertEquals("",view(a,"name").getText().toString());assertEquals("",view(a,"code").getText().toString());
        ac.pause().stop().destroy();
    }
    @Test public void leavesSetupAndRadioDisabled()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        view(a,"name").setText("Anna");view(a,"code").setText("053123");
        ac.pause().resume();tick(0);
        assertEquals("",view(a,"name").getText().toString());assertEquals("",view(a,"code").getText().toString());
        launch(a,"Anna","Leo");
        view(a,"announce").performClick();tick(500);
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");shadowOf(ad).setEnabled(false);
        tick(2300);assertNull(get(a,"beacon"));assertTrue(Sender.active.isEmpty());
        assertEquals("",view(a,"name").getText().toString());assertNull(get(a,"partner"));
        shadowOf(ad).setEnabled(true);ac.pause().stop().destroy();
    }
    @Test public void bothDirectionsAndLoss()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();launch(a,"Anna","Leo");launch(b,"Leo","Anna");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        Timing.Decoder ra=(Timing.Decoder)get(a,"decoder"),rb=(Timing.Decoder)get(b,"decoder");
        view(a,"announce").performClick();view(b,"announce").performClick();tick(0);simulate(ad,1000);
        assertTrue(ra.recent(SystemClock.elapsedRealtime()));assertTrue(rb.recent(SystemClock.elapsedRealtime()));
        assertEquals(2,Sender.active.size());
        view(a,"announce").performClick();view(b,"announce").performClick();tick(0);simulate(ad,8500);
        view(a,"letter").setText("B");view(a,"send").performClick();tick(0);
        simulate(ad,9000);tick(9800); // Suppress every scan callback for burst 3 and the following gap.
        assertEquals(5,Sender.all.size());assertEquals('A',rb.byCount);assertEquals(2,rb.finished);
        ac.pause().stop().destroy();bc.pause().stop().destroy();
        assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
    }
    @Test public void checkedDelivery()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();launch(a,"Anna","Leo");launch(b,"Leo","Anna");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        Timing.Decoder rb=(Timing.Decoder)get(b,"decoder");
        view(a,"checked").performClick();view(b,"checked").performClick();
        view(a,"letter").setText("B");tick(0);
        assertTrue(view(a,"tx").getText().toString().contains("29.9 s"));
        snap(a,"compose");
        view(a,"send").performClick();tick(0);simulate(ad,30400);
        assertEquals(4,Sender.all.size());
        assertEquals('B',rb.byChecked);assertTrue(view(b,"received").getText().toString().contains("Checked  B"));
        snap(b,"checked");
        view(a,"letter").setText("B");view(a,"send").performClick();tick(0);
        simulate(ad,16500);tick(14000);
        assertEquals(8,Sender.all.size());assertEquals(3,rb.finished);assertEquals('?',rb.byChecked);
        assertTrue(view(b,"received").getText().toString().contains("Check failed"));
        snap(b,"rejected");
        simulate(ad,16000);assertFalse(rb.hasResult());assertEquals("No letter decoded",view(b,"received").getText().toString());
        view(a,"letter").setText("Z");view(a,"send").performClick();tick(0);
        simulate(ad,41000);assertEquals('Z',rb.byChecked);
        for(AdvertiseData d:Sender.all)assertSame(Sender.all.get(0),d);
        ac.pause().stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void rangeTrial()throws Exception{
        Sender.all.clear();Sender.active.clear();Sender.extended.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();launch(a,"Anna","Leo");launch(b,"Leo","Anna");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        view(a,"switchPage").performClick();view(b,"switchPage").performClick();tick(0);
        Meter ma=(Meter)get(a,"meter"),mb=(Meter)get(b,"meter");
        view(a,"send").performClick();tick(0);
        // All ten windows detected, but only the first eight observed for more than 0.5 s.
        simulate(ad,36000);
        simulate(ad,100);tick(4400);simulate(ad,100);tick(9700);
        assertEquals(10,Sender.all.size());assertEquals(0,ma.bursts());
        assertEquals(10,mb.bursts());assertEquals(8,mb.fits());assertEquals(122,mb.reports());
        assertFalse(((Timing.Decoder)get(b,"decoder")).hasResult());
        snap(b,"range");
        view(b,"resetMeter").performClick();tick(0);assertEquals(0,mb.bursts());
        view(b,"send").performClick();tick(0);
        tick(9000);simulate(ad,42000);assertEquals(8,ma.bursts());assertEquals(8,ma.fits());
        assertEquals(20,Sender.all.size());
        assertTrue(view(a,"switchPage").isEnabled());view(a,"switchPage").performClick();tick(0);
        assertEquals(0,ma.bursts());assertEquals(0,ma.fits());assertEquals(0,ma.reports());
        assertNotNull(get(a,"letter"));assertEquals(2,shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().size());
        ac.pause().stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void quickWords()throws Exception{
        Sender.all.clear();Sender.active.clear();Sender.extended.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();launch(a,"Anna","Leo");launch(b,"Leo","Anna");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        Timing.Decoder rb=(Timing.Decoder)get(b,"decoder");
        view(a,"words").performClick();view(b,"words").performClick();tick(300);
        snap(a,"words");assertEquals(View.GONE,((View)get(a,"entry")).getVisibility());
        Button[] pad=(Button[])get(a,"wordButtons");
        for(int i=0;i<4;i++){
            pad[i].performClick();tick(0);
            assertEquals(View.GONE,((View)get(a,"wordPad")).getVisibility());
            simulate(ad,(int)Timing.elapsed(Timing.sequence((char)('A'+i),Timing.WORDS),Timing.WORDS)+300);
            assertEquals((char)('A'+i),rb.byWord);assertEquals(2,rb.finished);
            assertTrue(view(b,"received").getText().toString().contains(Timing.WORD[i]));
            assertEquals(View.VISIBLE,((View)get(a,"wordPad")).getVisibility());
            if(i==1)snap(b,"yes");
        }
        pad[0].performClick();tick(0);simulate(ad,2000);tick(13500);
        assertEquals('?',rb.byWord);assertTrue(view(b,"received").getText().toString().contains("Check failed"));
        assertEquals(10,Sender.all.size());for(AdvertiseData d:Sender.all)assertSame(Sender.all.get(0),d);
        view(a,"counts").performClick();tick(0);
        assertEquals(View.VISIBLE,((View)get(a,"entry")).getVisibility());
        ac.pause().stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void manualPresence()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();
        launch(a,"Anna","Leo");launch(b,"Leo","Anna");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        assertTrue(Sender.active.isEmpty());
        Timing.Decoder ra=(Timing.Decoder)get(a,"decoder"),rb=(Timing.Decoder)get(b,"decoder");
        view(a,"announce").performClick();tick(0);
        assertEquals(1,Sender.active.size());
        simulate(ad,1600);snap(a,"announcing");snap(b,"aware");
        assertTrue(rb.recent(SystemClock.elapsedRealtime()));assertEquals(0,ra.bursts());
        assertFalse(view(a,"send").isEnabled());
        view(a,"announce").performClick();tick(0);assertTrue(Sender.active.isEmpty());
        simulate(ad,1400);assertTrue(rb.recent(SystemClock.elapsedRealtime()));
        simulate(ad,1600);assertFalse(rb.recent(SystemClock.elapsedRealtime()));
        snap(b,"quiet");
        view(a,"announce").performClick();tick(0);
        simulate(ad,6100);assertTrue(Sender.active.isEmpty());
        assertEquals(2,rb.bursts());assertFalse(view(a,"send").isEnabled());
        simulate(ad,8300);assertEquals('A',rb.byCount);assertEquals('A',rb.byDuration);
        assertTrue(view(a,"send").isEnabled());assertSame(Sender.all.get(0),Sender.all.get(1));
        view(b,"announce").performClick();tick(0);simulate(ad,1100);assertEquals(1,ra.bursts());
        bc.pause();tick(0);assertTrue(Sender.active.isEmpty());
        ac.pause().stop().destroy();bc.stop().destroy();
        assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
    }
    @Test public void exchange()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();
        snap(a,"setup");
        launch(a,"Anna","Leo");launch(b,"Leo","Anna");
        BluetoothAdapter ad=(BluetoothAdapter)get(b,"adapter");
        assertEquals(2,shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().size());
        Timing.Decoder ra=(Timing.Decoder)get(a,"decoder"),rb=(Timing.Decoder)get(b,"decoder");
        deliver(ad,Timing.marker("123456","Anna","Leo"));tick(0);
        assertEquals(0,rb.bursts());
        view(a,"letter").setText("B");view(a,"send").performClick();tick(0);
        simulate(ad,9800);snap(b,"seen");snap(a,"send");
        assertEquals(3,rb.bursts());assertEquals(0,ra.bursts());
        assertEquals(3,Sender.all.size());
        assertSame(Sender.all.get(0),Sender.all.get(1));assertSame(Sender.all.get(1),Sender.all.get(2));
        simulate(ad,9000);assertTrue(Sender.active.isEmpty());assertEquals('B',rb.byCount);assertEquals('S',rb.byDuration);
        snap(b,"received");
        view(b,"morse").performClick();view(b,"letter").setText("A");view(b,"send").performClick();tick(0);
        simulate(ad,17500);assertEquals('A',ra.byDuration);assertFalse(rb.hasResult());
        view(a,"letter").setText("Z");view(a,"send").performClick();tick(0);assertFalse(Sender.active.isEmpty());
        ac.pause();tick(0);assertTrue(Sender.active.isEmpty());assertFalse(ra.hasResult());
        assertEquals(1,shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().size());
        assertNull(get(a,"beacon"));
        tick(300000);assertNull(get(b,"beacon"));
        assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
        ac.stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void capabilityCheckIsLocal()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        shadowOf(a.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_ADVERTISE);
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");shadowOf(ad).setEnabled(true);
        shadowOf(ad).setIsLeExtendedAdvertisingSupported(true);
        view(a,"capabilities").performClick();tick(0);
        assertEquals(View.VISIBLE,view(a,"phoneInfo").getVisibility());
        assertTrue(view(a,"phoneInfo").getText().toString().contains("Extended capacity"));
        snap(a,"capabilities");
        view(a,"capabilities").performClick();tick(0);
        assertEquals(View.GONE,view(a,"phoneInfo").getVisibility());
        shadowOf(ad).setIsLeExtendedAdvertisingSupported(false);
        view(a,"capabilities").performClick();tick(0);
        assertTrue(view(a,"phoneInfo").getText().toString().contains("Needs 217"));
        assertTrue(Sender.all.isEmpty());assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
        assertEquals("",view(a,"name").getText().toString());assertEquals("",view(a,"code").getText().toString());
        shadowOf(ad).setIsLeExtendedAdvertisingSupported(true);ac.pause().stop().destroy();
    }
}
