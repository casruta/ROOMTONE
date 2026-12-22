package roomtone.tap;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.nfc.NfcAdapter;
import android.nfc.tech.IsoDep;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.json.JSONObject;

/** Local UI with one purpose-specific, foreground NFC exchange per user action. */
public class Tap extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private FrameLayout root;
    private WebView web;
    private NfcAdapter nfc;
    private boolean front,reading;
    private volatile int serial;
    private TapService.Offer offered;
    private final Runnable expire=()->finishExchange(serial,null);
    @Override protected void onCreate(Bundle saved){
        super.onCreate(null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);
        root=new FrameLayout(this);root.setBackgroundColor(0xfff4f6f1);root.setSaveEnabled(false);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if(Build.VERSION.SDK_INT>=29)
            root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,insets)->{
                android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|
                        WindowInsets.Type.ime()|WindowInsets.Type.displayCutout());
                v.setPadding(i.left,i.top,i.right,i.bottom);return insets;
            });
        }
        setContentView(root);nfc=NfcAdapter.getDefaultAdapter(this);
    }
    private void notice(String message){
        TextView t=new TextView(this);t.setPadding(48,64,48,64);t.setTextColor(0xff102f31);
        t.setGravity(Gravity.CENTER);t.setTextSize(18);t.setText(message);
        root.addView(t);
    }
    public final class Bridge {
        @JavascriptInterface public void begin(boolean hold,String payload,int seconds){
            main.post(()->{
                if(!front || web==null || !Packet.valid(payload) || reading || offered!=null)return;
                open(hold,payload,Math.max(1,Math.min(45,seconds))*1000L);
            });
        }
        @JavascriptInterface public void cancel(){main.post(Tap.this::disarm);}
    }
    private void disarm(){
        serial++;main.removeCallbacks(expire);
        if(offered!=null && TapService.pending==offered)TapService.pending=null;
        offered=null;
        if(reading){
            try{nfc.disableReaderMode(this);}catch(RuntimeException ignored){}
            reading=false;
        }
    }
    private void finishExchange(int token,String result){
        if(!front || web==null || token!=serial)return;
        disarm();
        web.evaluateJavascript("window.receiveTap("+(result==null?"null":JSONObject.quote(result))+")",null);
    }
    private void open(boolean hold,String payload,long duration){
        int token=++serial;
        long limit=SystemClock.elapsedRealtime()+duration;
        main.postDelayed(expire,duration);
        if(nfc==null || !nfc.isEnabled()){finishExchange(token,null);return;}
        if(hold){
            offered=new TapService.Offer(payload,limit,data->main.post(()->finishExchange(token,data)));
            TapService.pending=offered;
            return;
        }
        reading=true;
        int flags=NfcAdapter.FLAG_READER_NFC_A|NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK|
                NfcAdapter.FLAG_READER_NO_PLATFORM_SOUNDS;
        try {
            nfc.enableReaderMode(this,tag->{
                IsoDep link=IsoDep.get(tag);
                if(link==null || token!=serial || SystemClock.elapsedRealtime()>=limit)return;
                try{
                    link.connect();link.setTimeout(1800);
                    if(!Arrays.equals(link.transceive(Packet.SELECT),Packet.OK))return;
                    if(token!=serial || SystemClock.elapsedRealtime()>=limit)return;
                    String message=Packet.read(link.transceive(Packet.request(payload)),false);
                    main.post(()->finishExchange(token,message));
                }catch(IOException | RuntimeException ignored){
                    // A different tag or a brief loss of contact may be retried before the deadline.
                }finally{try{link.close();}catch(IOException ignored){}}
            },flags,null);
        }catch(RuntimeException ignored){finishExchange(token,null);}
    }
    protected InputStream bundledPage() throws IOException{return getAssets().open("Tap.html");}
    protected boolean supported(){return nfc!=null && getPackageManager().hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION);}
    private void show(){
        root.removeAllViews();
        if(!supported()){notice("Roomtone Tap requires Android NFC and host card emulation on both phones.");return;}
        if(!nfc.isEnabled()){notice("Enable NFC in Android Settings, then return to Roomtone Tap.");return;}
        String source;
        try(InputStream in=bundledPage();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
            byte[] block=new byte[8192];int n;
            while((n=in.read(block))!=-1)buf.write(block,0,n);
            source=new String(buf.toByteArray(),StandardCharsets.UTF_8);
        }catch(IOException e){notice("Missing app page. Reinstall Roomtone Tap.");return;}
        web=new WebView(this){
            @Override public InputConnection onCreateInputConnection(EditorInfo out){
                InputConnection input=super.onCreateInputConnection(out);
                out.imeOptions|=EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI;
                return input;
            }
        };
        web.setSaveEnabled(false);web.setSoundEffectsEnabled(false);web.setHapticFeedbackEnabled(false);
        web.setLongClickable(false);web.setOnLongClickListener(v->true);
        web.setBackgroundColor(0xfff4f6f1);
        WebSettings pref=web.getSettings();pref.setAllowFileAccess(false);pref.setAllowContentAccess(false);
        pref.setBlockNetworkLoads(true);pref.setBlockNetworkImage(true);pref.setCacheMode(WebSettings.LOAD_NO_CACHE);
        pref.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);pref.setDomStorageEnabled(false);
        pref.setGeolocationEnabled(false);pref.setJavaScriptCanOpenWindowsAutomatically(false);
        CookieManager.getInstance().setAcceptCookie(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return true;}
        });
        pref.setJavaScriptEnabled(true);
        web.addJavascriptInterface(new Bridge(),"LocalTap");
        root.addView(web);web.loadDataWithBaseURL("https://roomtone.invalid/",source,"text/html","UTF-8",null);
    }
    @Override protected void onResume(){super.onResume();front=true;show();}
    @Override protected void onPause(){
        front=false;disarm();
        if(web!=null){web.removeJavascriptInterface("LocalTap");root.removeView(web);web.onPause();web.destroy();web=null;}
        super.onPause();
    }
}
