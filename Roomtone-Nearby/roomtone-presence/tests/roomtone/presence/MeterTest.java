package roomtone.presence;
final class MeterTest {
    static void eq(long actual,long expected){if(actual!=expected)throw new AssertionError(actual+" vs "+expected);}
    public static void main(String[] args){
        Meter m=new Meter();String sequence=Meter.train();
        eq(Timing.burstCount(sequence),10);eq(Timing.elapsed(sequence,Timing.COUNT),50000);
        for(int omissions=0;omissions<1024;omissions++){
            m.clear(10000);m.observe(9999);int expected=10-Integer.bitCount(omissions);
            for(int i=0;i<10;i++){
                if((omissions&(1<<i))!=0)continue;
                long start=10000+i*4500;
                for(int j=0;j<15;j++){
                    m.observe(start+j*100);m.observe(start+j*100);m.observe(start+j*100-100);
                }
            }
            eq(m.bursts(),expected);eq(m.reports(),expected*15);eq(m.fits(),expected);
        }
        m.clear(0);m.observe(1);eq(m.fits(),0);m.observe(501);eq(m.fits(),1);
        m.observe(2050);m.observe(2800);eq(m.fits(),0);
        m.observe(6500);m.observe(8000);eq(m.bursts(),2);eq(m.fits(),1);
        if(!m.recent(9999)||m.recent(10000)||!m.busy(15999)||m.busy(16000))throw new AssertionError("timeouts");
        m.clear(20000);m.observe(19999);eq(m.bursts(),0);eq(m.reports(),0);eq(m.fits(),0);
        System.out.println("PASS: all 1,024 combinations of missing range bursts, duplicate reports, sparse spans and reset.");
    }
}
