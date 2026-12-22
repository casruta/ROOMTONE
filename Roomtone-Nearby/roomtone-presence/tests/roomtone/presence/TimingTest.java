package roomtone.presence;

import java.util.Random;
import java.util.UUID;

/** Synthetic timestamps only. These tests do not estimate real radio performance. */
public final class TimingTest {
    private static void check(boolean b,String label){
        if(!b)throw new AssertionError(label);
    }
    private static final Random rng=new Random(15731);
    private static void window(Timing.Decoder r,long start,long duration){
        for(long stamp=start;stamp<start+duration;stamp+=100)r.observe(stamp);
    }
    private static void exchange(char letter,boolean morse){
        String s=Timing.pattern(letter,morse);
        Timing.Decoder r=new Timing.Decoder();
        long start=1_000_000L;
        for(int i=0;i<s.length();i++){
            long length=s.charAt(i)=='.'?Timing.SHORT:Timing.LONG;
            // Variable sampling with partial loss at the edges, at least one observation per burst.
            for(long t=start+rng.nextInt(300);t<start+length-180;t+=50+rng.nextInt(400)){
                r.observe(t);r.observe(t);r.observe(t-5);
                check(r.bursts()==i+1,"burst count");
            }
            start+=length+Timing.GAP;
        }
        long end=start-Timing.GAP+Timing.END;
        check(end-1_000_000L==Timing.total(s),"duration");
        r.advance(end);
        check(r.hasResult() && r.finished==s.length(),"finalization");
        check((morse?r.byDuration:r.byCount)==letter,"wrong letter "+letter);
        r.advance(end+Timing.RETAIN);check(!r.hasResult(),"expiry");
    }
    public static void main(String[] args){
        for(int i=0;i<50;i++)for(char c='A';c<='Z';c++){
            exchange(c,false);exchange(c,true);
        }
        check(Timing.total(Timing.pattern('B',false))==18500,"B duration");
        check(Timing.total(Timing.pattern('A',true))==17000,"Morse A duration");
        check(Timing.pattern('Z',false).length()==27,"Z count");
        check(Timing.pattern('S',true).equals("...")&&Timing.pattern('O',true).equals("---"),"SOS");
        Timing.Decoder r=new Timing.Decoder();
        r.advance(100_000);check(!r.hasResult() && !r.recent(100_000),"silence");
        window(r,100,1500);window(r,4600,1500); // Completely missed third burst.
        r.advance(13999);check(!r.hasResult(),"early end");
        r.advance(14000);check(r.byCount=='A'&&r.byDuration=='I',"missed B reads A");
        r.advance(28999);check(r.hasResult(),"early expiry");
        r.advance(29000);check(!r.hasResult()&&r.byCount==0&&r.byDuration==0,"retention boundary");
        r.wipe();window(r,100,1500);window(r,2600,1500);window(r,5100,1500);
        r.advance(15000);check(r.finished==1&&r.byCount=='?'&&r.byDuration=='T',"merge");
        r.wipe();r.observe(100);check(r.recent(2099)&&!r.recent(2100),"quiet boundary");
        r.observe(2100);check(r.bursts()==2,"separation");
        r.observe(10100);check(r.byCount=='A'&&r.bursts()==1,"new letter");
        r.wipe();check(!r.hasResult()&&r.bursts()==0&&r.marks().isEmpty(),"reset");
        for(int i=0;i<29;i++)r.observe(100+4000*i);
        r.advance(121000);check(r.byCount=='?'&&r.byDuration=='?',"overlong input");
        String me=Timing.clean("  Zoe\u0308    A  ");
        check(me.equals("Zoë A"),"canonical name");
        UUID f=Timing.marker("385659",me,"Lin");
        check(f.equals(Timing.marker("385659","ZOË A","lin")),"same label");
        check(!f.equals(Timing.marker("385659","Lin",me)),"other direction");
        check(!f.equals(Timing.marker("385658",me,"Lin")),"different trial");
        check(Timing.named(me)&&!Timing.named("–")&&!Timing.named("a\u0000b"),"names");
        System.out.println("PASS: 2600 synthetic letter trials, timing boundaries, loss, merging, clearing and marker selection.");
    }
}
