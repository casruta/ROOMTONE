package roomtone.presence;

import java.util.*;

/** Controlled test, with exactly one isolated letter or word. No distance or RF assumptions. */
public final class FaultStudy {
    static char read(String seq,int mode,boolean loseLast){
        Timing.Decoder d=new Timing.Decoder();
        long t=1_000_000;
        for(int i=0;i<seq.length();i++){
            long length=Timing.interval(seq,i,mode);
            if((i&1)==0&&(!loseLast||i<seq.length()-1)){
                for(long j=0;j<length;j+=100)d.observe(t+j);
            }
            t+=length;
        }
        d.advance(t+Timing.END);return d.result(mode);
    }
    static void expect(boolean good){if(!good)throw new AssertionError("unexpected result");}
    static String flip(String s,int i){return s.substring(0,i)+(s.charAt(i)=='.'?'-':'.')+s.substring(i+1);}
    public static void main(String[] args){
        String[] name={"Count","Morse","Checked","Words"};
        int[] wrongExpected={25,24,0,0},rejectedExpected={1,0,26,4},missingExpected={0,2,0,0};
        System.out.println("Mode,items,minimum_s,mean_s,maximum_s,lost_final_wrong,lost_final_rejected,lost_final_no_detection");
        for(int m=0;m<4;m++){
            int wrong=0,missing=0,invalid=0,n=m==3?4:26;
            long min=Long.MAX_VALUE,max=0,total=0;
            for(int k=0;k<n;k++){
                char c=(char)('A'+k);String seq=Timing.sequence(c,m);
                long duration=Timing.elapsed(seq,m);
                min=Math.min(min,duration);max=Math.max(max,duration);total+=duration;
                expect(read(seq,m,false)==c);
                char got=read(seq,m,true);
                if(got==0)missing++;else if(got=='?')invalid++;else if(got!=c)wrong++;
                if(m==Timing.WORDS){
                    expect(Timing.burstCount(seq)==2);
                    for(int pos=0;pos<3;pos++)expect(read(flip(seq,pos),m,false)=='?');
                }
            }
            expect(wrong==wrongExpected[m]&&invalid==rejectedExpected[m]&&missing==missingExpected[m]);
            System.out.printf(Locale.ROOT,"%s,%d,%.1f,%.2f,%.1f,%d,%d,%d%n",name[m],n,min/1000.,total/(1000.*n),max/1000.,wrong,invalid,missing);
        }
        int pairs=0,wrong=0;
        for(char c='A';c<='Z';c++){
            String s=Timing.sequence(c,Timing.CHECKED);
            for(int i=0;i<7;i++)for(int j=i+1;j<7;j++){
                char got=read(flip(flip(s,i),j),Timing.CHECKED,false);
                expect(got!=c&&got!=0);pairs++;if(got!='?')wrong++;
            }
        }
        expect(wrong>0&&wrong<pairs);
        System.err.printf("With two changed intervals, %d of %d checked frames produced a different valid letter.%n",wrong,pairs);
    }
}
