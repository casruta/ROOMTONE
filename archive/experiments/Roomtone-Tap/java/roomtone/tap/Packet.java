package roomtone.tap;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
/** A single short ISO-DEP exchange for our own foreground app. */
final class Packet {
    // SELECT by the same proprietary application identifier listed in res/xml/roomtone.xml.
    static final byte[] SELECT={0, (byte)0xA4,4,0,10,(byte)0xF0,0x52,0x4F,0x4F,0x4D,0x54,0x41,0x50,0x30,0x31,0};
    static final byte[] OK={(byte)0x90,0}, REJECT={0x6A,(byte)0x82};
    static final int LIMIT=206;
    static boolean valid(String s){
        return s!=null && s.length()>=4 && s.length()<=LIMIT &&
          (s.startsWith("N1.") || s.startsWith("M1.")) && s.matches("[A-Za-z0-9._-]+");
    }
    static byte[] request(String text) throws IOException {
        if(!valid(text))throw new IOException();
        byte[] data=text.getBytes(StandardCharsets.US_ASCII), command=new byte[data.length+6];
        command[0]=(byte)0x80;command[1]=0x24;command[2]=0;command[3]=0;
        command[4]=(byte)data.length;
        System.arraycopy(data,0,command,5,data.length);
        return command;
    }
    static byte[] response(String text) throws IOException{
        if(!valid(text))throw new IOException();
        byte[] data=text.getBytes(StandardCharsets.US_ASCII);
        byte[] reply=Arrays.copyOf(data,data.length+2);
        reply[data.length]=(byte)0x90;return reply;
    }
    static String read(byte[] data,boolean incoming) throws IOException{
        int payload=data.length-(incoming?6:2);
        if(payload<4 || payload>LIMIT)throw new IOException();
        if(incoming){
            if(data[0]!=(byte)0x80 || data[1]!=0x24 || data[2]!=0 || data[3]!=0 ||
                (data[4]&255)!=payload || data[data.length-1]!=0)throw new IOException();
        }else if(data[payload]!=(byte)0x90 || data[payload+1]!=0)throw new IOException();
        String s=new String(data,incoming?5:0,payload,StandardCharsets.US_ASCII);
        if(!valid(s))throw new IOException();
        return s;
    }
    private Packet(){}
}
