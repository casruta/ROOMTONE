package roomtone.join;

import android.Manifest;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Build;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;
import java.io.*;
import java.lang.reflect.Field;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;
import org.robolectric.shadows.ShadowBluetoothGatt;
import org.robolectric.shadow.api.Shadow;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** An Android activity and a separate Swift process. Only the two Bluetooth
 * framework boundaries are replaced. No actual advertising or scanning. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={31,35},manifest=Config.NONE,shadows=JoinTest.Gatt.class,qualifiers="w390dp-h844dp-normal-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class JoinTest {
    @Implements(BluetoothGatt.class)
    public static class Gatt extends ShadowBluetoothGatt {
        @RealObject BluetoothGatt real;
        boolean subscribed,stalled,closed;
        int old,newer;
        List<String> chunks=new ArrayList<>();
        @Implementation protected boolean requestMtu(int mtu){
            assertEquals(185,mtu);
            if(Build.VERSION.SDK_INT<33)return false;
            getGattCallback().onMtuChanged(real,185,BluetoothGatt.GATT_SUCCESS);
            return true;
        }
        private void descriptor(BluetoothGattDescriptor d,byte[] value){
            assertEquals(JoinLink.CCCD,d.getUuid());
            assertArrayEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,value);
            subscribed=true;
            getGattCallback().onDescriptorWrite(real,d,BluetoothGatt.GATT_SUCCESS);
        }
        @Implementation(minSdk=33) protected int writeDescriptor(BluetoothGattDescriptor d,byte[] data){
            descriptor(d,data);return 0;
        }
        @Implementation protected boolean writeDescriptor(BluetoothGattDescriptor d){
            descriptor(d,d.getValue());return true;
        }
        private void write(BluetoothGattCharacteristic c,byte[] value,int type){
            assertTrue(subscribed);assertEquals(Fragments.WRITE,c.getUuid());
            assertEquals(BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,type);
            assertTrue(value.length>=3&&value.length<=(Build.VERSION.SDK_INT>=33?181:20));
            chunks.add(Base64.getEncoder().encodeToString(value));
            if(!stalled)getGattCallback().onCharacteristicWrite(real,c,BluetoothGatt.GATT_SUCCESS);
        }
        @Implementation protected boolean writeCharacteristic(BluetoothGattCharacteristic c){
            old++;write(c,c.getValue(),c.getWriteType());return true;
        }
        @Implementation(minSdk=33) protected int writeCharacteristic(BluetoothGattCharacteristic c,byte[] value,int type){
            newer++;write(c,value,type);return 0;
        }
        @Implementation protected void disconnect(){}
        @Implementation protected void close(){closed=true;}
    }
    static Object value(Main a,String key)throws Exception{
        Field f=Main.class.getDeclaredField(key);f.setAccessible(true);return f.get(a);
    }
    static TextView v(Main a,String key)throws Exception{return (TextView)value(a,key);}
    static String bubble(Main a,boolean mine)throws Exception{
        android.widget.LinearLayout stack=(android.widget.LinearLayout)value(a,"thread");
        for(int i=stack.getChildCount()-1;i>=0;i--){
            android.widget.LinearLayout row=(android.widget.LinearLayout)stack.getChildAt(i);
            if(((Exchange.Message)row.getTag()).mine==mine)
                return ((android.widget.TextView)row.getChildAt(1)).getText().toString();
        }
        return "—";
    }
    static String text(Main a,String key)throws Exception{return v(a,key).getText().toString();}
    static Exchange exchange(Main a)throws Exception{return (Exchange)value(a,"exchange");}
    static void tick(long ms){shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    static void snap(Main a,String name)throws Exception{
        String path=System.getProperty("roomtone.frames");if(path==null||Build.VERSION.SDK_INT!=35)return;
        View root=(View)value(a,"root");int sw=390,sh=800;
        root.measure(View.MeasureSpec.makeMeasureSpec(sw,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(sh,View.MeasureSpec.EXACTLY));
        root.layout(0,0,sw,sh);
        Bitmap image=Bitmap.createBitmap(sw,sh,Bitmap.Config.ARGB_8888);root.draw(new Canvas(image));
        try(FileOutputStream stream=new FileOutputStream(path+"/"+name+".png")){image.compress(Bitmap.CompressFormat.PNG,100,stream);}
    }
    static BluetoothAdapter launch(Main a)throws Exception {
        shadowOf(a.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN);
        BluetoothAdapter ad=(BluetoothAdapter)value(a,"adapter");shadowOf(ad).setEnabled(true);
        v(a,"name").setText("Sana");v(a,"other").setText("Arun");v(a,"code").setText("029573");
        v(a,"start").performClick();tick(0);
        assertNotNull(exchange(a));return ad;
    }
    static void advertise(BluetoothAdapter ad,BluetoothDevice device,UUID service,boolean connectable){
        byte[] data=ByteBuffer.allocate(18).order(ByteOrder.LITTLE_ENDIAN)
            .put((byte)17).put((byte)7).putLong(service.getLeastSignificantBits()).putLong(service.getMostSignificantBits()).array();
        ScanRecord record=ScanRecord.parseFromBytes(data);
        ScanResult result=new ScanResult(device,connectable?17:16,1,0,255,127,-50,0,record,SystemClock.elapsedRealtimeNanos());
        for(ScanCallback callback:new ArrayList<>(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks()))
            callback.onScanResult(ScanSettings.CALLBACK_TYPE_ALL_MATCHES,result);
        tick(0);
    }
    static class Phone implements AutoCloseable {
        final java.lang.Process peer;
        final BufferedReader from;
        final PrintWriter to;
        final UUID service;
        Gatt gatt;
        BluetoothGattCharacteristic output;
        Phone()throws Exception{this(false);}
        Phone(boolean longer)throws Exception{
            peer=new ProcessBuilder(System.getProperty("roomtone.swift"),"--peer",Build.VERSION.SDK_INT>=33?"--wide":"--small",longer?"--long":"--short").redirectError(ProcessBuilder.Redirect.INHERIT).start();
            from=new BufferedReader(new InputStreamReader(peer.getInputStream(),StandardCharsets.UTF_8));
            to=new PrintWriter(peer.getOutputStream(),true);
            String[] ids=from.readLine().split(" ");
            service=UUID.fromString(ids[0]);
            assertEquals(Fragments.WRITE,UUID.fromString(ids[1]));
            assertEquals(Fragments.NOTIFY,UUID.fromString(ids[2]));
        }
        String command(String line)throws Exception{to.println(line);String value=from.readLine();assertNotNull(value);return value;}
        void incoming(String value){
            if(value.equals("-"))return;
            for(String part:value.split(" ")){
                byte[] data=Base64.getDecoder().decode(part);
                assertTrue(data.length>=3&&data.length<=(Build.VERSION.SDK_INT>=33?181:20));
                if(Build.VERSION.SDK_INT>=33)gatt.getGattCallback().onCharacteristicChanged(gatt.real,output,data);
                else{output.setValue(data);gatt.getGattCallback().onCharacteristicChanged(gatt.real,output);}
            }
            tick(0);
        }
        void run(int ms)throws Exception{
            for(int i=0;i<ms;i+=100){
                tick(100);
                String line="step "+String.join(" ",gatt.chunks);
                gatt.chunks.clear();
                incoming(command(line));
            }
        }
        void open(Main a,BluetoothAdapter ad)throws Exception {
            BluetoothDevice device=ad.getRemoteDevice("00:01:02:03:04:05");
            assertEquals(service,exchange(a).theirs);
            advertise(ad,device,exchange(a).mine,true);
            advertise(ad,device,service,false);
            assertTrue(shadowOf(device).getBluetoothGatts().isEmpty());
            advertise(ad,device,service,true);
            assertEquals(1,shadowOf(device).getBluetoothGatts().size());
            assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
            BluetoothGatt connection=shadowOf(device).getBluetoothGatts().get(0);
            gatt=Shadow.extract(connection);
            BluetoothGattService s=new BluetoothGattService(service,BluetoothGattService.SERVICE_TYPE_PRIMARY);
            s.addCharacteristic(new BluetoothGattCharacteristic(Fragments.WRITE,BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE));
            output=new BluetoothGattCharacteristic(Fragments.NOTIFY,BluetoothGattCharacteristic.PROPERTY_NOTIFY,0);
            output.addDescriptor(new BluetoothGattDescriptor(JoinLink.CCCD,BluetoothGattDescriptor.PERMISSION_WRITE));
            s.addCharacteristic(output);
            gatt.addDiscoverableService(s);
            gatt.allowCharacteristicNotification(output);
            gatt.getGattCallback().onConnectionStateChange(connection,BluetoothGatt.GATT_SUCCESS,BluetoothProfile.STATE_CONNECTED);
            tick(0);assertTrue(gatt.subscribed);
            incoming(command("subscribe"));run(600);
            assertNotNull(exchange(a).digits());
            assertEquals(command("digits"),exchange(a).digits());
            assertTrue(v(a,"match").isEnabled());snap(a,"verification");
            v(a,"match").performClick();run(500);
            assertNull(v(a,"draft"));
            incoming(command("approve"));run(3600);
            assertTrue(exchange(a).ready());
            assertNotNull(v(a,"draft"));
            assertTrue(Build.VERSION.SDK_INT>=33?gatt.newer>0&&gatt.old==0:gatt.old>0&&gatt.newer==0);
        }
        @Override public void close()throws Exception{
            to.println("end");to.close();
            if(!peer.waitFor(5,java.util.concurrent.TimeUnit.SECONDS))peer.destroyForcibly();
            assertEquals(0,peer.exitValue());
        }
    }
    @Test public void androidAndSwift()throws Exception{
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();snap(a,"setup");
        BluetoothAdapter ad=launch(a);
        try(Phone host=new Phone()){
            host.open(a,ad);
            assertNotEquals(android.view.HapticFeedbackConstants.CLOCK_TICK,
                shadowOf((View)value(a,"root")).lastHapticFeedbackPerformed());
            incomingCheck(a,host);
            assertEquals(android.view.HapticFeedbackConstants.CLOCK_TICK,
                shadowOf((View)value(a,"root")).lastHapticFeedbackPerformed());
            android.widget.EditText entry=(android.widget.EditText)v(a,"draft");
            entry.setText("Keep me");
            for(String tooBig:new String[]{"🌳".repeat(41),"x".repeat(161),"x".repeat(50_000),"x".repeat(75_000)}){
                entry.getText().replace(0,entry.length(),tooBig);
                assertEquals("Keep me",text(a,"draft"));
                assertFalse(v(a,"send").isEnabled());
                assertEquals(View.VISIBLE,v(a,"sizeAlert").getVisibility());
                v(a,"send").performClick();host.run(200);
                assertEquals("Yes ☁",exchange(a).sent);
                v(a,"sizeAlert").performClick();assertTrue(v(a,"send").isEnabled());
            }
            entry.setText("é".repeat(80));assertTrue(v(a,"send").isEnabled());
            entry.getText().append("!");assertFalse(v(a,"send").isEnabled());
            assertEquals("é".repeat(80),text(a,"draft"));
            entry.getText().delete(79,80);
            assertTrue(v(a,"send").isEnabled());
            String reply="🌳".repeat(40);
            v(a,"draft").setText(reply);assertTrue(v(a,"send").isEnabled());
            int prior=host.gatt.newer+host.gatt.old;
            v(a,"send").performClick();host.run(600);
            assertEquals(Build.VERSION.SDK_INT>=33?1:11,host.gatt.newer+host.gatt.old-prior);
            assertEquals("",text(a,"draft"));
            assertEquals(reply,new String(Base64.getDecoder().decode(host.command("received")),StandardCharsets.UTF_8));
            assertEquals(Exchange.DELIVERED,exchange(a).status);
            host.run(15400);
            assertEquals("none",host.command("received"));
            assertEquals("—",bubble(a,false));assertEquals("—",bubble(a,true));
            snap(a,"cleared");
            assertEquals(2,exchange(a).confirmedCount);assertEquals(2,exchange(a).sentCount);
            assertEquals(1,exchange(a).receivedCount);
            v(a,"checkDelivery").performClick();v(a,"resetCount").performClick();
            assertEquals(0,exchange(a).confirmedCount);assertEquals(0,exchange(a).sentCount);
            v(a,"sendOK").performClick();assertFalse(v(a,"resetCount").isEnabled());
            host.run(800);assertEquals(1,exchange(a).confirmedCount);
            assertEquals(1,exchange(a).sentCount);assertEquals("OK",exchange(a).sent);
            assertTrue(text(a,"counts").contains("receipt after"));
            snap(a,"delivery");
            v(a,"draft").setText("Unsent");ac.pause();tick(0);
            assertTrue(host.gatt.closed);assertNull(exchange(a));assertEquals("",text(a,"name"));
        }
        ac.stop().destroy();
    }
    static void incomingCheck(Main a,Phone host)throws Exception{
        host.incoming(host.command("send"));host.run(700);
        assertEquals("Meet at the café?",bubble(a,false));
        assertEquals("yes",host.command("delivery"));
        v(a,"draft").setText("Yes ☁");v(a,"send").performClick();host.run(700);
        assertEquals(Exchange.DELIVERED,exchange(a).status);snap(a,"conversation");
    }
    @Test public void longRoom()throws Exception{
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        BluetoothAdapter ad=launch(a);
        try(Phone host=new Phone(true)){
            host.open(a,ad);
            assertEquals(35,exchange(a).seconds);assertTrue(text(a,"heading").contains("35"));
            assertEquals("0",host.command("taps"));
            v(a,"tapSwitch").performClick();assertEquals("Taps off",text(a,"tapSwitch"));
            incomingCheck(a,host);
            assertEquals("1",host.command("taps"));
            host.run(1100);
            host.incoming(host.command("send"));host.run(700);
            assertEquals(3,exchange(a).messages.size());
            assertNotEquals(android.view.HapticFeedbackConstants.CLOCK_TICK,
                shadowOf((View)value(a,"root")).lastHapticFeedbackPerformed());
            snap(a,"overlap");
            host.run(15500);assertEquals(3,exchange(a).messages.size());
            host.run(16800);assertEquals(2,exchange(a).messages.size());
            host.run(3500);assertTrue(exchange(a).messages.isEmpty());
            assertEquals(0,((android.widget.LinearLayout)value(a,"thread")).getChildCount());
            assertEquals("1",host.command("taps"));
            v(a,"finish").performClick();assertNull(exchange(a));assertNull(value(a,"thread"));
        }
        ac.pause().stop().destroy();
    }
    @Test public void stalledWriteEnds()throws Exception{
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        BluetoothAdapter ad=launch(a);
        try(Phone host=new Phone()){
            host.open(a,ad);
            host.gatt.stalled=true;
            v(a,"draft").setText("Here");v(a,"send").performClick();tick(4300);
            assertNull(exchange(a));assertTrue(host.gatt.closed);assertTrue(text(a,"note").contains("stopped responding"));
            assertEquals("",text(a,"name"));
        }
        ac.pause().stop().destroy();
    }
    @Test public void checksClearAndTimeout()throws Exception{
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();Main a=ac.get();
        shadowOf(a.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.BLUETOOTH_SCAN);
        BluetoothAdapter ad=(BluetoothAdapter)value(a,"adapter");shadowOf(ad).setEnabled(true);
        v(a,"capabilities").performClick();assertTrue(text(a,"phoneInfo").contains("Bluetooth is on"));
        assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
        v(a,"name").setText("a");v(a,"other").setText("A");v(a,"code").setText("029573");
        v(a,"start").performClick();assertNull(exchange(a));
        launch(a);tick(90500);assertNull(exchange(a));assertEquals("",text(a,"code"));
        assertTrue(shadowOf(ad.getBluetoothLeScanner()).getScanCallbacks().isEmpty());
        launch(a);shadowOf(ad).setEnabled(false);tick(2500);assertNull(exchange(a));
        ac.pause().stop().destroy();
    }
}
