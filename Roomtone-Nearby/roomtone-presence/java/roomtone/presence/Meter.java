package roomtone.presence;

import java.util.Arrays;

/** Aggregate counts for a single range trial. No addresses, locations or event log. */
final class Meter {
    static final int TRIAL_SIZE=10;
    private long start,first=-1,last=-1;
    private int bursts,reports,previousFits;
    static String train(){
        char[] s=new char[TRIAL_SIZE*2-1];
        Arrays.fill(s,'.');return new String(s);
    }
    void clear(long time){start=time;first=last=-1;bursts=reports=previousFits=0;}
    void observe(long time){
        if(time<start||time<=last)return;
        if(last<0||time-last>=Timing.QUIET){
            previousFits=fits();bursts++;first=time;
        }
        reports++;last=time;
    }
    int bursts(){return bursts;}
    int reports(){return reports;}
    int fits(){return previousFits+(first>=0&&Timing.classify(last-first,false)=='.'?1:0);}
    boolean recent(long time){return last>=0&&time-last<Timing.QUIET;}
    boolean busy(long time){return last>=0&&time-last<Timing.END;}
    long sinceLast(long time){return last<0?-1:Math.max(0,time-last);}
}
