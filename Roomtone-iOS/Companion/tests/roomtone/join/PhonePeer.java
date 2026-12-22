package roomtone.join;

import java.io.*;
import java.util.Base64;
import java.nio.charset.StandardCharsets;

/** Test-only Java process. Each line is one complete transfer of ATT values. */
public final class PhonePeer {
    static final BufferedReader input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
    static final Fragments rx=new Fragments();
    static int transfer=254;
    static byte[] read()throws IOException{
        byte[] result=null;
        for(String token:input.readLine().split(" ")){
            if(result!=null)throw new AssertionError("trailing fragment");
            result=rx.receive(Base64.getDecoder().decode(token),100);
        }
        if(result==null)throw new AssertionError("missing fragment");
        return result;
    }
    static void emit(byte[] frame){
        StringBuilder out=new StringBuilder();
        for(byte[] part:Fragments.split(frame,transfer++)){
            if(out.length()>0)out.append(" ");
            out.append(Base64.getEncoder().encodeToString(part));
        }
        System.out.println(out);
    }
    public static void main(String[] args)throws Exception{
        for(String code:args) {
            Exchange e=new Exchange(code,"Sana","Arun",0,Protocol.LONG);
            try{
                System.out.println(e.theirs.toString()+" "+Fragments.WRITE+" "+Fragments.NOTIFY);
                emit(e.air(0));e.accept(read(),100);emit(e.air(110));
                // The iPhone may answer with its key directly, or commit first.
                if(e.digits()==null)e.accept(read(),120);
                System.out.println(e.digits());
                System.out.println(e.seconds);
                if(!"match".equals(input.readLine())||!e.confirm(300))throw new AssertionError("comparison");
                emit(e.air(400));e.accept(read(),500);
                if(!e.ready()||!e.send("Meet at the café?",4000))throw new AssertionError("confirmation");
                emit(e.air(4100));e.accept(read(),4300);
                if(e.status!=Exchange.DELIVERED)throw new AssertionError("receipt");
                e.accept(read(),4550);
                if(!"Yes ☁".equals(e.received))throw new AssertionError("reply");
                emit(e.air(4600));
                if(!e.send("語".repeat(53)+"?",5000))throw new AssertionError("full note");
                emit(e.air(5100));e.accept(read(),5500);
                if(e.status!=Exchange.DELIVERED||!"🌳".repeat(40).equals(e.received))
                    throw new AssertionError("full reply with embedded receipt");
                emit(e.air(5600));
            }finally{e.close();}
        }
    }
}
