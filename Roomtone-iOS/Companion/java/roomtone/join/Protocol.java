package roomtone.join;

import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Ephemeral, in-person, two-device experiment. No public infrastructure or durable identity. */
final class Protocol {
    static final int COMMIT=1,READY=2,BOTH=3,NOTE=4,RECEIPT=5,SHORT=15,LONG=35;
    static final int KEY_LEN=91, INTRO_LEN=1+KEY_LEN, COMMIT_LEN=33, TAG_LEN=16, HEADER=5, LIMIT=160;
    static final int FRAME_LIMIT=HEADER+TAG_LEN+LIMIT;
    static final int MAX_AD_DATA=18+18+FRAME_LIMIT;
    private static final byte[] DOMAIN=bytes("Roomtone Note v4");
    private static final byte[] EMPTY=new byte[0];
    private static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
    static void clear(byte[] data){if(data!=null)Arrays.fill(data,(byte)0);}
    static byte[] join(byte[]... fields){
        int n=0;for(byte[] f:fields)n+=f.length;
        byte[] out=new byte[n];int at=0;
        for(byte[] f:fields){System.arraycopy(f,0,out,at,f.length);at+=f.length;}
        return out;
    }
    static String clean(String s){
        return Normalizer.normalize(s.trim(),Normalizer.Form.NFC).replaceAll("\\s+"," ");
    }
    static boolean named(String s){
        if(s.isEmpty()||s.length()>24)return false;
        boolean ok=false;
        for(int i=0;i<s.length();){
            int c=s.codePointAt(i);i+=Character.charCount(c);
            if(Character.getType(c)==Character.FORMAT||Character.isISOControl(c))return false;
            if(Character.isLetterOrDigit(c))ok=true;
        }
        return ok;
    }
    static boolean validText(String s){
        if(s==null||s.length()>LIMIT||s.trim().isEmpty()||bytes(s).length>LIMIT)return false;
        boolean visible=false;
        for(int i=0;i<s.length();){
            int c=s.codePointAt(i);i+=Character.charCount(c);
            if(!Character.isWhitespace(c)&&!Character.isSpaceChar(c))visible=true;
            if(Character.isISOControl(c)||Character.getType(c)==Character.SURROGATE||
               c==0x2028||c==0x2029||(c>=0x202a&&c<=0x202e)||(c>=0x2066&&c<=0x2069))return false;
        }
        return visible;
    }
    static boolean isIntroduction(int kind){return kind==SHORT || kind==LONG;}
    /** Frames sent before the room opens. */
    static boolean isSetup(int kind){return kind==COMMIT || isIntroduction(kind);}
    private static byte[] hash(byte[]... blocks)throws GeneralSecurityException{
        MessageDigest d=MessageDigest.getInstance("SHA-256");
        for(byte[] b:blocks)d.update(b);return d.digest();
    }
    static UUID direction(String code,String from,String to)throws GeneralSecurityException{
        byte[] b=hash(DOMAIN,new byte[]{0},bytes(code),new byte[]{0},bytes(clean(from).toLowerCase(Locale.ROOT)),
            new byte[]{0},bytes(clean(to).toLowerCase(Locale.ROOT)));
        b[6]=(byte)((b[6]&15)|128);b[8]=(byte)((b[8]&63)|128);
        ByteBuffer v=ByteBuffer.wrap(b);UUID id=new UUID(v.getLong(),v.getLong());clear(b);return id;
    }
    private static byte[] raw(UUID id){
        return ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }
    private static byte[] mac(byte[] key,byte[]... parts)throws GeneralSecurityException{
        Mac h=Mac.getInstance("HmacSHA256");h.init(new SecretKeySpec(key,"HmacSHA256"));
        for(byte[] a:parts)h.update(a);return h.doFinal();
    }
    /** A promise to use one exact introduction. The public key inside is random, so this reveals nothing. */
    static byte[] commitment(UUID from,byte[] hello)throws GeneralSecurityException{
        return join(new byte[]{COMMIT},hash(bytes("Roomtone Note v4 commit"),raw(from),hello));
    }
    // RFC 5869, HKDF-SHA-256, one 32-byte block for each independent label.
    static byte[] hkdf(byte[] salt,byte[] input,byte[] info)throws GeneralSecurityException{
        byte[] prk=mac(salt,input);
        try{return mac(prk,info,new byte[]{1});}finally{clear(prk);}
    }
    /**
     * Six digits only detect someone between the phones if that person has to pick keys blind.
     * So each phone first sends a commitment, and shows its own key only once the other phone's
     * key can no longer change. An interceptor then gets one guess in a million, not a search.
     */
    static final class Introduction {
        private KeyPair pair;
        final UUID me,them;
        final byte[] commitment;
        private final byte[] hello;
        private byte[] held;
        Introduction(String code,String from,String to,int seconds)throws GeneralSecurityException{
            if(!isIntroduction(seconds))throw new IllegalArgumentException("Unsupported message timer");
            if(!named(clean(from))||!named(clean(to))||!code.matches("[0-9]{6}")||clean(from).equalsIgnoreCase(clean(to)))
                throw new IllegalArgumentException("Choose distinct names and a six-digit room code.");
            me=direction(code,from,to);them=direction(code,to,from);
            if(me.equals(them))throw new IllegalArgumentException("Names are too similar.");
            KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");
            gen.initialize(new ECGenParameterSpec("secp256r1"));pair=gen.generateKeyPair();
            byte[] pub=pair.getPublic().getEncoded();
            if(pub.length!=KEY_LEN)throw new GeneralSecurityException("Unexpected public key format");
            // Both type bytes are covered by the transcript. No timer bytes per note.
            hello=join(new byte[]{(byte)seconds},pub);
            commitment=commitment(me,hello);
        }
        /** Keep the first commitment from the other phone. Later ones never replace it. */
        boolean hold(byte[] theirs){
            if(pair==null||held!=null||theirs.length!=COMMIT_LEN||theirs[0]!=COMMIT||Arrays.equals(theirs,commitment))return false;
            held=theirs.clone();return true;
        }
        /** Null until the other phone's key is fixed. */
        byte[] reveal(){return pair==null||held==null?null:hello.clone();}
        Session accept(byte[] peerHello)throws GeneralSecurityException{
            if(pair==null||peerHello.length!=INTRO_LEN||!isIntroduction(peerHello[0])||
                Arrays.equals(Arrays.copyOfRange(hello,1,INTRO_LEN),Arrays.copyOfRange(peerHello,1,INTRO_LEN)))
                throw new InvalidKeyException();
            byte[] claim=commitment(them,peerHello);
            if(held!=null&&!MessageDigest.isEqual(held,claim))throw new InvalidKeyException("Key changed");
            byte[] encoding=Arrays.copyOfRange(peerHello,1,INTRO_LEN);
            ECPublicKey peer=(ECPublicKey)KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(encoding));
            if(!Arrays.equals(encoding,peer.getEncoded())||
               !((ECPublicKey)pair.getPublic()).getParams().getOrder().equals(peer.getParams().getOrder()))
                throw new InvalidKeyException();
            KeyAgreement agreement=KeyAgreement.getInstance("ECDH");
            agreement.init(pair.getPrivate());agreement.doPhase(peer,true);
            byte[] secret=agreement.generateSecret();
            try{
                boolean first=me.compareTo(them)<0;
                byte[] a=join(raw(me),hello),b=join(raw(them),peerHello);
                byte[] transcript=hash(DOMAIN,first?a:b,first?b:a);
                Session session=new Session(first,transcript,secret);
                // With nothing held, our key is still hidden. A key that arrives first is fixed here instead.
                held=claim;return session;
            }finally{clear(secret);}
        }
        void close(){pair=null;clear(hello);}
    }
    static final class Session {
        private final byte[] tx,rx,transcript;
        private boolean closed;
        String digits;
        Session(boolean first,byte[] transcript,byte[] shared)throws GeneralSecurityException{
            this.transcript=transcript;
            byte[] low=hkdf(transcript,shared,bytes("Roomtone Note v4 lower to higher"));
            byte[] high=hkdf(transcript,shared,bytes("Roomtone Note v4 higher to lower"));
            tx=first?low:high;rx=first?high:low;
            byte[] match=hkdf(transcript,shared,bytes("Roomtone Note v4 compare"));
            digits=String.format(Locale.ROOT,"%06d",(ByteBuffer.wrap(match).getInt()&0xffffffffL)%1_000_000L);
            clear(match);
        }
        private byte[] process(boolean outgoing,byte[] head,byte[] input)throws GeneralSecurityException{
            if(closed)throw new IllegalStateException("Ended");
            // The sender allocates positive monotonic note numbers, each used once per type.
            // Each direction has its own key. Repeats send the cached sealed frame.
            byte[] nonce=new byte[12];System.arraycopy(head,0,nonce,nonce.length-HEADER,HEADER);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(outgoing?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,
                new SecretKeySpec(outgoing?tx:rx,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(transcript);cipher.updateAAD(head);
            return cipher.doFinal(input);
        }
        byte[] seal(int kind,int number,String body)throws GeneralSecurityException{
            byte[] head=ByteBuffer.allocate(HEADER).put((byte)kind).putInt(number).array();
            byte[] plain=body==null?EMPTY:bytes(body);
            try{return join(head,process(true,head,plain));}finally{clear(plain);}
        }
        byte[] open(byte[] frame)throws GeneralSecurityException{
            if(frame.length<HEADER+TAG_LEN||frame.length>FRAME_LIMIT)throw new GeneralSecurityException();
            return process(false,Arrays.copyOf(frame,HEADER),Arrays.copyOfRange(frame,HEADER,frame.length));
        }
        void close(){closed=true;clear(tx);clear(rx);clear(transcript);digits=null;}
    }
}
