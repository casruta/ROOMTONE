package roomtone.presence;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;

/** Symbols are inferred solely from elapsed time between matching observations. */
final class Timing {
    static final long SHORT=1500,LONG=4500,GAP=3000,LONG_GAP=5500,QUIET=2000,END=8000,RETAIN=15000;
    static final int COUNT=0,MORSE=1,CHECKED=2,WORDS=3;
    static final String[] WORD={"Here","Yes","No","Wait"};
    private static final String[] PAIRS={"...",".--","--.","-.-"};
    static final String[] CODE={".-","-...","-.-.","-..",".","..-.","--.","....","..",".---","-.-",".-..","--","-.","---",".--.","--.-",".-.","...","-","..-","...-",".--","-..-","-.--","--.."};
    static String clean(String s){
        return Normalizer.normalize(s.trim(),Normalizer.Form.NFC).replaceAll("\\s+"," ");
    }
    static boolean named(String s){
        if(s.length()<1 || s.length()>24)return false;
        boolean ok=false;
        for(int i=0;i<s.length();){
            int cp=s.codePointAt(i);i+=Character.charCount(cp);
            if(Character.isISOControl(cp)||Character.getType(cp)==Character.FORMAT)return false;
            if(Character.isLetterOrDigit(cp))ok=true;
        }
        return ok;
    }
    static UUID marker(String code,String sender,String receiver){
        // Visible, deterministic experiment label, not a proof of identity. Never send the raw fields.
        try {
            MessageDigest d=MessageDigest.getInstance("SHA-256");
            for(String item:new String[]{"Roomtone Presence v1",code,sender,receiver}){
                byte[] b=item.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
                d.update(b);d.update((byte)0);Arrays.fill(b,(byte)0);
            }
            byte[] bits=d.digest();
            bits[6]=(byte)((bits[6]&15)|128);bits[8]=(byte)((bits[8]&63)|128);
            ByteBuffer b=ByteBuffer.wrap(bits);UUID id=new UUID(b.getLong(),b.getLong());
            Arrays.fill(bits,(byte)0);return id;
        } catch(NoSuchAlgorithmException e){throw new IllegalStateException();}
    }
    static String pattern(char c,boolean morse){
        if(c<'A'||c>'Z')throw new IllegalArgumentException();
        if(morse)return CODE[c-'A'];
        char[] items=new char[c-'A'+2];Arrays.fill(items,'.');return new String(items);
    }
    /** Alternating bursts and gaps. The final gap and burst give even parity separately. */
    static String sequence(char c,int mode){
        if(c<'A'||c>'Z')throw new IllegalArgumentException();
        if(mode==WORDS){
            if(c>'D')throw new IllegalArgumentException();
            return PAIRS[c-'A'];
        }
        StringBuilder s=new StringBuilder();
        if(mode==CHECKED){
            int parityOn=0,parityOff=0;
            for(int bit=4;bit>=0;bit--){
                int b=((c-'A')>>bit)&1;
                if((bit&1)==0)parityOn^=b;else parityOff^=b;
                s.append(b==0?'.':'-');
            }
            s.append(parityOff==0?'.':'-').append(parityOn==0?'.':'-');
        }else{
            String bursts=pattern(c,mode==MORSE);
            for(int i=0;i<bursts.length();i++){
                if(i>0)s.append('.');
                s.append(bursts.charAt(i));
            }
        }
        return s.toString();
    }
    static int burstCount(String sequence){return (sequence.length()+1)/2;}
    // First and last detections usually underestimate the on time and overestimate the gap.
    // For the two checked codes, allow for incomplete samples at both edges.
    static long interval(String sequence,int index,int mode){
        boolean extended=sequence.charAt(index)=='-';
        if(mode==CHECKED||mode==WORDS)return (index&1)==0?(extended?5100:2100):(extended?4700:2500);
        return (index&1)==0?(extended?LONG:SHORT):GAP;
    }
    static long elapsed(String sequence,int mode){
        long duration=END;
        for(int i=0;i<sequence.length();i++)duration+=interval(sequence,i,mode);
        return duration;
    }
    // Classify observed spans (not the requested on-air lengths). Ignore the ambiguous middle.
    static char classify(long length,boolean isGap){
        if(Math.abs(length-(isGap?GAP:SHORT))<=1000)return '.';
        if(Math.abs(length-(isGap?LONG_GAP:LONG))<=1000)return '-';
        return '?';
    }
    static char checkedLetter(String sequence){
        if(sequence.length()!=7)return '?';
        int value=0,on=0,off=0;
        for(int i=0;i<7;i++){
            char mark=sequence.charAt(i);
            if(mark!='.'&&mark!='-')return '?';
            int b=mark=='-'?1:0;
            if((i&1)==0)on^=b;else off^=b;
            if(i<5)value=2*value+b;
        }
        return on==0&&off==0&&value<26?(char)('A'+value):'?';
    }
    static char readPair(String sequence){
        for(int i=0;i<PAIRS.length;i++)if(PAIRS[i].equals(sequence))return (char)('A'+i);
        return '?';
    }
    static char countLetter(int count){return count>=2 && count<=27?(char)('A'+count-2):'?';}
    static char morseLetter(String pattern){
        for(int i=0;i<26;i++)if(CODE[i].equals(pattern))return (char)('A'+i);
        return '?';
    }
    static long total(String symbols){
        long t=END;
        for(int i=0;i<symbols.length();i++)t+=(i>0?GAP:0)+(symbols.charAt(i)=='.'?SHORT:LONG);
        return t;
    }
    static final class Decoder {
        private long first=-1,last=-1,watermark=-1;
        private String done="",timeline="";
        private int count;
        private long clearAt;
        char byCount,byDuration,byChecked,byWord;
        int finished;
        boolean hasResult(){return finished!=0;}
        int bursts(){return count;}
        boolean recent(long now){return count>0 && now-last<QUIET;}
        long silence(long now){return now-last;}
        private char symbol(){return last-first>=3000?'-':'.';}
        char result(int mode){return mode==WORDS?byWord:mode==CHECKED?byChecked:mode==MORSE?byDuration:byCount;}
        String marks(){return count==0?"":count>27?"…":done+symbol();}
        void observe(long stamp){
            if(stamp<=watermark)return;
            watermark=stamp;
            advance(stamp);
            if(count==0){first=stamp;count=1;}
            else if(stamp-last>=QUIET){
                if(count<=27)done+=symbol();
                if(count<=3)timeline+=String.valueOf(classify(last-first,false))+classify(stamp-last,true);
                count=Math.min(28,count+1);first=stamp;
            }
            last=stamp;
        }
        void advance(long time){
            if(count>0 && time-last>=END){
                byCount=countLetter(count);byDuration=morseLetter(marks());finished=count;
                byChecked=count==4?checkedLetter(timeline+classify(last-first,false)):'?';
                byWord=count==2?readPair(timeline+classify(last-first,false)):'?';
                clearAt=last+END+RETAIN;
                done=timeline="";count=0;first=last=-1;
            }
            if(hasResult() && time>=clearAt){
                byCount=byDuration=byChecked=byWord=0;finished=0;clearAt=0;
            }
        }
        void wipe(){done=timeline="";count=finished=0;first=last=watermark=-1;byCount=byDuration=byChecked=byWord=0;clearAt=0;}
    }
}
