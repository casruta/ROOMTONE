package roomtone.silent;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Framing inside Android's secure Bluetooth Classic socket. No addresses or names on chat frames. */
final class Wire {
    static final int HELLO=0, ACCEPT=1, TEXT=2, ACK=3, YES=4, NO=5, WAIT=6, DOT=7;
    static final int VERSION=1;
    static final class Frame {
        final int kind;
        final boolean fixed;
        final int number;
        final String value;
        Frame(int kind,String value,int number,boolean fixed) {
            this.kind=kind;this.value=value;this.number=number;this.fixed=fixed;
        }
        static Frame hello(String name,int code,boolean fixed) { return new Frame(HELLO,name,code,fixed); }
        static Frame empty(int kind) { return new Frame(kind,"",0,false); }
        static Frame chat(String s) {
            for (int k=0;k<Policy.SIGNALS.length;k++)
                if (s.equals(Policy.SIGNALS[k])) return empty(YES+k);
            return new Frame(TEXT,s,0,false);
        }
        String message() {return kind==TEXT ? value : Policy.SIGNALS[kind-YES];}
    }

    static IOException invalid() {return new IOException("Unexpected session data");}
    static void write(DataOutputStream out,Frame f) throws IOException {
        byte[] body=f.value.getBytes(StandardCharsets.UTF_8);
        try {
            int n=body.length+(f.kind==HELLO ? 6 : 0);
            if (!sizeOK(f.kind,n)) throw invalid();
            ByteBuffer b=ByteBuffer.allocate(2+n);
            try {
                b.putShort((short)((f.kind<<13) | n));
                if (f.kind==HELLO) b.put((byte)VERSION).put((byte)(f.fixed?1:0)).putInt(f.number);
                b.put(body);
                out.write(b.array());
                out.flush();
            } finally {Arrays.fill(b.array(),(byte)0);}
        } finally {Arrays.fill(body,(byte)0);}
    }
    private static boolean sizeOK(int k,int n) {
        if (k==HELLO) return n>=7 && n<=6+Policy.MAX_NAME;
        if (k==TEXT) return n>0 && n<=Policy.MAX_TEXT;
        return k>=ACCEPT && k<=DOT && n==0;
    }
    static Frame read(DataInputStream in) throws IOException {
        int h=in.readUnsignedShort(), k=h>>>13, n=h&8191;
        if (!sizeOK(k,n)) throw invalid();
        if (n==0) return Frame.empty(k);
        int code=0, flag=0;
        if (k==HELLO) {
            if (in.readUnsignedByte()!=VERSION) throw invalid();
            flag=in.readUnsignedByte();
            if (flag>1) throw invalid();
            code=in.readInt(); n-=6;
        }
        byte[] data=new byte[n];
        try {
            in.readFully(data);
            String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString();
            if (k==HELLO ? !Policy.nameOK(text) : !Policy.textOK(text)) throw invalid();
            return new Frame(k,text,code,flag!=0);
        } finally {Arrays.fill(data,(byte)0);}
    }
    private Wire(){}
}
