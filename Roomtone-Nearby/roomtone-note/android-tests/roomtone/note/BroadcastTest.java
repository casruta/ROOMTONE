package roomtone.note;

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
@Config(sdk={31,35},manifest=Config.NONE,shadows=BroadcastTest.Sender.class,qualifiers="w390dp-h844dp-normal-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class BroadcastTest {
    static class Packet {
        final AdvertiseData data;final int phy;
        Packet(AdvertiseData data,int phy){this.data=data;this.phy=phy;}
        byte[] frame(){return data.getServiceData().get(data.getServiceUuids().get(0));}
    }
    @Implements(BluetoothLeAdvertiser.class)
    public static class Sender extends ShadowBluetoothLeAdvertiser {
        static final Map<AdvertisingSetCallback,Packet> active=new HashMap<>();
        static final List<Packet> all=new ArrayList<>();
        static int delay=40;
        @Implementation protected void startAdvertisingSet(AdvertisingSetParameters s,AdvertiseData d,AdvertiseData response,
            PeriodicAdvertisingParameters periodic,AdvertiseData periodicData,int duration,int events,AdvertisingSetCallback cb){
            assertFalse(s.isLegacy());assertFalse(s.isScannable());assertFalse(s.isConnectable());
            assertEquals(s.getPrimaryPhy(),s.getSecondaryPhy());assertNull(response);assertNull(periodic);assertNull(periodicData);
            assertFalse(d.getIncludeDeviceName());assertFalse(d.getIncludeTxPowerLevel());assertEquals(1,d.getServiceUuids().size());
            assertTrue(d.getManufacturerSpecificData().size()==0);assertEquals(1,d.getServiceData().size());
            assertTrue(duration>0&&duration<=9500);assertEquals(0,events);
            Packet packet=new Packet(d,s.getPrimaryPhy());assertTrue(packet.frame().length<=Protocol.FRAME_LIMIT);
            active.put(cb,packet);all.add(packet);
            new Handler(Looper.getMainLooper()).postDelayed(()->cb.onAdvertisingSetStarted(null,0,AdvertisingSetCallback.ADVERTISE_SUCCESS),delay);
        }
        @Implementation protected void stopAdvertisingSet(AdvertisingSetCallback cb){
            Packet old=active.remove(cb);
            if(old!=null)new Handler(Looper.getMainLooper()).postDelayed(()->cb.onAdvertisingSetStopped(null),delay);
        }
    }
    static Object get(Main a,String key)throws Exception{
        Field f=Main.class.getDeclaredField(key);f.setAccessible(true);return f.get(a);
    }
    static TextView v(Main a,String key)throws Exception{return (TextView)get(a,key);}
    static String bubble(Main a,boolean mine)throws Exception{
        android.widget.LinearLayout stack=(android.widget.LinearLayout)get(a,"thread");
        for(int i=stack.getChildCount()-1;i>=0;i--){
            android.widget.LinearLayout row=(android.widget.LinearLayout)stack.getChildAt(i);
            if(((Exchange.Message)row.getTag()).mine==mine)
                return ((android.widget.TextView)row.getChildAt(1)).getText().toString();
        }
        return "—";
    }
    static String txt(Main a,String key)throws Exception{return v(a,key).getText().toString();}
    static Exchange ex(Main a)throws Exception{return (Exchange)get(a,"exchange");}
    static void tick(long ms){shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    static void snap(Main a,String name)throws Exception{
        String path=System.getProperty("roomtone.frames");if(path==null||Build.VERSION.SDK_INT!=35)return;
        View root=(View)get(a,"root");int sw=390,sh=800;
        root.measure(View.MeasureSpec.makeMeasureSpec(sw,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(sh,View.MeasureSpec.EXACTLY));
        root.layout(0,0,sw,sh);
        Bitmap image=Bitmap.createBitmap(sw,sh,Bitmap.Config.ARGB_8888);root.draw(new Canvas(image));
        try(FileOutputStream stream=new FileOutputStream(path+"/"+name+".png")){image.compress(Bitmap.CompressFormat.PNG,100,stream);}
    }
    static void init(){Sender.active.clear();Sender.all.clear();Sender.delay=40;}
    static void launch(Main a,String me,String partner,boolean coded)throws Exception{
        shadowOf(a.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_ADVERTISE);
        BluetoothAdapter adapter=(BluetoothAdapter)get(a,"adapter");shadowOf(adapter).setEnabled(true);
        v(a,"name").setText(me);v(a,"other").setText(partner);v(a,"code").setText("474839");
        ((CheckBox)get(a,"coded")).setChecked(coded);
        v(a,"start").performClick();tick(0);
        assertNotNull("expected meeting, got "+(get(a,"note")==null?"another page":txt(a,"note")),ex(a));
    }
    static void deliver(BluetoothAdapter ad,Packet packet){
        UUID id=packet.data.getServiceUuids().get(0).getUuid();
        byte[] d=packet.frame();
        byte[] payload=ByteBuffer.allocate(36+d.length).order(ByteOrder.LITTLE_ENDIAN)
            .put((byte)17).put((byte)7).putLong(id.getLeastSignificantBits()).putLong(id.getMostSignificantBits())
            .put((byte)(17+d.length)).put((byte)33).putLong(id.getLeastSignificantBits()).putLong(id.getMostSignificantBits())
            .put(d).array();
        assertTrue(payload.length<=217);
        ScanRecord rec=ScanRecord.parseFromBytes(payload);
        assertArrayEquals(d,rec.getServiceData(new ParcelUuid(id)));
        BluetoothDevice dev=ad.getRemoteDevice("00:01:02:03:04:05");
        ScanResult r=new ScanResult(dev,0,packet.phy,packet.phy,1,3,-66,0,rec,SystemClock.elapsedRealtimeNanos());
        for(ScanCallback cb:shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks())cb.onScanResult(1,r);
    }
    static void run(BluetoothAdapter ad,int ms,int omit){
        for(int i=0;i<ms;i+=100){
            for(Packet packet:Sender.active.values())if(packet.frame()[0]!=omit)deliver(ad,packet);
            tick(100);
        }
    }
    static void pair(Main a,Main b,BluetoothAdapter ad,boolean coded)throws Exception{
        launch(a,"Anna","Leo",coded);launch(b,"Leo","Anna",coded);
        assertEquals(2,Sender.active.size());assertFalse(v(a,"match").isEnabled());
        run(ad,650,-1);
        assertTrue(v(a,"match").isEnabled());assertEquals(ex(a).digits(),ex(b).digits());assertNotNull(ex(a).digits());
        assertEquals(txt(a,"digits"),txt(b,"digits"));assertEquals(7,txt(a,"digits").length());
        snap(a,"compare");v(a,"match").performClick();run(ad,700,-1);
        assertTrue(ex(a).localOK());assertFalse(ex(b).localOK());assertNull(get(a,"draft"));assertNull(get(b,"draft"));
        v(b,"match").performClick();run(ad,4500,-1);
        assertTrue(ex(a).ready());assertTrue(ex(b).ready());assertTrue(Sender.active.isEmpty());
        assertNotNull(get(a,"draft"));assertNotNull(get(b,"draft"));
    }
    @Test public void bothWays()throws Exception{
        init();ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup(),bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();snap(a,"setup");
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        ((CheckBox)get(a,"moreTime")).setChecked(true);
        pair(a,b,ad,false);assertEquals(15,ex(a).seconds);assertEquals(15,ex(b).seconds);snap(b,"ready");
        String line="Meet by the blue door?";
        v(a,"draft").setText(line);assertTrue(v(a,"send").isEnabled());
        v(a,"send").performClick();run(ad,1000,-1);
        assertEquals("",txt(a,"draft"));assertEquals(line,bubble(a,true));
        assertEquals(line,bubble(b,false));assertEquals(Exchange.DELIVERED,ex(a).status);
        int tap=android.view.HapticFeedbackConstants.CLOCK_TICK;
        assertEquals(tap,shadowOf((View)get(b,"root")).lastHapticFeedbackPerformed());
        assertNotEquals(tap,shadowOf((View)get(a,"root")).lastHapticFeedbackPerformed());
        ((Button[])get(b,"quick"))[1].performClick();run(ad,2500,-1);
        assertEquals("Yes",bubble(a,false));assertEquals(Exchange.DELIVERED,ex(b).status);snap(a,"arrived");
        run(ad,16500,-1);
        assertEquals("—",bubble(a,false));assertEquals("—",bubble(a,true));
        assertEquals("—",bubble(b,false));assertEquals("—",bubble(b,true));
        assertTrue(Sender.active.isEmpty());snap(b,"cleared");
        v(a,"draft").setText("New note");v(a,"send").performClick();tick(0);assertFalse(Sender.active.isEmpty());
        ac.pause();tick(350);assertTrue(Sender.active.isEmpty());assertNull(ex(a));
        assertEquals("",txt(a,"name"));assertEquals(1,shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().size());
        tick(300000);assertNull(ex(b));assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
        ac.stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void lostReceipt()throws Exception{
        init();ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup(),bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        pair(a,b,ad,false);((Button[])get(a,"quick"))[0].performClick();run(ad,10000,Protocol.RECEIPT);
        assertEquals(Exchange.UNCERTAIN,ex(a).status);assertEquals("Here",bubble(b,false));snap(a,"unknown");
        run(ad,5700,-1);assertNull(ex(b).received);assertNull(ex(a).sent);
        ac.pause().stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void longTimerAndMutedArrivals()throws Exception{
        init();ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup(),bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        for(Main phone:new Main[]{a,b})((CheckBox)get(phone,"moreTime")).setChecked(true);
        pair(a,b,ad,false);
        assertEquals(35,ex(a).seconds);assertEquals(35,ex(b).seconds);
        v(b,"tapSwitch").performClick();
        EditText input=(EditText)v(a,"draft");input.setText("Keep me");
        for(String large:new String[]{"🌳".repeat(41),"x".repeat(161),"x".repeat(50_000),"x".repeat(75_000)}){
            input.getText().replace(0,input.length(),large);
            assertEquals("Keep me",txt(a,"draft"));assertFalse(v(a,"send").isEnabled());
            assertEquals(View.VISIBLE,v(a,"sizeAlert").getVisibility());
            v(a,"send").performClick();assertNull(ex(a).sent);
            v(a,"sizeAlert").performClick();assertTrue(v(a,"send").isEnabled());
        }
        input.setText("OK");v(a,"send").performClick();run(ad,3400,-1);
        int tap=android.view.HapticFeedbackConstants.CLOCK_TICK;
        assertNotEquals(tap,shadowOf((View)get(b,"root")).lastHapticFeedbackPerformed());
        v(b,"tapSwitch").performClick();
        input.setText("OK");v(a,"send").performClick();run(ad,900,-1);
        assertEquals(tap,shadowOf((View)get(b,"root")).lastHapticFeedbackPerformed());
        LinearLayout list=(LinearLayout)get(b,"thread");assertEquals(2,list.getChildCount());
        run(ad,16000,-1);assertEquals(2,list.getChildCount());
        run(ad,15400,-1);assertEquals(1,list.getChildCount());
        run(ad,3500,-1);assertEquals(0,list.getChildCount());
        ac.pause().stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void separateRoomsAndUnavailableRadio()throws Exception{
        init();ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup(),bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");
        v(a,"name").setText("Anna");v(a,"code").setText("002299");
        ac.pause().resume();tick(0);assertEquals("",txt(a,"name"));assertEquals("",txt(a,"code"));
        launch(a,"Anna","Leo",false);launch(b,"Leo","Eli",false);run(ad,4000,-1);
        assertNull(ex(a).digits());assertNull(ex(b).digits());assertFalse(v(a,"match").isEnabled());
        shadowOf(ad).setEnabled(false);tick(2200);
        assertNull(ex(a));assertNull(ex(b));assertTrue(Sender.active.isEmpty());
        shadowOf(ad).setEnabled(true);ac.pause().stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void stopDuringStartAndCallbackTimeout()throws Exception{
        init();ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        Sender.delay=600;launch(a,"Anna","Leo",false);
        v(a,"finish").performClick();tick(1000);assertTrue(Sender.active.isEmpty());assertNull(ex(a));
        Sender.delay=5000;launch(a,"Anna","Leo",false);tick(6000);
        assertTrue(Sender.active.isEmpty());assertNull(ex(a));assertTrue(txt(a,"note").contains("did not respond"));
        assertEquals("",txt(a,"other"));assertEquals("",txt(a,"code"));
        ac.pause().stop().destroy();Sender.delay=40;
    }
    @Test @Config(sdk=35) public void codedAndMaximum()throws Exception{
        init();ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup(),bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(),b=bc.get();BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");((CheckBox)get(a,"moreTime")).setChecked(true);
        ((CheckBox)get(b,"moreTime")).setChecked(true);
        pair(a,b,ad,true);assertEquals(35,ex(a).seconds);assertEquals(35,ex(b).seconds);
        String max="A".repeat(160);v(a,"draft").setText("💡".repeat(41));assertFalse(v(a,"send").isEnabled());
        v(a,"draft").setText(max);v(a,"send").performClick();
        v(b,"draft").setText("Another direction");v(b,"send").performClick();
        run(ad,4200,-1);assertEquals(max,bubble(b,false));assertEquals("Another direction",bubble(a,false));
        assertEquals(Exchange.DELIVERED,ex(a).status);assertEquals(Exchange.DELIVERED,ex(b).status);
        for(Packet p:Sender.all)assertEquals(BluetoothDevice.PHY_LE_CODED,p.phy);
        snap(b,"maximum");
        ac.pause().stop().destroy();bc.pause().stop().destroy();
    }
    @Test public void capabilityCheckIsLocal()throws Exception{
        Sender.all.clear();Sender.active.clear();
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        shadowOf(a.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_ADVERTISE);
        BluetoothAdapter ad=(BluetoothAdapter)get(a,"adapter");shadowOf(ad).setEnabled(true);
        shadowOf(ad).setIsLeExtendedAdvertisingSupported(true);
        v(a,"capabilities").performClick();tick(0);
        assertEquals(View.VISIBLE,v(a,"phoneInfo").getVisibility());
        assertTrue(v(a,"phoneInfo").getText().toString().contains("Extended capacity"));
        snap(a,"capabilities");
        v(a,"capabilities").performClick();tick(0);
        assertEquals(View.GONE,v(a,"phoneInfo").getVisibility());
        shadowOf(ad).setIsLeExtendedAdvertisingSupported(false);
        v(a,"capabilities").performClick();tick(0);
        assertTrue(v(a,"phoneInfo").getText().toString().contains("Needs 217"));
        assertTrue(Sender.all.isEmpty());assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
        assertEquals("",v(a,"name").getText().toString());assertEquals("",v(a,"code").getText().toString());
        shadowOf(ad).setIsLeExtendedAdvertisingSupported(true);ac.pause().stop().destroy();
    }
}
