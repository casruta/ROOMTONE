package roomtone.join;

import java.util.*;

/** Deterministic stress test of software behavior, with hypothetical radio schedules only. */
public final class InterruptionStudy {
    static final class Packet {
        final long due;
        final int recipient;
        final byte[] frame;
        Packet(long due,int recipient,byte[] frame){
            this.due=due;this.recipient=recipient;this.frame=frame.clone();
        }
    }
    static final class Participant {
        final Exchange app;
        final String name;
        final Set<String> previous=new HashSet<>(),seenByPeer=new HashSet<>(),receipts=new HashSet<>();
        String last;
        long lastUntil,next=4000;
        int serial;
        Participant(Exchange app,String name){this.app=app;this.name=name;}
        void check(Participant peer,long t){
            if(app.status==Exchange.DELIVERED){
                if(app.sent==null||!seenByPeer.contains(app.sent))throw new AssertionError("Unexpected receipt");
                receipts.add(app.sent);
            }
            if(app.received!=null){
                if(!peer.previous.contains(app.received))throw new AssertionError("Unknown message");
                if(!app.received.equals(last)){
                    if(!peer.seenByPeer.add(app.received))throw new AssertionError("Redisplay");
                    lastUntil=app.receivedUntil;
                }else if(lastUntil!=app.receivedUntil)throw new AssertionError("Extended lifetime");
                if(t>=app.receivedUntil)throw new AssertionError("Past expiry");
            }
            last=app.received;
        }
        void attempt(Random random,long t)throws Exception{
            if(t>=next&&t<124000&&app.status!=Exchange.WAITING){
                String body=name+" "+(++serial);
                if(!app.send(body,t))throw new AssertionError("Failed local send");
                previous.add(body);next=t+1500+random.nextInt(51)*100;
            }
        }
    }
    public static void main(String[] args)throws Exception{
        int sent=0,seen=0,confirmed=0;
        Random random=new Random(380715);
        for(int trial=0;trial<200;trial++){
            Participant[] p={new Participant(ExchangeTest.anna(),"Left"),new Participant(ExchangeTest.leo(),"Right")};
            ExchangeTest.matched(p[0].app,p[1].app);
            PriorityQueue<Packet> queue=new PriorityQueue<>(Comparator.comparingLong(packet->packet.due));
            long[] blocked={0,0};
            for(long t=4000;t<150000;t+=100){
                for(Participant a:p)a.app.tick(t);
                for(int i=0;i<2;i++){
                    Participant a=p[i];a.check(p[1-i],t);a.attempt(random,t);
                    byte[] signal=a.app.air(t);
                    if(random.nextInt(90)==0)blocked[i]=t+1000+random.nextInt(130)*100;
                    if(signal==null||t<blocked[i]||random.nextInt(100)<70||trial%10==0&&i==1)continue;
                    queue.add(new Packet(t+100+100*random.nextInt(11),1-i,signal));
                    if(random.nextInt(3)==0)queue.add(new Packet(t+100*random.nextInt(12),1-i,signal));
                }
                while(!queue.isEmpty()&&queue.peek().due<=t){
                    Packet f=queue.poll();Participant a=p[f.recipient];
                    a.app.accept(f.frame,t);a.check(p[1-f.recipient],t);
                }
            }
            for(Participant a:p){
                if(a.app.received!=null||a.app.sent!=null||a.app.air(150000)!=null)throw new AssertionError("stale data");
                sent+=a.previous.size();seen+=a.seenByPeer.size();confirmed+=a.receipts.size();a.app.close();
            }
        }
        if(!(sent>seen&&seen>confirmed&&confirmed>0))throw new AssertionError("coverage");
        System.out.printf(Locale.ROOT,"200 simulated exchanges, %d notes sent, %d seen, %d confirmed. No false receipt, redisplay or extended timer.%n",sent,seen,confirmed);
    }
}
