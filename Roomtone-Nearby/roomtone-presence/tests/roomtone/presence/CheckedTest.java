package roomtone.presence;

import java.util.*;

/** Tests valid letters and every isolated missing burst, merged gap and length error. */
public final class CheckedTest {
    static final Random rand=new Random(43546);
    static List<Character> decode(String s,int lost,int doubled,int merged,boolean jitter){
        List<Character> read=new ArrayList<>();
        long now=200_000;
        Timing.Decoder d=new Timing.Decoder();
        for(int i=0;i<s.length();i++){
            long length=Timing.interval(s,i,Timing.CHECKED);
            if(i%2==1){
                now+=(i/2==merged?1000:length)+(jitter?rand.nextInt(160):0);
                continue;
            }
            int repeat=i/2==doubled?2:1;
            for(int r=0;r<repeat;r++){
                if(r>0)now+=Timing.GAP;
                if(i/2!=lost){
                    long end=now+length;
                    long stamp=now+(jitter?rand.nextInt(240):0);
                    // Catch an intermediate result if an interior loss splits one frame.
                    d.advance(stamp);
                    if(d.hasResult())read.add(d.byChecked);
                    while(stamp<end){
                        d.observe(stamp);
                        stamp+=jitter?70+rand.nextInt(230):100;
                    }
                }
                now+=length;
            }
        }
        d.advance(now+Timing.END);if(d.hasResult())read.add(d.byChecked);
        return read;
    }
    static int rejected=0;
    static void reject(List<Character> out){
        if(out.isEmpty())throw new AssertionError("expected a partial result");
        for(char c:out)if(c!='?')throw new AssertionError("undetected corruption "+out);
        rejected++;
    }
    static void check(boolean b,String what){if(!b)throw new AssertionError(what);}
    public static void main(String[] args){
        Set<String> code=new HashSet<>();
        long min=Long.MAX_VALUE,max=0,total=0;
        int valid=0;
        for(char c='A';c<='Z';c++){
            for(int mode=0;mode<2;mode++)check(Timing.elapsed(Timing.sequence(c,mode),mode)==
                Timing.total(Timing.pattern(c,mode==1)),"old modes");
            String s=Timing.sequence(c,Timing.CHECKED);
            check(code.add(s)&&s.length()==7&&Timing.checkedLetter(s)==c,"letter "+c);
            long t=Timing.elapsed(s,Timing.CHECKED);min=Math.min(t,min);max=Math.max(t,max);total+=t;
            for(int r=0;r<100;r++){
                List<Character> out=decode(s,-1,-1,-1,r>0);
                check(out.size()==1&&out.get(0)==c,"jitter "+c+" "+out);
                valid++;
            }
            for(int i=0;i<4;i++){
                reject(decode(s,i,-1,-1,false));reject(decode(s,-1,i,-1,false));
                if(i<3)reject(decode(s,-1,-1,i,false));
            }
            for(int i=0;i<7;i++){
                String flipped=s.substring(0,i)+(s.charAt(i)=='.'?'-':'.')+s.substring(i+1);
                check(Timing.checkedLetter(flipped)=='?',"flipped interval");
                reject(decode(flipped,-1,-1,-1,false));
                check(Timing.checkedLetter(s.substring(0,i)+"?"+s.substring(i+1))=='?',"unknown interval");
            }
        }
        for(int i=0;i<128;i++){
            String s=Integer.toBinaryString(128+i).substring(1).replace('0','.').replace('1','-');
            check((Timing.checkedLetter(s)!='?')==code.contains(s),"code space");
        }
        check(Timing.classify(3000,false)=='?'&&Timing.classify(4200,true)=='?',"reject ambiguous times");
        check(Timing.classify(0,false)=='?'&&Timing.classify(7200,true)=='?',"reject poor samples");
        System.out.printf(Locale.ROOT,"PASS: %d valid frames, %d rejected single faults, all 128 binary patterns. Ideal %.1f–%.1f s, mean %.2f s.%n",valid,rejected,min/1000.,max/1000.,total/26000.);
    }
}
