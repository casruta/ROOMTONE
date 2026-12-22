package roomtone.silent;

import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Arrays;

/** No Android dependencies. Identical rules on both ends of the link. */
final class Policy {
    static final int MAX_TEXT = 512, MAX_NAME = 64;
    static final String[] SIGNALS = {"Yes", "No", "Wait", "●"};
    static final int MAX_LIVE_PER_SENDER = 8;

    static int bytes(String s) {
        byte[] b = s.getBytes(StandardCharsets.UTF_8);
        int size = b.length;
        Arrays.fill(b, (byte) 0);
        return size;
    }
    static boolean space(int cp) {
        return Character.isWhitespace(cp) || Character.isSpaceChar(cp);
    }
    static String clean(String raw) {
        String s = Normalizer.normalize(raw, Normalizer.Form.NFC);
        StringBuilder b = new StringBuilder();
        boolean pendingSpace = false;
        for (int i=0; i<s.length();) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (space(cp)) { pendingSpace = b.length()>0; continue; }
            if (Character.isISOControl(cp) || cp==0xfeff ||
                    (cp>=0x202a && cp<=0x202e) || (cp>=0x2066 && cp<=0x2069) ||
                    (cp>=0xd800 && cp<=0xdfff)) continue;
            if (pendingSpace) b.append(' ');
            b.appendCodePoint(cp);
            pendingSpace = false;
        }
        return b.toString();
    }
    static boolean nameOK(String s) {
        if (s.isEmpty() || bytes(s)>MAX_NAME || s.codePointCount(0,s.length())>24 || !s.equals(clean(s)))
            return false;
        boolean hasLetterOrDigit = false;
        for (int i=0; i<s.length();) {
            int c = s.codePointAt(i);
            i += Character.charCount(c);
            if (Character.getType(c)==Character.FORMAT) return false;
            if (Character.isLetterOrDigit(c)) hasLetterOrDigit = true;
        }
        return hasLetterOrDigit;
    }
    static boolean textOK(String s) {
        if (s.isEmpty() || bytes(s)>MAX_TEXT || !s.equals(clean(s))) return false;
        for (int i=0; i<s.length();) {
            int c = s.codePointAt(i); i+=Character.charCount(c);
            if (!space(c) && Character.getType(c)!=Character.FORMAT) return true;
        }
        return false;
    }
    // 5 s to notice + one second per two short words. Allow for long or unspaced text.
    static int seconds(String s, boolean fixed) {
        if (fixed) return 45;
        int words=0, points=0, east=0;
        boolean inWord=false;
        for (int i=0; i<s.length();) {
            int c=s.codePointAt(i); i+=Character.charCount(c); points++;
            if (space(c)) inWord=false;
            else if (!inWord) { words++; inWord=true; }
            if ((c>=0x3040 && c<=0x30ff) || (c>=0x3400 && c<=0x9fff) ||
                    (c>=0xac00 && c<=0xd7af) || (c>=0x20000 && c<=0x323af)) east++;
        }
        int units=Math.max(words,Math.max((points+5)/6,(east+1)/2));
        return Math.max(15,Math.min(45, 5 + (units+1)/2));
    }
    private Policy() {}
}
