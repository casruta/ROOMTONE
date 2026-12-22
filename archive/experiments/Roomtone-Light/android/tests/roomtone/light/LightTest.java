package roomtone.light;
import android.Manifest;
import android.net.Uri;
import android.view.WindowManager;
import android.webkit.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowWebView;
import java.io.*;
import java.lang.reflect.Field;
import java.util.zip.ZipFile;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},manifest=Config.NONE)
public class LightTest {
    public static class App extends Light {
        @Override protected InputStream bundledPage() throws IOException{
            try(ZipFile z=new ZipFile("out/Roomtone-Light.apk")){
                return new ByteArrayInputStream(z.getInputStream(z.getEntry("assets/Roomtone-Light.html")).readAllBytes());
            }
        }
    }
    static class Request extends PermissionRequest {
        final String origin;final String[] resources;boolean granted,denied;
        Request(String origin,String...resources){this.origin=origin;this.resources=resources;}
        @Override public Uri getOrigin(){return Uri.parse(origin);}
        @Override public String[] getResources(){return resources;}
        @Override public void grant(String[] resources){granted=true;}
        @Override public void deny(){denied=true;}
    }
    static WebView web(App app)throws Exception{
        Field f=Light.class.getDeclaredField("web");f.setAccessible(true);return (WebView)f.get(app);
    }
    @Test public void cameraAndContainment() throws Exception{
        ActivityController<App> c=Robolectric.buildActivity(App.class).setup();
        App app=c.get();assertNull(web(app));
        shadowOf(app.getApplication()).grantPermissions(Manifest.permission.CAMERA);
        app.onRequestPermissionsResult(1,new String[]{Manifest.permission.CAMERA},new int[]{0});
        WebView w=web(app);assertNotNull(w);
        ShadowWebView sw=shadowOf(w);
        assertTrue((app.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        assertTrue(sw.getLastLoadDataWithBaseURL().data.contains("Connect by sight"));
        String origin=sw.getLastLoadDataWithBaseURL().baseUrl;
        assertEquals("https://roomtone.invalid/",origin);
        assertTrue(w.getSettings().getBlockNetworkLoads());
        assertFalse(w.getSettings().getAllowFileAccess());
        assertFalse(w.getSettings().getDomStorageEnabled());
        WebChromeClient client=sw.getWebChromeClient();
        Request video=new Request(origin,PermissionRequest.RESOURCE_VIDEO_CAPTURE);
        client.onPermissionRequest(video);assertTrue(video.granted);
        Request audio=new Request(origin,PermissionRequest.RESOURCE_AUDIO_CAPTURE);
        client.onPermissionRequest(audio);assertTrue(audio.denied);
        Request unrelated=new Request("https://other.invalid/",PermissionRequest.RESOURCE_VIDEO_CAPTURE);
        client.onPermissionRequest(unrelated);assertTrue(unrelated.denied);
        c.pause();assertTrue(sw.wasDestroyCalled());assertNull(web(app));
        c.stop().destroy();
    }
}
