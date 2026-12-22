package roomtone.silent;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Functional tests of the same classes used by the APK. No phone or network required. */
public final class ProtocolTest {
    static int checks;
    static void ok(boolean condition){checks++;if(!condition)throw new AssertionError("check "+checks);}
    interface Attempt{void run() throws IOException;}
    static void rejected(Attempt a)throws Exception{
        boolean caught=false;
        try {a.run();}catch(IOException expected){caught=true;}
        ok(caught);
    }
    static byte[] encode(Wire.Frame f)throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        Wire.write(new DataOutputStream(out),f);return out.toByteArray();
    }
    static Wire.Frame read(byte[] data)throws IOException{
        ByteArrayInputStream oneAtATime=new ByteArrayInputStream(data){
            @Override public synchronized int read(byte[] b,int off,int len){
                return super.read(b,off,Math.min(1,len));
            }
        };
        Wire.Frame f=Wire.read(new DataInputStream(oneAtATime));
        ok(oneAtATime.available()==0);return f;
    }
    static Wire.Frame copy(Wire.Frame f)throws IOException{return read(encode(f));}
    static String rep(String s,int times){
        StringBuilder b=new StringBuilder();for(int i=0;i<times;i++)b.append(s);return b.toString();
    }
    static class Pair{
        final Conversation a,b;
        Pair(boolean aLong,boolean bLong)throws IOException{
            a=new Conversation("Ana",192837,aLong);b=new Conversation("يونس",0,bLong);
            Wire.Frame first=a.hello(0),second=b.hello(5000);
            a.receive(copy(second),10);b.receive(copy(first),5010);
            ok(a.code==b.code && a.code==192837);
            ok(a.other.equals("يونس") && b.other.equals("Ana"));
            ok(a.fixed==b.fixed && b.fixed==(aLong||bLong));
            ok(!a.live() && !b.live());
        }
        void agree()throws IOException{
            b.receive(copy(a.agree(20)),5020);
            ok(!a.live() && !b.live() && a.waiting());
            a.receive(copy(b.agree(5030)),30);
            ok(a.live() && b.live());
        }
        void send(String s,long t)throws IOException{
            Wire.Frame data=a.send(s,t);
            ok(!a.canSend() && a.awaiting());
            Wire.Frame ack=b.receive(copy(data),t+5025);
            ok(encode(ack).length==2);
            a.receive(copy(ack),t+50);
            ok(!a.awaiting());
            Conversation.Line al=a.lines.get(a.lines.size()-1), bl=b.lines.get(b.lines.size()-1);
            ok(al.text.equals(s)&&bl.text.equals(s)&&al.mine&&!bl.mine);
            ok(al.expires+5025==bl.expires);
        }
    }
    public static void main(String[] args)throws Exception{
        ok(!Policy.nameOK("")&&!Policy.nameOK("    ")&&!Policy.nameOK("●"));
        ok(Policy.nameOK("Rae 7")&&Policy.nameOK("小林")&&Policy.nameOK("José".replace("é","é")));
        ok(!Policy.nameOK(rep("a",25))&&!Policy.nameOK(rep("界",22)));
        ok(!Policy.nameOK("A\u202eZ")&&!Policy.nameOK("A\u200bZ"));
        ok(Policy.clean(" \nHere   we\tgo  ").equals("Here we go"));
        ok(Policy.textOK(rep("🙂",128))&&!Policy.textOK(rep("🙂",129)));
        ok(!Policy.textOK("\u200b")&&!Policy.textOK(" "));
        ok(Policy.seconds("Hi",false)==15);
        ok(Policy.seconds("Hi",true)==45);
        ok(Policy.seconds(rep("hey ",40).trim(),false)==25);
        ok(Policy.seconds(rep("go ",80).trim(),false)==45);
        ok(Policy.seconds(rep("甲",100),false)==30);
        ok(Policy.seconds(rep("a",512),false)==45);

        for(String text:new String[]{"Yes","No","Wait","●","테스트","Ciao 🌍","<i>hi</i>",rep("a",512)}){
            Wire.Frame msg=Wire.Frame.chat(text);
            ok(copy(msg).message().equals(text));
            ok(encode(msg).length==(Arrays.asList(Policy.SIGNALS).contains(text)?2:2+Policy.bytes(text)));
        }
        rejected(()->read(new byte[]{64,0}));
        rejected(()->read(new byte[]{64,2,65}));
        rejected(()->read(new byte[]{64,1,(byte)0xff}));
        rejected(()->read(new byte[]{66,1}));
        rejected(()->read(new byte[]{32,1,1}));
        rejected(()->read(new byte[]{0,7,5,0,0,0,0,0,65}));
        rejected(()->encode(Wire.Frame.chat(rep("x",513))));
        Conversation initial=new Conversation("Marta",0,false);
        rejected(()->initial.send("premature",0));
        rejected(()->initial.agree(0));
        initial.hello(0);
        rejected(()->initial.receive(Wire.Frame.hello("X",0,false),1));
        ok(!initial.timedOut(59999)&&initial.timedOut(60000));
        Pair p=new Pair(false,false);
        rejected(()->p.a.send("early",11));
        rejected(()->p.b.receive(Wire.Frame.chat("early"),5011));
        p.agree();
        ok(p.a.nextWake(100)==Long.MAX_VALUE);
        rejected(()->p.a.receive(Wire.Frame.empty(Wire.ACCEPT),35));
        rejected(()->p.a.receive(Wire.Frame.empty(Wire.ACK),35));
        p.send("dot test",1000);
        ok(p.a.nextWake(1100)==2000);
        p.send(rep("we ",40).trim(),2000);
        Conversation.Line first=p.a.lines.get(0);
        ok(!p.a.expire(15999)&&p.a.expire(16000)&&first.text.isEmpty());
        ok(!p.b.expire(21024)&&p.b.expire(21025));
        ok(p.a.lines.size()==1&&p.b.lines.size()==1);
        ok(!p.a.expire(26999)&&p.a.expire(27000)&&p.a.lines.isEmpty());
        ok(p.b.expire(32025)&&p.b.lines.isEmpty());
        ok(p.b.nextWake(32025)==Long.MAX_VALUE);

        for(boolean x:new boolean[]{true,false})for(boolean y:new boolean[]{true,false}){
            Pair q=new Pair(x,y);q.agree();q.send("●",120);
            int ttl=x||y?45000:15000;
            ok(q.a.lines.get(0).left(120)==ttl/1000);
            ok(!q.a.expire(119+ttl)&&q.a.expire(120+ttl));
            ok(q.b.expire(5145+ttl));
            q.a.close();q.b.close();
        }
        // Both phones can send at once. Receipts are independent of incoming messages.
        Wire.Frame a=p.a.send("No",30000),b=p.b.send("Wait",35000);
        Wire.Frame ackA=p.b.receive(copy(a),35004),ackB=p.a.receive(copy(b),30007);
        p.a.receive(copy(ackA),30020);p.b.receive(copy(ackB),35020);
        ok(!p.a.awaiting()&&!p.b.awaiting());
        ok(p.a.lines.get(1).text.equals("Wait") && p.b.lines.get(1).text.equals("No"));
        p.a.close();p.b.close();
        ok(p.a.lines.isEmpty()&&p.b.lines.isEmpty()&&p.a.me==null&&p.b.other==null&&p.a.code==0);
        rejected(()->p.a.receive(Wire.Frame.chat("late"),30004));
        Pair timeout=new Pair(false,false);timeout.agree();
        timeout.a.send("lost",200);
        ok(!timeout.a.timedOut(5199)&&timeout.a.timedOut(5200));
        rejected(()->timeout.a.receive(Wire.Frame.empty(Wire.ACK),5200));
        Pair full=new Pair(false,false);full.agree();
        for (int i=0;i<Policy.MAX_LIVE_PER_SENDER;i++)full.send("Yes",100+i*60L);
        ok(!full.a.canSend());
        full.a.expire(16000);ok(full.a.canSend());
        // Frames arrive on a byte stream, including pairs in one read.
        ByteArrayOutputStream combo=new ByteArrayOutputStream();
        for (int i=0;i<1000;i++)combo.write(encode(Wire.Frame.chat("line "+i+" 🍎")));
        DataInputStream source=new DataInputStream(new ByteArrayInputStream(combo.toByteArray()));
        for(int i=0;i<1000;i++)ok(Wire.read(source).message().equals("line "+i+" 🍎"));
        ok(source.available()==0);
        System.out.println("PASS: "+checks+" checks covering identity, consent, framing, timing, UTF-8, simultaneous messages and clearing.");
    }
}
