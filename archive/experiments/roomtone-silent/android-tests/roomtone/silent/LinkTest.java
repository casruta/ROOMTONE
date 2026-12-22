package roomtone.silent;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.view.View;
import android.view.KeyEvent;
import android.widget.Button;
import android.widget.EditText;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowBluetoothDevice;
import org.robolectric.shadows.ShadowBluetoothSocket;
import org.robolectric.util.ReflectionHelpers;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;
import static roomtone.silent.ScreenTest.*;
import java.util.Collections;
import java.io.*;

/** The production UI, Radio reader and writer threads are real. Robolectric supplies the two sockets. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,31,35},manifest=Config.NONE)
public class LinkTest {
    ShadowBluetoothSocket left,right;
    void transfer(ShadowBluetoothSocket from,ShadowBluetoothSocket to) throws IOException {
        if(from==null || to==null)return;
        PipedInputStream buffer=from.getOutputStreamSink();
        while(buffer.available()>0)to.getInputStreamFeeder().write(buffer.read());
        to.getInputStreamFeeder().flush();
    }
    interface Predicate{boolean check()throws Exception;}
    void until(String title,Predicate p)throws Exception{
        long limit=System.nanoTime()+5_000_000_000L;
        while(!p.check()){
            transfer(left,right);transfer(right,left);
            tick(0);
            if(System.nanoTime()>limit)fail(title);
            Thread.yield();
        }
    }
    BluetoothDevice choose(Main m,String name,String address,String device)throws Exception{
        shadowOf(m.getApplication()).grantPermissions(Manifest.permission.BLUETOOTH_CONNECT);
        BluetoothAdapter ad=(BluetoothAdapter)get(m,"adapter");
        shadowOf(ad).setEnabled(true);
        BluetoothDevice peer=ShadowBluetoothDevice.newInstance(address);
        shadowOf(peer).setBondState(BluetoothDevice.BOND_BONDED);
        shadowOf(peer).setName(device);
        shadowOf(ad).setBondedDevices(Collections.singleton(peer));
        ((EditText)get(m,"name")).setText(name);
        ((Button)get(m,"phone")).performClick();
        View root=(View)get(m,"root");
        find(root,device+"   ·   "+address.substring(12)).performClick();
        assertEquals(peer,get(m,"selected"));
        return peer;
    }
    @Test public void twoSimulatedPhones() throws Exception{
        ActivityController<Main> ac=Robolectric.buildActivity(Main.class).setup();
        ActivityController<Main> bc=Robolectric.buildActivity(Main.class).setup();
        Main a=ac.get(), b=bc.get();
        View ar=(View)get(a,"root"),br=(View)get(b,"root");
        try{
            BluetoothDevice bob=choose(a,"Ana","00:11:22:33:44:55","Other phone B");
            BluetoothDevice ana=choose(b,"Bob","00:11:22:AA:BB:CC","Other phone A");
            find(ar,"Wait").performClick();
            Radio server=(Radio)get(a,"radio");
            assertNotNull(server);
            until("No server socket",()->get(server,"server")!=null);
            BluetoothServerSocket srv=(BluetoothServerSocket)get(server,"server");
            BluetoothSocket foreign=shadowOf(srv).deviceConnected(ShadowBluetoothDevice.newInstance("00:11:22:AA:AA:AA"));
            BluetoothSocket hs=shadowOf(srv).deviceConnected(bob);
            left=shadowOf(hs);
            BluetoothSocket cs=ana.createRfcommSocketToServiceRecord(Radio.SERVICE);
            ReflectionHelpers.setField(cs,"mDevice",ana);
            right=shadowOf(cs);
            find(br,"Always 45 sec").performClick();
            find(br,"Join").performClick();
            until("Waiting for peer names",()->find(ar,"Bob")!=null&&find(br,"Ana")!=null);
            assertFalse(foreign.isConnected());
            assertEquals(hs,get(server,"socket"));
            Conversation ca=(Conversation)get(a,"session"),cb=(Conversation)get(b,"session");
            assertEquals(ca.code,cb.code);assertTrue(ca.fixed&&cb.fixed);
            find(br,"Names and digits match").performClick();
            until("Peer acceptance",()->find(br,"Waiting for their confirmation…")!=null);
            assertNull(find(br,"Send"));assertNull(find(ar,"Send"));
            find(ar,"Names and digits match").performClick();
            until("Mutual consent",()->find(ar,"Send")!=null&&find(br,"Send")!=null);
            ((EditText)get(a,"draft")).setText("Quick hello 🍀");
            find(ar,"Send").performClick();
            find(br,"No").performClick();
            until("Bidirectional transfer",()->ca.lines.size()==2 && cb.lines.size()==2 && !ca.awaiting() && !cb.awaiting());
            assertEquals("Quick hello 🍀",cb.lines.get(1).text);
            assertEquals("No",ca.lines.get(1).text);
            KeyEvent signal=new KeyEvent(100,101,KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_4,0,KeyEvent.META_CTRL_ON);
            assertTrue(a.dispatchKeyEvent(signal));
            until("Hardware keyboard signal",()->cb.lines.size()==3&&!ca.awaiting());
            assertEquals("●",cb.lines.get(2).text);
            tick(44990);assertEquals(3,ca.lines.size());assertEquals(3,cb.lines.size());
            tick(220);assertEquals(0,ca.lines.size());assertEquals(0,cb.lines.size());
            find(br,"Wait").performClick();
            until("Post-expiry new message",()->ca.lines.size()==1 && !cb.awaiting());
            find(ar,"End").performClick();assertNull(get(a,"radio"));
            right.getInputStreamFeeder().close(); // peer socket EOF
            until("Peer clears on EOF",()->get(b,"session")==null);
            assertTrue(ca.lines.isEmpty()&&cb.lines.isEmpty());assertNull(ca.other);assertNull(cb.other);
        }finally{
            if(left!=null)left.getInputStreamFeeder().close();
            if(right!=null)right.getInputStreamFeeder().close();
            ac.pause().stop().destroy();bc.pause().stop().destroy();
        }
    }
}
