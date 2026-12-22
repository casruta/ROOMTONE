package roomtone.silent;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import android.os.Handler;
import android.os.Looper;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

/** One authenticated Bluetooth Classic link. No scanning, no insecure fallback, no reconnect queue. */
final class Radio implements Closeable {
    static final UUID SERVICE=UUID.fromString("24c26619-5ca5-4443-928c-eee807fbcc82");
    interface Listener {
        void connected(Radio r);
        void received(Radio r,Wire.Frame f);
        void failed(Radio r);
    }
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService writes=Executors.newSingleThreadExecutor();
    private volatile Listener listener;
    private volatile BluetoothServerSocket server;
    private volatile BluetoothSocket socket;
    private volatile DataOutputStream output;

    Radio(Listener listener){this.listener=listener;}

    void start(BluetoothAdapter adapter,BluetoothDevice peer,boolean host){
        new Thread(()->{
            try {
                if (peer.getBondState()!=BluetoothDevice.BOND_BONDED) throw Wire.invalid();
                if (host) {
                    BluetoothServerSocket srv=adapter.listenUsingRfcommWithServiceRecord("Roomtone",SERVICE);
                    server=srv;
                    try {
                        while (listener!=null) {
                            BluetoothSocket candidate=srv.accept();
                            if (listener==null || !peer.equals(candidate.getRemoteDevice())) {
                                quietly(candidate);
                                continue;
                            }
                            socket=candidate;
                            if (listener==null) {quietly(candidate);return;}
                            break;
                        }
                    } finally {quietly(srv);server=null;}
                } else {
                    BluetoothSocket s=peer.createRfcommSocketToServiceRecord(SERVICE);
                    socket=s;
                    if(listener==null){quietly(s);return;}
                    s.connect();
                }
                BluetoothSocket s=socket;
                if(listener==null || s==null)return;
                if (!peer.equals(s.getRemoteDevice()) || peer.getBondState()!=BluetoothDevice.BOND_BONDED)
                    throw Wire.invalid();
                DataInputStream input=new DataInputStream(s.getInputStream());
                output=new DataOutputStream(s.getOutputStream());
                main.post(()->{ Listener l=listener;if(l!=null)l.connected(this); });
                while (listener!=null) pump(input);
            } catch (IOException | RuntimeException ex) { fail(); }
        },"Roomtone-link").start();
    }
    // At most one received frame can wait for the UI. Never collect a backlog of incoming texts.
    private void pump(DataInputStream input) throws IOException {
        final Wire.Frame frame=Wire.read(input);
        if(listener==null)return;
        final CountDownLatch done=new CountDownLatch(1);
        main.post(()->{
            try {Listener l=listener;if (l!=null)l.received(this,frame);}
            finally {done.countDown();}
        });
        try {
            if(!done.await(5,TimeUnit.SECONDS)) throw Wire.invalid();
        } catch(InterruptedException e){Thread.currentThread().interrupt();throw Wire.invalid();}
    }
    void send(Wire.Frame f){
        if(listener==null)return;
        try {
            writes.execute(()->{
                try {DataOutputStream dest=output;if(listener!=null && dest!=null)Wire.write(dest,f);}
                catch(IOException | RuntimeException e){fail();}
            });
        }catch(RejectedExecutionException e){fail();}
    }
    private void fail(){main.post(()->{ Listener l=listener;if(l!=null)l.failed(this); });}
    private static void quietly(Closeable c){
        try {if(c!=null)c.close();}catch(IOException | RuntimeException ignored){}
    }
    public void close(){
        listener=null;
        writes.shutdownNow();
        output=null;
        final BluetoothSocket s=socket; final BluetoothServerSocket srv=server;
        socket=null;server=null;
        new Thread(()->{quietly(s);quietly(srv);},"Roomtone-close").start();
    }
}
