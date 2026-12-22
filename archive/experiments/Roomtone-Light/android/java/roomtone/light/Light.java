package roomtone.light;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.provider.Settings;
import android.os.Bundle;
import android.os.Build;
import android.view.View;
import android.view.Gravity;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.EditorInfo;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** Only the bundled page is loaded. No Internet permission, external navigation or native JS bridge. */
public class Light extends Activity {
    // Local HTML is assigned a secure, reserved origin for Web Crypto and getUserMedia.
    // No requests to the hostname are made.
    private static final String BASE="https://roomtone.invalid/";
    private FrameLayout root;
    private WebView web;
    private boolean front;
    private boolean denied;

    @Override protected void onCreate(Bundle saved){
        super.onCreate(null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);
        root=new FrameLayout(this);
        root.setBackgroundColor(0xfff4f6f1);root.setSaveEnabled(false);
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
        setContentView(root);
    }
    private boolean authorized(){
        return checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED;
    }
    private int dp(int x){return Math.round(getResources().getDisplayMetrics().density*x);}
    private TextView text(String s,int size,boolean emphasis){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(size);
        t.setPadding(0,0,0,dp(14));t.setTextColor(emphasis?0xff102f31:0xff48655f);
        if(emphasis)t.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        return t;
    }
    private void gate(){
        root.removeAllViews();
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(24),dp(30),dp(24),dp(30));box.setGravity(Gravity.CENTER_VERTICAL);
        box.addView(text("ROOMTONE LIGHT",13,true));
        box.addView(text("A camera, two screens",27,true));
        box.addView(text("Each person scans a steady code on the other phone. This app uses the camera only when you start a scan. It saves no photo.",17,false));
        box.addView(text("No Bluetooth, Wi-Fi or mobile service is required. Keep both screens open. Leaving ends the session.",16,false));
        Button b=new Button(this);b.setText(denied?"Open camera permission settings":"Allow camera access");
        b.setAllCaps(false);b.setBackgroundColor(0xff102f31);b.setTextColor(0xffffffff);
        b.setSoundEffectsEnabled(false);b.setHapticFeedbackEnabled(false);
        b.setOnClickListener(v->{
            if(denied)startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));
            else requestPermissions(new String[]{Manifest.permission.CAMERA},1);
        });
        box.addView(b,new LinearLayout.LayoutParams(-1,-2));
        scroll.addView(box,new ScrollView.LayoutParams(-1,-2));root.addView(scroll);
    }
    @Override public void onRequestPermissionsResult(int id,String[] p,int[] results){
        super.onRequestPermissionsResult(id,p,results);
        if(id==1){denied=!authorized();if(front)show();}
    }
    protected InputStream bundledPage() throws IOException {return getAssets().open("Roomtone-Light.html");}
    private void show(){
        if(!authorized()){discard();gate();return;}
        if(web!=null)return;
        root.removeAllViews();
        String source;
        try(InputStream in=bundledPage();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
            byte[] block=new byte[8192];int n;
            while((n=in.read(block))!=-1)buf.write(block,0,n);
            source=new String(buf.toByteArray(),StandardCharsets.UTF_8);
        }catch(IOException e){root.addView(text("Missing app page. Reinstall Roomtone Light.",17,true));return;}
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
        pref.setMediaPlaybackRequiresUserGesture(false);
        CookieManager.getInstance().setAcceptCookie(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
            @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return true;}
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest req){
                Uri from=req.getOrigin();
                String[] resources=req.getResources();
                boolean origin=from!=null && "https".equals(from.getScheme()) &&
                        "roomtone.invalid".equals(from.getHost()) && (from.getPort()==-1 || from.getPort()==443);
                if(front && authorized() && origin && resources.length==1 &&
                        PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resources[0]))
                    req.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                else req.deny();
            }
        });
        pref.setJavaScriptEnabled(true);
        root.addView(web);
        web.loadDataWithBaseURL(BASE,source,"text/html","UTF-8",null);
    }
    private void discard(){
        if(web==null)return;
        WebView old=web;web=null;
        old.stopLoading();root.removeView(old);old.onPause();old.destroy();
    }
    @Override protected void onResume(){super.onResume();front=true;show();}
    @Override protected void onPause(){front=false;discard();super.onPause();}
    @Override protected void onDestroy(){discard();super.onDestroy();}
}
