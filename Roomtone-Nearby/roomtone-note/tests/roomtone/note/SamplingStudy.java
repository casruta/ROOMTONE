package roomtone.note;

/** Paced, lossless sampling only. This is not a range or link-budget model. */
public final class SamplingStudy {
    static final int START=4000;
    public static void main(String[] args)throws Exception{
        System.out.println("report_period_ms,trials,received,receipt_seen");
        for(int period:new int[]{100,500,1000,1500,2000,3000,5000}){
            int n=0,got=0,receipt=0;
            for(int x=0;x<period;x+=100)for(int y=0;y<period;y+=100){
                Exchange a=ExchangeTest.anna(),b=ExchangeTest.leo();
                ExchangeTest.matched(a,b);
                ExchangeTest.check(a.send("Yes",START),"send");
                for(int dt=0;dt<=Exchange.RETRY_FOR;dt+=100){
                    long t=START+dt;
                    byte[] send=dt%period==x?ExchangeTest.copy(a.air(t)):null;
                    byte[] reply=dt%period==y?ExchangeTest.copy(b.air(t)):null;
                    if(send!=null)b.accept(send,t);if(reply!=null)a.accept(reply,t);
                    if(a.status==Exchange.DELIVERED)break;
                }
                n++;if("Yes".equals(b.received))got++;
                if(a.status==Exchange.DELIVERED){if(b.received==null)throw new AssertionError();receipt++;}
                a.close();b.close();
            }
            if(got!=n)throw new AssertionError("sender should be visible at least once");
            System.out.printf("%d,%d,%d,%d%n",period,n,got,receipt);
        }
    }
}
