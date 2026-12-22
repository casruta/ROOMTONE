package roomtone.note;

import java.util.*;
import java.nio.charset.StandardCharsets;
import static roomtone.note.Protocol.*;

public final class ExchangeTest {
    static final String CODE="294720";
    static void check(boolean good,String message){if(!good)throw new AssertionError(message);}
    static Exchange anna() throws Exception{return new Exchange(CODE,"Anna","Leo",0);}
    static Exchange leo() throws Exception{return new Exchange(CODE,"Leo","Anna",0);}
    static byte[] copy(byte[] data){return data==null?null:data.clone();}
    static void step(Exchange a,Exchange b,long t){
        byte[] x=copy(a.air(t)),y=copy(b.air(t));b.accept(x,t);a.accept(y,t);
    }
    static void matched(Exchange a,Exchange b)throws Exception{
        check(a.mine.equals(b.theirs)&&b.mine.equals(a.theirs),"directions");
        step(a,b,0);check(a.digits()==null&&b.digits()==null,"commitments first");
        step(a,b,5);
        check(a.digits()!=null&&a.digits().equals(b.digits()),"match digits");
        check(a.confirm(10)&&b.confirm(10),"local approval");
        step(a,b,20);
        check(a.ready()&&b.ready(),"two confirmed");
        step(a,b,3100);check(a.air(3200)==null&&b.air(3200)==null,"quiet");
    }
    static void introduction()throws Exception{
        Exchange a=anna(),b=leo();
        check(!a.send("test",0)&&!b.confirm(0),"no early transmissions");
        // The first commitment may be the only one that arrives. The other phone answers with its key.
        b.accept(a.air(10),10);check(b.digits()==null&&a.digits()==null,"commitment only");
        a.accept(b.air(11),11);check(a.digits()!=null&&b.digits()==null,"one way");
        b.accept(a.air(12),12);b.confirm(20);a.accept(b.air(30),30);
        check(a.peerOK()&&!a.localOK()&&!b.ready()&&!a.send("test",40),"needs local confirmation");
        check(a.digits().matches("[0-9]{6}")&&a.digits().equals(b.digits()),"identical digits");
        a.confirm(45);check(a.ready()&&!b.ready(),"one direction ready");
        for(long time=100;time<6000;time+=200)a.accept(b.air(time),time);
        b.accept(a.air(6200),6200);check(b.ready(),"repeated confirmation");
        a.close();b.close();
        a=anna();a.tick(90000);check(a.closed()&&a.air(95000)==null,"meeting timeout");
    }
    static void notes()throws Exception{
        Exchange a=anna(),b=leo();matched(a,b);
        String text="Meet at the stairs ☁︎ café 気";
        check(a.send(text,4000)&&!a.send("second",4100),"one pending");
        byte[] packet=copy(a.air(4300));check(packet.length==21+text.getBytes(StandardCharsets.UTF_8).length,"packet size");
        byte[] damaged=packet.clone();damaged[damaged.length-1]^=1;
        b.accept(damaged,4450);check(b.received==null&&b.air(4500)==null,"damaged");
        b.accept(packet,4600);check(text.equals(b.received),"UTF-8 note");
        byte[] ack=copy(b.air(4750));check(ack.length==21&&ack[0]==RECEIPT,"receipt size");
        for(long t=4900;t<=9000;t+=100)b.accept(a.air(t),t);
        check(b.receivedUntil==19600,"no extension");
        check(Arrays.equals(ack,b.air(9100)),"cached receipt");
        a.accept(ack,9200);check(a.status==Exchange.DELIVERED&&a.air(9300)==null,"acknowledged");
        a.tick(18999);check(a.sent!=null,"before expiry");
        a.tick(19000);b.tick(19600);check(a.sent==null&&b.received==null,"expiry");
        b.accept(packet,19700);check(b.received==null&&b.air(19700)==null,"duplicate after expiry");
        a.send("Again",20100);a.accept(ack,20200);check(a.status==Exchange.WAITING,"ignore old receipt");
        a.tick(29100);check(a.status==Exchange.UNCERTAIN&&a.air(29100)==null,"no receipt available");
        a.close();b.close();
        check(a.digits()==null&&a.sent==null&&b.received==null&&a.air(29110)==null,"cleared");
        a=anna();b=leo();matched(a,b);b.accept(packet,10000);check(b.received==null,"separate sessions");
        a.close();b.close();
    }
    static void concurrent()throws Exception{
        Exchange a=anna(),b=leo();matched(a,b);
        check(a.send("Both ways",4000)&&b.send("One moment",4000),"simultaneous send");
        step(a,b,4100);step(a,b,4300);
        check(a.status==Exchange.DELIVERED&&b.status==Exchange.DELIVERED,"two receipts");
        check(a.sent.equals(b.received)&&b.sent.equals(a.received),"delivery");
        a.tick(300000);check(a.closed()&&a.air(300000)==null,"session expires");b.close();
    }
    static void replyCarriesReceipt()throws Exception{
        Exchange a=anna(),b=leo();matched(a,b);
        check(a.send("At the door?",4000),"question");
        b.accept(copy(a.air(4010)),4010);
        check(b.air(4020)[0]==RECEIPT,"initial receipt");
        check(b.send("Yes",4200),"immediate reply");
        byte[] answer=copy(b.air(4250));
        check(answer[0]==NOTE,"no extra wait before reply");
        a.accept(answer,4300);
        check(a.status==Exchange.DELIVERED&&"Yes".equals(a.received),"return note contains receipt");
        b.accept(copy(a.air(4400)),4400);check(b.status==Exchange.DELIVERED,"reverse receipt");
        check(a.send("Next",4550),"next outgoing");
        a.accept(answer,4600);check(a.status==Exchange.WAITING,"old reply ignored");
        a.close();b.close();
    }
    static void unconfirmedLoss()throws Exception{
        Exchange a=anna(),b=leo();matched(a,b);
        check(a.send("One",4000),"no-contact trial");
        a.tick(13000);check(a.status==Exchange.UNCERTAIN&&a.air(14000)==null&&b.received==null,"silence");
        check(a.send("Two",15000),"later send");
        step(a,b,15100);step(a,b,15200);
        check(a.status==Exchange.DELIVERED&&"Two".equals(b.received),"recover after gap");
        a.close();b.close();
    }
    static void limits()throws Exception{
        String full="a".repeat(160),emoji="💡".repeat(40);
        check(validText(full)&&validText(emoji)&&!validText(emoji+"a")&&!validText("   "),"max bytes");
        Exchange a=anna(),b=leo();matched(a,b);
        check(a.send(emoji,4000),"max payload");check(a.air(4100).length==FRAME_LIMIT,"max frame");
        step(a,b,4100);check(emoji.equals(b.received),"max payload received");
        check(!b.send("test",290000),"not enough time");a.close();b.close();
    }
    static void chat()throws Exception{
        for(int pref:new int[]{SHORT,LONG}){
            Exchange a=new Exchange(CODE,"Anna","Leo",0,pref),b=new Exchange(CODE,"Leo","Anna",0,LONG);
            matched(a,b);
            check(a.seconds==pref&&b.seconds==pref,"agreed room timer");
            check(a.send("OK",4000),"send first");
            byte[] frame=copy(a.air(4100));
            check(frame.length==23&&b.accept(frame,4200),"one new message");
            check(!b.accept(frame,4300),"no tap on retry");
            check(!a.accept(copy(b.air(4300)),4400),"no tap on receipt");
            check(a.send("OK",5000),"repeat words");
            byte[] second=copy(a.air(5100));
            check(b.accept(second,5200)&&b.messages.size()==2,"retain both messages");
            check(a.messages.get(0).status==Exchange.DELIVERED&&a.messages.get(1).status==Exchange.WAITING,"independent status");
            b.tick(4199+pref*1000L);check(b.messages.size()==2,"before first expiry");
            b.tick(4200+pref*1000L);check(b.messages.size()==1&&b.messages.get(0).created==5200,"expire only first");
            b.tick(5200+pref*1000L);check(b.messages.isEmpty(),"expire both");
            check(!b.accept(second,5300+pref*1000L),"no redisplay or tap");
            check(!b.send("Too late",b.ends-pref*1000L+1),"room closing");
            a.close();b.close();check(a.messages.isEmpty()&&b.messages.isEmpty(),"room cleared");
        }
    }
    static byte[] key(Exchange e,long t,byte[] commitment){
        // Commit to a phone and collect the key it shows in return.
        byte[] first=copy(e.air(t));check(first.length==COMMIT_LEN&&first[0]==COMMIT,"key stays hidden");
        e.accept(commitment,t);byte[] shown=copy(e.air(t+1));check(shown.length==INTRO_LEN,"key shown after commitment");
        return shown;
    }
    static void commitments()throws Exception{
        Exchange a=anna(),b=leo();
        for(long t=0;t<5000;t+=500)check(a.air(t).length==COMMIT_LEN,"no key without a commitment");
        byte[] own=copy(a.air(5000));a.accept(own,5000);check(a.air(5001)[0]==COMMIT,"own commitment reflected");
        byte[] short33=Arrays.copyOf(own,32),long34=Arrays.copyOf(own,34);
        a.accept(short33,5002);a.accept(long34,5003);check(a.air(5004)[0]==COMMIT,"commitment length");
        byte[] promised=copy(b.air(5005)),shown=key(b,5006,own),other=key(leo(),0,own);
        a.accept(promised,5010);byte[] ours=copy(a.air(5011));
        a.accept(other,5020);check(a.digits()==null,"different key after commitment");
        a.accept(commitment(b.mine,other),5030);a.accept(other,5040);check(a.digits()==null,"commitment cannot be replaced");
        byte[] timer=shown.clone();timer[0]=(byte)(timer[0]==SHORT?LONG:SHORT);
        a.accept(timer,5050);check(a.digits()==null,"timer changed after commitment");
        a.accept(ours,5060);check(a.digits()==null,"own key reflected");
        a.accept(shown,5070);b.accept(ours,5071);
        check(a.digits()!=null&&a.digits().equals(b.digits()),"promised key still works");
        a.close();b.close();check(a.air(5080)==null,"closed");
    }
    /**
     * Someone relays between the phones and searches for keys that make both screens agree. A search over
     * about a thousand keys per side finds a pair. That beat version 3. Here neither phone accepts it.
     */
    static void interceptor()throws Exception{
        Exchange a=anna(),b=leo();
        Introduction toAnna=new Introduction(CODE,"Leo","Anna",LONG),toLeo=new Introduction(CODE,"Anna","Leo",LONG);
        byte[] fromAnna=key(a,0,toAnna.commitment),fromLeo=key(b,0,toLeo.commitment);
        Map<String,byte[]> left=new HashMap<>(),right=new HashMap<>();
        byte[] first=null,second=null;
        for(int tries=0;first==null;tries++){
            check(tries<20000,"search size");
            Introduction x=new Introduction(CODE,"Leo","Anna",LONG),y=new Introduction(CODE,"Anna","Leo",LONG);
            String p=x.accept(fromAnna).digits,q=y.accept(fromLeo).digits;
            left.put(p,x.reveal());right.put(q,y.reveal());
            String same=right.containsKey(p)?p:left.containsKey(q)?q:null;
            if(same!=null){first=left.get(same);second=right.get(same);}
        }
        a.accept(first,10);b.accept(second,10);
        check(a.digits()==null&&b.digits()==null&&!a.confirm(11)&&!b.confirm(11),"searched keys refused");
        toAnna.accept(fromAnna);toLeo.accept(fromLeo);
        a.accept(toAnna.reveal(),20);b.accept(toLeo.reveal(),20);
        check(a.digits()!=null&&b.digits()!=null,"committed keys accepted");
        // Equal by luck once in a million runs.
        check(!a.digits().equals(b.digits()),"screens disagree");
        a.close();b.close();
    }
    static void lossySetup()throws Exception{
        // Advertisements can vanish in either direction. Setup must still finish inside its time limit.
        Random random=new Random(90210);
        for(int trial=0;trial<200;trial++){
            Exchange a=anna(),b=leo();long t=0;
            while(!(a.ready()&&b.ready())){
                check((t+=150)<90000,"setup stuck");
                byte[] x=copy(a.air(t)),y=copy(b.air(t));
                if(random.nextInt(100)<15)b.accept(x,t);
                if(random.nextInt(100)<(trial%2==0?15:3))a.accept(y,t);
                if(a.digits()!=null&&random.nextInt(40)==0)a.confirm(t);
                if(b.digits()!=null&&random.nextInt(40)==0)b.confirm(t);
            }
            check(a.digits().equals(b.digits()),"same digits after loss");a.close();b.close();
        }
    }
    static void knownVector()throws Exception{
        // RFC 5869 Appendix A.1. Check the first output block of the specified test vector.
        HexFormat hex=HexFormat.of();
        byte[] key=hkdf(hex.parseHex("000102030405060708090a0b0c"),hex.parseHex("0b".repeat(22)),hex.parseHex("f0f1f2f3f4f5f6f7f8f9"));
        check(hex.formatHex(key).equals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf"),"HKDF test vector");
    }
    public static void main(String[] args)throws Exception{
        knownVector();commitments();interceptor();lossySetup();chat();introduction();notes();concurrent();limits();replyCarriesReceipt();unconfirmedLoss();
        System.out.println("PASS: HKDF vector, key commitments, refused interceptor, setup with losses, two confirmations, UTF-8, receipts, duplicates, damaged frames, simultaneous sends, 160-byte limit, independent 15/35-second timers, silent retries and clearing.");
    }
}
