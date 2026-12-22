package roomtone.presence;
import java.util.*;

/** Compare candidate transmission lengths on the same receipt schedules. */
public final class PulseTuning {
    static final int[][] options={{1500,4500,3000,5500},{2000,5000,3000,5000},{2000,5000,2500,5000},
        {2100,5100,2500,4700},{2200,5200,2500,4800},{2250,5250,2500,4750},{2300,5300,2400,4800}};
    static char run(int[] len,String s,int step,long start,long seed,boolean jitter){
        Timing.Decoder d=new Timing.Decoder();
        Random rng=new Random(seed);
        long at=start,t=0;
        for(int i=0;i<s.length();i++){
            long end=t+len[(i%2)*2+(s.charAt(i)=='-'?1:0)];
            if(jitter)end+=i%2==1?rng.nextInt(300):rng.nextInt(81)-40;
            while(at<end){
                if((i&1)==0)d.observe(at);
                at+=step+(jitter?rng.nextInt(201)-100:0);
            }
            t=end;
        }
        d.advance(t+Timing.END);
        return d.result(s.length()==3?Timing.WORDS:Timing.CHECKED);
    }
    public static void main(String[] args){
        boolean fresh=args.length>0;
        System.out.println("durations_ms,mean_letter_seconds,500ms_perfect,1000ms_perfect,500ms_variable,750ms_variable,1000ms_variable,1200ms_variable");
        for(int[] lens:options){
            if(fresh&&lens!=options[0]&&lens!=options[3])continue;
            int total=0;
            for(char c='A';c<='Z';c++){
                total+=8000;String s=Timing.sequence(c,Timing.CHECKED);
                for(int i=0;i<s.length();i++)total+=lens[(i%2)*2+(s.charAt(i)=='-'?1:0)];
            }
            System.out.printf(Locale.ROOT,"%d/%d/%d/%d,%.2f",lens[0],lens[1],lens[2],lens[3],total/26000.);
            for(int param:new int[]{500,1000,-500,-750,-1000,-1200}){
                int step=Math.abs(param),ok=0,wrong=0,n=0;
                for(int i=0;i<30;i++){
                    char c=(char)('A'+i%26);String s=Timing.sequence(c,i>=26?Timing.WORDS:Timing.CHECKED);
                    for(int phase=0;phase<step;phase+=50)for(int run=0;run<(param<0?(fresh?150:12):1);run++){
                        char out=run(lens,s,step,phase,(fresh?5913894L:0L)+run+i*465L+phase*1582L,param<0);
                        n++;if(out==c)ok++;else if(out!='?'&&out!=0)wrong++;
                    }
                }
                System.out.printf(Locale.ROOT,",%.2f%% (%d of %d correct, %d wrong)",ok*100./n,ok,n,wrong);
            }
            System.out.println();
        }
    }
}
