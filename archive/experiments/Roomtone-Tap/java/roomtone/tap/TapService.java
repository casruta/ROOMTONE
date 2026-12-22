package roomtone.tap;

import android.nfc.cardemulation.HostApduService;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.Arrays;

/** No stored data. Respond only to a pending, unlocked, foreground exchange. */
public final class TapService extends HostApduService {
    static volatile Offer pending;
    private WeakReference<Offer> selected;
    static final class Offer {
        final String payload;
        final long expiry;
        final Delivery delivery;
        Offer(String text,long until,Delivery callback){payload=text;expiry=until;delivery=callback;}
        boolean active(){return pending==this && SystemClock.elapsedRealtime()<expiry;}
    }
    interface Delivery {void accept(String data);}
    @Override public byte[] processCommandApdu(byte[] command,Bundle extras){
        Offer current=pending;
        if(command==null || current==null || !current.active()){selected=null;return Packet.REJECT.clone();}
        if(Arrays.equals(command,Packet.SELECT)){
            selected=new WeakReference<>(current);return Packet.OK.clone();
        }
        if(selected==null || selected.get()!=current)return Packet.REJECT.clone();
        selected=null;
        try{
            String other=Packet.read(command,true);
            if(current.payload.charAt(0)!=other.charAt(0))return Packet.REJECT.clone();
            byte[] reply=Packet.response(current.payload);
            pending=null;
            current.delivery.accept(other);
            return reply;
        }catch(IOException error){return Packet.REJECT.clone();}
    }
    @Override public void onDeactivated(int reason){selected=null;}
}
