package roomtone.presence;

/**
 * Deliberately artificial sampling schedule. See exactly one announcement every P ms
 * while the sender is active. All start phases spaced at 100 ms are tried.
 */
public final class SamplingStudy {
    static String observe(String seq,int mode,int period,int phase){
        Timing.Decoder d=new Timing.Decoder();
        StringBuilder output=new StringBuilder();
        long t=0,prior=-1;
        for(int i=0;i<seq.length();i++){
            long end=t+Timing.interval(seq,i,mode);
            if((i&1)==0){
                for(long at=t;at<end;at+=100){
                    if(at%period!=phase)continue;
                    if(prior>=0&&at-prior>=Timing.END){
                        d.advance(prior+Timing.END);output.append(d.result(mode));
                    }
                    d.observe(at);prior=at;
                }
            }
            t=end;
        }
        if(prior>=0){d.advance(prior+Timing.END);output.append(d.result(mode));}
        return output.toString();
    }
    public static void main(String[] args){
        String[] labels={"Count","Morse","Checked","Words"};
        System.out.println("mode,report_period_ms,trials,correct,wrong_valid_reading,rejected,no_signal");
        for(int step:new int[]{100,500,1000,1500,2000,3000,5000}){
            for(int mode=0;mode<4;mode++){
                int right=0,wrong=0,invalid=0,none=0,n=mode==3?4:26;
                for(int j=0;j<n;j++){
                    char c=(char)('A'+j);
                    String seq=Timing.sequence(c,mode);
                    for(int phase=0;phase<step;phase+=100){
                        String read=observe(seq,mode,step,phase);
                        if(read.equals(String.valueOf(c)))right++;
                        else if(read.isEmpty())none++;
                        else if(read.replace("?","").isEmpty())invalid++;
                        else wrong++;
                    }
                }
                int cases=right+wrong+invalid+none;
                if(cases!=n*step/100||step==100&&right!=cases)throw new AssertionError();
                System.out.printf("%s,%d,%d,%d,%d,%d,%d%n",labels[mode],step,cases,right,wrong,invalid,none);
            }
        }
    }
}
