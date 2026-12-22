package roomtone.silent;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Button;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.android.controller.ActivityController;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.time.Duration;
import static org.robolectric.Shadows.shadowOf;
import static org.junit.Assert.*;

/** Hosted Android tests. The transport is intentionally disconnected here. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,manifest=Config.NONE,qualifiers="w390dp-h844dp-normal-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ScreenTest {
    static Field field(Object activity,String key) throws Exception {
        Field f=activity.getClass().getDeclaredField(key);f.setAccessible(true);return f;
    }
    static Object get(Object activity,String key) throws Exception {return field(activity,key).get(activity);}
    static void set(Object activity,String key,Object x) throws Exception {field(activity,key).set(activity,x);}
    static TextView find(View v,String value){
        if(v instanceof TextView && ((TextView)v).getText().toString().equals(value))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int i=0;i<g.getChildCount();i++){
                TextView hit=find(g.getChildAt(i),value);if(hit!=null)return hit;
            }
        }
        return null;
    }
    static void tick(int ms){shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms));}
    static void draw(View v,String label) throws Exception {
        String target=System.getProperty("roomtone.frames");if(target==null)return;
        tick(60);
        int sw=390,sh=800;
        v.measure(View.MeasureSpec.makeMeasureSpec(sw,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(sh,View.MeasureSpec.EXACTLY));
        v.layout(0,0,sw,sh);
        Bitmap b=Bitmap.createBitmap(sw,sh,Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try(FileOutputStream stream=new FileOutputStream(target+"/"+label+".png")){b.compress(Bitmap.CompressFormat.PNG,100,stream);}
    }
    @Test public void confirmationAndAckTimeout() throws Exception {
        ActivityController<Main> ctrl=Robolectric.buildActivity(Main.class).setup();
        Main a=ctrl.get();
        View root=(View)get(a,"root");
        Radio r=new Radio(a);set(a,"radio",r);
        Conversation c=new Conversation("Taylor",123789,false);set(a,"session",c);
        a.connected(r);a.received(r,Wire.Frame.hello("Kai",0,false));
        tick(60001);
        assertNull(get(a,"session"));assertNull(find(root,"Kai"));
        r=new Radio(a);set(a,"radio",r);
        c=new Conversation("Taylor",123789,false);set(a,"session",c);
        a.connected(r);a.received(r,Wire.Frame.hello("Kai",0,false));
        a.received(r,Wire.Frame.empty(Wire.ACCEPT));
        find(root,"Names and digits match").performClick();
        find(root,"Yes").performClick();assertTrue(c.awaiting());
        tick(5001);
        assertNull(get(a,"session"));assertTrue(c.lines.isEmpty());assertNull(c.me);
        ctrl.pause().stop().destroy();
    }
    @Test public void silentSession() throws Exception {
        ActivityController<Main> controller=Robolectric.buildActivity(Main.class).setup();
        Main a=controller.get();
        View root=(View)get(a,"root");
        assertTrue((a.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
        draw(root,"setup");
        assertNotNull(find(root,"Wait"));assertNotNull(find(root,"Join"));
        find(root,"Wait").performClick();assertNotNull(((EditText)get(a,"name")).getError());
        ((EditText)get(a,"name")).setText("Taylor");
        find(root,"Always 45 sec").performClick();assertEquals(true,get(a,"fixed"));
        find(root,"15–45 sec").performClick();assertEquals(false,get(a,"fixed"));
        Radio r=new Radio(a);set(a,"radio",r);
        Conversation c=new Conversation("Taylor",123789,false);set(a,"session",c);
        a.connected(r);a.received(r, Wire.Frame.hello("Kai",0,false));
        draw(root,"confirm");
        assertFalse(c.live());assertNotNull(find(root,"Kai"));
        find(root,"Names and digits match").performClick();
        assertFalse(c.live());assertNotNull(find(root,"Waiting for their confirmation…"));
        a.received(r,Wire.Frame.empty(Wire.ACCEPT));assertTrue(c.live());
        assertTrue((boolean)get(a,"chatVisible"));
        assertNull(find(root,"Names and digits match"));
        assertFalse(find(root,"Send").isEnabled());
        a.received(r,Wire.Frame.chat("Meet you at the east door?"));
        find(root,"Yes").performClick();assertTrue(c.awaiting());
        a.received(r,Wire.Frame.empty(Wire.ACK));assertFalse(c.awaiting());
        EditText draft=(EditText)get(a,"draft");
        draft.setText("I'll be there in two minutes.");
        assertTrue(find(root,"Send").isEnabled());
        find(root,"Send").performClick();assertEquals("",draft.getText().toString());
        a.received(r,Wire.Frame.empty(Wire.ACK));
        assertEquals(3,c.lines.size());
        draw(root,"chat");
        draft.setText("🙂".repeat(129));
        assertFalse(find(root,"Send").isEnabled());
        draft.setText("");
        find(root,"●").performClick();
        assertTrue(c.awaiting());a.received(r,Wire.Frame.empty(Wire.ACK));
        assertEquals("●",c.lines.get(3).text);
        draw(root,"dot");
        tick(15200);assertTrue(c.lines.isEmpty());assertNull(find(root,"Meet you at the east door?"));
        a.received(r,Wire.Frame.chat("Clear on exit"));
        draft.setText("unfinished");
        controller.pause();
        assertNull(find(root,"Clear on exit"));assertEquals("",draft.getText().toString());
        assertNull(c.me);assertNull(c.other);assertNull(get(a,"session"));
        controller.stop().destroy();
    }
}
