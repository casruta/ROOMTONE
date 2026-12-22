package roomtone.note;

import java.io.*;
import java.util.Base64;
import java.nio.charset.StandardCharsets;

/** Test process exchanging only public and sealed frames with an independent Web Crypto peer. */
public final class WirePeer {
    static final BufferedReader input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
    static byte[] read()throws IOException{return Base64.getDecoder().decode(input.readLine());}
    static void emit(byte[] frame){System.out.println(Base64.getEncoder().encodeToString(frame));}
    public static void main(String[] args)throws Exception{
        Exchange e=new Exchange("029573","Sana","Arun",0,Integer.parseInt(args[0]));
        try{
            emit(e.air(0));e.accept(read(),100);
            emit(e.air(110));e.accept(read(),120);
            System.out.println(e.digits());
            System.out.println(e.seconds);
            if(!"match".equals(input.readLine())||!e.confirm(300))throw new AssertionError("comparison");
            emit(e.air(400));e.accept(read(),500);
            if(!e.ready()||!e.send("Meet at the café?",4000))throw new AssertionError("confirmation");
            emit(e.air(4100));e.accept(read(),4550);
            if(e.status!=Exchange.DELIVERED||!"Yes ☁".equals(e.received))throw new AssertionError("reply");
            emit(e.air(4600));
        }finally{e.close();}
    }
}
