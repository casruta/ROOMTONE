package roomtone.silent;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** State is owned by the UI thread. Times are monotonic milliseconds, never wall-clock dates. */
final class Conversation {
    static final long ACK_LIMIT=5000L, VERIFY_LIMIT=60000L;
    static final class Line {
        String text;
        final boolean mine;
        final long expires;
        boolean pending;
        Line(String text,boolean mine,long expires) {
            this.text=text;this.mine=mine;this.expires=expires;this.pending=mine;
        }
        void wipe(){text="";pending=false;}
        int left(long now) {return Math.max(0, (int)((expires-now+999)/1000));}
    }
    final List<Line> lines = new ArrayList<>();
    private final boolean host;
    private boolean sentHello,accepted,peerAccepted,closed;
    private Line awaiting;
    private long ackBy,verifyBy;
    String me,other;
    int code;
    boolean fixed;

    Conversation(String name,int hostCode,boolean longReading) {
        if (!Policy.nameOK(name) || (hostCode!=0 && (hostCode<100000 || hostCode>999999)))
            throw new IllegalArgumentException();
        me=name;code=hostCode;host=hostCode!=0;fixed=longReading;
    }
    Wire.Frame hello(long now) {
        if (closed || sentHello) throw new IllegalStateException();
        sentHello=true;verifyBy=now+VERIFY_LIMIT;
        return Wire.Frame.hello(me,code,fixed);
    }
    boolean live(){return !closed && accepted && peerAccepted;}
    boolean waiting(){return accepted && !peerAccepted;}
    boolean awaiting(){return awaiting!=null;}
    boolean timedOut(long now){
        return !closed && (awaiting!=null && now>=ackBy || !live() && sentHello && now>=verifyBy);
    }
    // No timing loop for an idle conversation. Only schedule an actual deadline or a visible tick.
    long nextWake(long now){
        if (closed) return Long.MAX_VALUE;
        long due=live() || !sentHello ? Long.MAX_VALUE : verifyBy;
        if (awaiting!=null) due=Math.min(due,ackBy);
        for (Line line:lines){
            long remaining=line.expires-now;
            long next=remaining<=0 ? now : now+1+(remaining-1)%1000L;
            due=Math.min(due,next);
        }
        return due;
    }
    Wire.Frame agree(long now) throws IOException {
        if (closed || other==null || accepted || timedOut(now)) throw Wire.invalid();
        accepted=true;
        return Wire.Frame.empty(Wire.ACCEPT);
    }
    private int count(boolean mine){
        int n=0;for(Line line:lines) if(line.mine==mine)n++;return n;
    }
    boolean canSend(){return live() && !awaiting() && count(true)<Policy.MAX_LIVE_PER_SENDER;}
    Wire.Frame send(String message,long now) throws IOException {
        expire(now);
        if (!canSend() || !Policy.textOK(message)) throw Wire.invalid();
        awaiting=add(message,true,now);
        ackBy=now+ACK_LIMIT;
        return Wire.Frame.chat(message);
    }
    private Line add(String message,boolean mine,long now){
        Line l=new Line(message,mine,now+1000L*Policy.seconds(message,fixed));
        lines.add(l);return l;
    }
    // Output is either a receipt or null. Never accept a message before both confirmations.
    Wire.Frame receive(Wire.Frame f,long now) throws IOException {
        if (closed || !sentHello || timedOut(now)) throw Wire.invalid();
        expire(now);
        if (other==null){
            if (f.kind!=Wire.HELLO || !Policy.nameOK(f.value) ||
                (host ? f.number!=0 : f.number<100000 || f.number>999999))
                throw Wire.invalid();
            other=f.value;
            if (!host) code=f.number;
            fixed|=f.fixed;
            return null;
        }
        if (f.kind==Wire.ACCEPT && !peerAccepted){peerAccepted=true;return null;}
        if (!live()) throw Wire.invalid();
        if (f.kind==Wire.ACK && awaiting!=null) {
            awaiting.pending=false;awaiting=null;return null;
        }
        if (f.kind==Wire.TEXT || (f.kind>=Wire.YES && f.kind<=Wire.DOT)){
            if (!Policy.textOK(f.message()) || count(false)>=2*Policy.MAX_LIVE_PER_SENDER)
                throw Wire.invalid();
            add(f.message(),false,now);
            return Wire.Frame.empty(Wire.ACK);
        }
        throw Wire.invalid();
    }
    boolean expire(long now) {
        boolean changed=false;
        for (int i=lines.size()-1;i>=0;i--) {
            Line line=lines.get(i);
            if (now>=line.expires) {line.wipe();lines.remove(i);changed=true;}
        }
        return changed;
    }
    void close(){
        closed=true;
        for (Line l:lines)l.wipe();
        lines.clear();awaiting=null;me=other=null;code=0;fixed=false;
    }
}
