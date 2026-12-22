package roomtone.tap;

import android.content.pm.PackageManager;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.IsoDep;
import android.os.Looper;
import android.os.SystemClock;
import android.webkit.WebView;
import java.io.*;
import java.lang.reflect.Field;
import java.time.Duration;
import java.util.zip.ZipFile;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.*;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,35},manifest=Config.NONE,shadows=TapTest.CardLink.class)
public class TapTest {
    @Implements(IsoDep.class)
    public static class CardLink extends ShadowIsoDep {
        static TapService service;
        @Implementation protected static IsoDep get(Tag tag){return ShadowIsoDep.newInstance();}
        @Override @Implementation protected byte[] transceive(byte[] bytes){
            return service.processCommandApdu(bytes,null);
        }
    }
    public static class App extends Tap {
        @Override protected InputStream bundledPage() throws IOException {
            try(ZipFile z=new ZipFile("out/Roomtone-Tap.apk")){
                return new ByteArrayInputStream(z.getInputStream(z.getEntry("assets/Tap.html")).readAllBytes());
            }
        }
    }
    static WebView page(App a)throws Exception{
        Field f=Tap.class.getDeclaredField("web");f.setAccessible(true);return (WebView)f.get(a);
    }
    static void tick(int ms){shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    static Tap.Bridge ui(WebView view){
        return (Tap.Bridge)shadowOf(view).getJavascriptInterface("LocalTap");
    }
    @Test public void exchange()throws Exception{
        android.app.Application application=RuntimeEnvironment.getApplication();
        ShadowPackageManager pm=shadowOf(application.getPackageManager());
        pm.setSystemFeature(PackageManager.FEATURE_NFC,true);
        pm.setSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION,true);
        ShadowNfcAdapter.setNfcHardwareExists(true);
        NfcAdapter adapter=NfcAdapter.getDefaultAdapter(application);
        shadowOf(adapter).setEnabled(true);
        ActivityController<App> a=Robolectric.buildActivity(App.class).setup(),b=Robolectric.buildActivity(App.class).setup();
        TapService service=Robolectric.buildService(TapService.class).create().get();
        CardLink.service=service;
        try{
            WebView wa=page(a.get()),wb=page(b.get());
            assertNotNull(wa);assertNotNull(wb);
            assertTrue(wa.getSettings().getBlockNetworkLoads());
            assertTrue(shadowOf(wa).getLastLoadDataWithBaseURL().data.contains("Two phones, one touch"));
            assertArrayEquals(Packet.REJECT,service.processCommandApdu(Packet.SELECT,null));
            Tap.Bridge aa=ui(wa),bb=ui(wb);
            aa.begin(true,"N1.Hold",10);tick(0);
            assertArrayEquals(Packet.REJECT,service.processCommandApdu(Packet.request("N1.Read"),null));
            assertArrayEquals(Packet.OK,service.processCommandApdu(Packet.SELECT,null));
            service.onDeactivated(0);assertArrayEquals(Packet.REJECT,service.processCommandApdu(Packet.request("N1.Read"),null));
            bb.begin(false,"N1.Read",10);tick(0);
            assertTrue(shadowOf(adapter).isInReaderMode());
            shadowOf(adapter).dispatchTagDiscovered(ShadowNfcAdapter.createMockTag());tick(0);
            assertEquals("window.receiveTap(\"N1.Read\")",shadowOf(wa).getLastEvaluatedJavascript());
            assertEquals("window.receiveTap(\"N1.Hold\")",shadowOf(wb).getLastEvaluatedJavascript());
            assertNull(TapService.pending);assertFalse(shadowOf(adapter).isInReaderMode());
            aa.begin(true,"M1."+"a".repeat(200),20);
            bb.begin(false,"M1.reply",20);tick(0);
            shadowOf(adapter).dispatchTagDiscovered(ShadowNfcAdapter.createMockTag());tick(0);
            assertTrue(shadowOf(wb).getLastEvaluatedJavascript().contains("a".repeat(200)));
            assertTrue(shadowOf(wa).getLastEvaluatedJavascript().contains("M1.reply"));
            aa.begin(true,"M1.test",1);tick(1001);assertNull(TapService.pending);
            assertEquals("window.receiveTap(null)",shadowOf(wa).getLastEvaluatedJavascript());
            bb.begin(false,"M1.test",2);tick(0);bb.cancel();tick(0);
            assertFalse(shadowOf(adapter).isInReaderMode());
            aa.begin(true,"M1.test",10);tick(0);assertNotNull(TapService.pending);
            a.pause();assertNull(TapService.pending);assertNull(page(a.get()));
            assertArrayEquals(Packet.REJECT,service.processCommandApdu(Packet.SELECT,null));
            assertFalse(Packet.valid(""));assertFalse(Packet.valid("M1."+"x".repeat(204)));
        }finally{
            if(page(a.get())!=null)a.pause();
            a.stop().destroy();b.pause().stop().destroy();service.onDestroy();
        }
    }
}
