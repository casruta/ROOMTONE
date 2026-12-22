package roomtone.join;

import java.io.ByteArrayOutputStream;
import java.util.UUID;

/** Matches the iOS link. An intact frame uses one value where possible, with a 23-byte ATT MTU fallback. */
final class Fragments {
    static final UUID WRITE=UUID.fromString("D42A55AD-FFDA-4718-BB13-6E5C23908210");
    static final UUID NOTIFY=UUID.fromString("C87F4EBA-AED2-495B-8966-EF709E900DDD");
    static final int PART=18, LIMIT=(Protocol.FRAME_LIMIT+PART-1)/PART;
    static byte[][] split(byte[] packet,int id){return split(packet,id,20);}
    static byte[][] split(byte[] packet,int id,int maximum){
        if(packet==null||packet.length<1||packet.length>Protocol.FRAME_LIMIT)throw new IllegalArgumentException();
        if(packet.length>20&&packet.length<=maximum)return new byte[][]{packet.clone()};
        int n=(packet.length+PART-1)/PART;
        byte[][] chunks=new byte[n][];
        for(int i=0; i<n; i++){
            int length=Math.min(PART,packet.length-i*PART);
            byte[] chunk=chunks[i]=new byte[length+2];
            chunk[0]=(byte)id;
            chunk[1]=(byte)((n-1)<<4|i);
            System.arraycopy(packet,i*PART,chunk,2,length);
        }
        return chunks;
    }
    private ByteArrayOutputStream buffer;
    private byte id;
    private int count,next;
    private long expires;
    void clear(){buffer=null;next=count=0;expires=0;}
    byte[] receive(byte[] chunk,long time){
        if(chunk==null||chunk.length<3||chunk.length>Protocol.FRAME_LIMIT){clear();return null;}
        if(chunk.length>20){clear();return chunk.clone();}
        int n=((chunk[1]&255)>>>4)+1,i=chunk[1]&15;
        if(i==0){
            id=chunk[0];count=n;next=0;expires=time+4000;
            buffer=new ByteArrayOutputStream(Protocol.FRAME_LIMIT);
        }
        if(buffer==null||time>=expires||chunk[0]!=id||n!=count||count>LIMIT||
            i!=next||i>=count||(i+1<count&&chunk.length!=20)||
            buffer.size()+chunk.length-2>Protocol.FRAME_LIMIT){clear();return null;}
        buffer.write(chunk,2,chunk.length-2);next++;
        if(next!=count)return null;
        byte[] packet=buffer.toByteArray();
        clear();return packet;
    }
}
