package roomtone.presence;
public class Readings {
    public static void main(String[] args){
        for (String[] example: new String[][]{
            {"029573","Arun","Sana"},{"385659","Zoe\u0308   A","Lin"},{"009015","Անի","高 李"}
        }) {
            String name = Timing.clean(example[1]),peer = Timing.clean(example[2]);
            System.out.println("# "+Timing.marker(example[0],name,peer)+" "+Timing.marker(example[0],peer,name));
        }
        for(int mode=0;mode<4;mode++)for(int j=0;j<(mode==3?4:26);j++){
            String seq=Timing.sequence((char)('A'+j),mode);
            StringBuilder text=new StringBuilder(mode+" "+j+" "+Timing.elapsed(seq,mode)+" ");
            for(int i=0;i<seq.length();i++){
                if(i>0)text.append(",");
                text.append(Timing.interval(seq,i,mode));
            }
            for(int step:new int[]{100,500,1000,1500,2000,3000,5000}){
                text.append(" ");
                for(int phase=0;phase<step;phase+=100){
                    if(phase>0)text.append(",");
                    String result=SamplingStudy.observe(seq,mode,step,phase);
                    text.append(result.isEmpty()?"_":result);
                }
            }
            System.out.println(text);
        }
    }
}
