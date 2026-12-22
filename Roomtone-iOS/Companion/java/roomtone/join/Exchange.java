package roomtone.join;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.UUID;
import static roomtone.join.Protocol.*;

/** One foreground session. Its driver calls air() and accept() on the same main thread. */
final class Exchange {
    static final long MEET_LIMIT=90000,TRIAL_LIMIT=300000,RETRY_FOR=9000,REPLY_FOR=3300;
    static final int NONE=0,WAITING=1,DELIVERED=2,UNCERTAIN=3;
    final UUID mine,theirs;
    final long started,ends;
    private final Introduction introduction;
    private byte[] hello,otherHello,willing,agreed,outgoing,acknowledgment,lastReceived;
    private Session session;
    private int serial,seen,carried;
    private long replyUntil,repeatUntil,showAgreementUntil;
    private boolean local,peer,ended;
    String sent,received;
    long sentUntil,receivedUntil;
    int status;
    int seconds;
    long lifetime(){return seconds*1000L;}
    static final class Message {
        final String text;
        final boolean mine;
        final long created,until;
        int status;
        Message(String text,boolean mine,long created,long until){
            this.text=text;this.mine=mine;this.created=created;this.until=until;
            status=mine?WAITING:NONE;
        }
    }
    // Only unexpired messages belong here. The countdown starts independently on each phone.
    final ArrayList<Message> messages=new ArrayList<>();
    private Message latestSent;
    private void setDelivery(int value){
        status=value;
        if(latestSent!=null)latestSent.status=value;
    }
    int sentCount,receivedCount,confirmedCount;
    long delay=-1,measuredAt=-1;
    void resetCheck(){
        if(status==WAITING)return;
        sentCount=receivedCount=confirmedCount=0;
        delay=measuredAt=-1;
    }
    Exchange(String code,String name,String partner,long start)throws GeneralSecurityException{
        this(code,name,partner,start,SHORT);
    }
    Exchange(String code,String name,String partner,long start,int preference)throws GeneralSecurityException{
        started=start;ends=start+TRIAL_LIMIT;seconds=preference;
        introduction=new Introduction(code,name,partner,preference);
        mine=introduction.me;theirs=introduction.them;
    }
    String digits(){return session==null?null:session.digits;}
    boolean localOK(){return local;}
    boolean peerOK(){return peer;}
    boolean ready(){return !ended&&local&&peer;}
    boolean closed(){return ended;}
    long deadline(){return ready()?ends:started+MEET_LIMIT;}
    boolean confirm(long now)throws GeneralSecurityException{
        tick(now);
        if(ended||local||session==null)return false;
        willing=join(hello,session.seal(READY,0,null));
        agreed=join(hello,session.seal(BOTH,0,null));
        local=true;showAgreementUntil=now+3000;
        return true;
    }
    boolean send(String text,long now)throws GeneralSecurityException{
        tick(now);
        if(!ready()||status==WAITING||!validText(text)||ends-now<lifetime()||serial==65535)return false;
        // Use each half of the authenticated 32-bit field for a sequence number.
        // A reply can acknowledge the latest incoming note without waiting for a stand-alone receipt.
        carried=seen;
        outgoing=session.seal(NOTE,(++serial<<16)|carried,text);
        replyUntil=0;
        sentCount++;measuredAt=now;
        sent=text;sentUntil=now+lifetime();repeatUntil=now+RETRY_FOR;
        latestSent=new Message(text,true,now,sentUntil);
        messages.add(latestSent);setDelivery(WAITING);
        return true;
    }
    private void markPeer(long now,boolean needsResponse){
        if(!peer||needsResponse)showAgreementUntil=now+3000;
        peer=true;
    }
    private void confirmed(int number,long now){
        if(number==serial&&(status==WAITING||status==UNCERTAIN)){
            if(measuredAt>=0){confirmedCount++;delay=Math.max(0,now-measuredAt);measuredAt=-1;}
            setDelivery(DELIVERED);clear(outgoing);outgoing=null;
            if(carried==seen)replyUntil=0;
        }
    }
    private void meet(byte[] packet,long now)throws GeneralSecurityException{
        if(packet.length!=INTRO_LEN&&packet.length!=INTRO_LEN+HEADER+TAG_LEN)return;
        byte[] key=Arrays.copyOf(packet,INTRO_LEN);
        if(otherHello==null){
            session=introduction.accept(key);
            if(hello==null)hello=introduction.reveal();
            seconds=Math.min(hello[0],key[0]);
            otherHello=key;introduction.close();
        }else if(!Arrays.equals(otherHello,key))return;
        if(packet.length==INTRO_LEN)return;
        byte[] proof=Arrays.copyOfRange(packet,INTRO_LEN,packet.length);
        if((proof[0]!=READY&&proof[0]!=BOTH)||ByteBuffer.wrap(proof,1,4).getInt()!=0)return;
        if(session.open(proof).length!=0)return;
        markPeer(now,proof[0]==READY);
    }
    boolean accept(byte[] packet,long now){
        tick(now);
        if(ended||packet==null||packet.length==0||packet.length>FRAME_LIMIT)return false;
        try{
            int kind=packet[0];
            if(kind==COMMIT){if(introduction.hold(packet))hello=introduction.reveal();return false;}
            if(isIntroduction(kind)){meet(packet,now);return false;}
            if(!local||!peer||session==null||packet.length<HEADER+TAG_LEN)return false;
            int field=ByteBuffer.wrap(packet,1,4).getInt();
            int number=kind==NOTE?field>>>16:field;
            if(number<=0)return false;
            if(kind==RECEIPT){
                if(number!=serial||(status!=WAITING&&status!=UNCERTAIN)||packet.length!=HEADER+TAG_LEN)return false;
                if(session.open(packet).length!=0)return false;
                confirmed(number,now);return false;
            }
            if(kind!=NOTE||number<seen||packet.length==HEADER+TAG_LEN)return false;
            if(number==seen){
                // Authenticate duplicate requests by comparing with the exact previously verified frame.
                // Repeating a receipt never changes message visibility or display time.
                if(lastReceived!=null&&Arrays.equals(packet,lastReceived)&&now>=replyUntil+300)
                    replyUntil=now+REPLY_FOR;
                return false;
            }
            byte[] plain=session.open(packet);
            String body;
            try{
                body=new String(plain,StandardCharsets.UTF_8);
                if(!validText(body)||!Arrays.equals(plain,body.getBytes(StandardCharsets.UTF_8)))return false;
            }finally{clear(plain);}
            byte[] receipt=session.seal(RECEIPT,number,null);
            confirmed(field&65535,now);
            markPeer(now,false);
            clear(acknowledgment);clear(lastReceived);
            acknowledgment=receipt;lastReceived=packet.clone();replyUntil=now+REPLY_FOR;
            receivedCount++;
            seen=number;received=body;receivedUntil=Math.min(ends,now+lifetime());
            messages.add(new Message(body,false,now,receivedUntil));
            return true;
        }catch(GeneralSecurityException|IllegalArgumentException ignored){
            // No alert or acknowledgement for invalid input.
            return false;
        }
    }
    byte[] air(long now){
        tick(now);
        if(ended)return null;
        // Our key stays hidden until the other phone has committed to its own.
        if(!local)return hello==null?introduction.commitment:hello;
        if(!peer)return willing;
        if(status==WAITING&&carried==seen)return outgoing;
        if(acknowledgment!=null&&now<replyUntil)return acknowledgment;
        if(status==WAITING)return outgoing;
        return now<showAgreementUntil?agreed:null;
    }
    void tick(long now){
        if(ended)return;
        if(now>=deadline()){close();return;}
        if(status==WAITING&&now>=repeatUntil){
            clear(outgoing);outgoing=null;setDelivery(UNCERTAIN);
        }
        while(!messages.isEmpty()&&now>=messages.get(0).until)messages.remove(0);
        if(sent!=null&&now>=sentUntil){latestSent=null;sent=null;sentUntil=0;status=NONE;measuredAt=-1;}
        if(received!=null&&now>=receivedUntil){
            received=null;receivedUntil=0;clear(acknowledgment);clear(lastReceived);
            acknowledgment=lastReceived=null;replyUntil=0;
        }
    }
    void close(){
        if(ended)return;
        ended=true;local=peer=false;sent=received=null;status=NONE;
        messages.clear();latestSent=null;seconds=SHORT;
        resetCheck();
        replyUntil=repeatUntil=showAgreementUntil=sentUntil=receivedUntil=0;
        introduction.close();if(session!=null)session.close();session=null;
        for(byte[] frame:new byte[][]{hello,otherHello,willing,agreed,outgoing,acknowledgment,lastReceived})clear(frame);
        hello=otherHello=willing=agreed=outgoing=acknowledgment=lastReceived=null;
    }
}
