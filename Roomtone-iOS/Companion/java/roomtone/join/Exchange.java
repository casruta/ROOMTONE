package roomtone.join;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.Arrays;
import java.util.UUID;
import static roomtone.join.Protocol.*;

/** One foreground session. Its driver calls air() and accept() on the same main thread. */
final class Exchange {
    static final long MEET_LIMIT=90000,TRIAL_LIMIT=300000,RETRY_FOR=9000,REPLY_FOR=3300;
    static final int NONE=0,WAITING=1,DELIVERED=2,UNCERTAIN=3;
    final UUID mine,theirs;
    final long started,ends;
    private final Introduction introduction;
    private final byte[] hello;
    private byte[] otherHello,willing,agreed,outgoing,acknowledgment,lastReceived;
    private Session session;
    private int serial,seen,carried;
    private long replyUntil,repeatUntil,showAgreementUntil;
    private boolean local,peer,ended;
    String sent,received;
    long sentUntil,receivedUntil;
    int status;
    int sentCount,receivedCount,confirmedCount;
    long delay=-1,measuredAt=-1;
    void resetCheck(){
        if(status==WAITING)return;
        sentCount=receivedCount=confirmedCount=0;
        delay=measuredAt=-1;
    }
    Exchange(String code,String name,String partner,long start)throws GeneralSecurityException{
        started=start;ends=start+TRIAL_LIMIT;
        introduction=new Introduction(code,name,partner);
        mine=introduction.me;theirs=introduction.them;hello=introduction.hello.clone();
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
        if(!ready()||status==WAITING||!validText(text)||ends-now<lifetime(text)||serial==65535)return false;
        // Use each half of the authenticated 32-bit field for a sequence number.
        // A reply can acknowledge the latest incoming note without waiting for a stand-alone receipt.
        carried=seen;
        outgoing=session.seal(NOTE,(++serial<<16)|carried,text);
        replyUntil=0;
        sentCount++;measuredAt=now;
        sent=text;sentUntil=now+lifetime(text);repeatUntil=now+RETRY_FOR;status=WAITING;
        return true;
    }
    private void markPeer(long now,boolean needsResponse){
        if(!peer||needsResponse)showAgreementUntil=now+3000;
        peer=true;
    }
    private void confirmed(int number,long now){
        if(number==serial&&(status==WAITING||status==UNCERTAIN)){
            if(measuredAt>=0){confirmedCount++;delay=Math.max(0,now-measuredAt);measuredAt=-1;}
            status=DELIVERED;clear(outgoing);outgoing=null;
            if(carried==seen)replyUntil=0;
        }
    }
    private void meet(byte[] packet,long now)throws GeneralSecurityException{
        if(packet.length!=INTRO_LEN&&packet.length!=INTRO_LEN+HEADER+TAG_LEN)return;
        byte[] key=Arrays.copyOf(packet,INTRO_LEN);
        if(otherHello==null){
            session=introduction.accept(key);
            otherHello=key;introduction.close();
        }else if(!Arrays.equals(otherHello,key))return;
        if(packet.length==INTRO_LEN)return;
        byte[] proof=Arrays.copyOfRange(packet,INTRO_LEN,packet.length);
        if((proof[0]!=READY&&proof[0]!=BOTH)||ByteBuffer.wrap(proof,1,4).getInt()!=0)return;
        if(session.open(proof).length!=0)return;
        markPeer(now,proof[0]==READY);
    }
    void accept(byte[] packet,long now){
        tick(now);
        if(ended||packet==null||packet.length==0||packet.length>FRAME_LIMIT)return;
        try{
            int kind=packet[0];
            if(kind==HELLO){meet(packet,now);return;}
            if(!local||!peer||session==null||packet.length<HEADER+TAG_LEN)return;
            int field=ByteBuffer.wrap(packet,1,4).getInt();
            int number=kind==NOTE?field>>>16:field;
            if(number<=0)return;
            if(kind==RECEIPT){
                if(number!=serial||(status!=WAITING&&status!=UNCERTAIN)||packet.length!=HEADER+TAG_LEN)return;
                if(session.open(packet).length!=0)return;
                confirmed(number,now);return;
            }
            if(kind!=NOTE||number<seen||packet.length==HEADER+TAG_LEN)return;
            if(number==seen){
                // Authenticate duplicate requests by comparing with the exact previously verified frame.
                // Repeating a receipt never changes message visibility or display time.
                if(lastReceived!=null&&Arrays.equals(packet,lastReceived)&&now>=replyUntil+300)
                    replyUntil=now+REPLY_FOR;
                return;
            }
            byte[] plain=session.open(packet);
            String body;
            try{
                body=new String(plain,StandardCharsets.UTF_8);
                if(!validText(body)||!Arrays.equals(plain,body.getBytes(StandardCharsets.UTF_8)))return;
            }finally{clear(plain);}
            byte[] receipt=session.seal(RECEIPT,number,null);
            confirmed(field&65535,now);
            markPeer(now,false);
            clear(acknowledgment);clear(lastReceived);
            acknowledgment=receipt;lastReceived=packet.clone();replyUntil=now+REPLY_FOR;
            receivedCount++;
            seen=number;received=body;receivedUntil=now+lifetime(body);
        }catch(GeneralSecurityException|IllegalArgumentException ignored){
            // Ignore incomplete or unauthenticated input. Do not display it or acknowledge it.
        }
    }
    byte[] air(long now){
        tick(now);
        if(ended)return null;
        if(!local)return hello;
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
            clear(outgoing);outgoing=null;status=UNCERTAIN;
        }
        if(sent!=null&&now>=sentUntil){sent=null;sentUntil=0;status=NONE;measuredAt=-1;}
        if(received!=null&&now>=receivedUntil){
            received=null;receivedUntil=0;clear(acknowledgment);clear(lastReceived);
            acknowledgment=lastReceived=null;replyUntil=0;
        }
    }
    void close(){
        if(ended)return;
        ended=true;local=peer=false;sent=received=null;status=NONE;
        resetCheck();
        replyUntil=repeatUntil=showAgreementUntil=sentUntil=receivedUntil=0;
        introduction.close();if(session!=null)session.close();session=null;
        for(byte[] frame:new byte[][]{hello,otherHello,willing,agreed,outgoing,acknowledgment,lastReceived})clear(frame);
        otherHello=willing=agreed=outgoing=acknowledgment=lastReceived=null;
    }
}
