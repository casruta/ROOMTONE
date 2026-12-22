package roomtone.silent;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class Main extends Activity implements Radio.Listener {
    private static final int INK=0xff102f31, MUTED=0xff49635f, PAPER=0xfff4f6f1, WHITE=Color.WHITE;
    private static final int MINT=0xffdbf59e, PALE=0xffe2eae4, TEAL=0xff11695b, WARN=0xff923724;
    private static final int MATCH=-1, WRAP=-2;
    private static final int REQUEST_BT=9;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final SecureRandom rng=new SecureRandom();
    private BluetoothAdapter adapter;
    private BluetoothDevice selected;
    private Radio radio;
    private Conversation session;
    private LinearLayout root, content, messages, picker;
    private EditText name, draft;
    private TextView hint,counter,empty;
    private Button phone,auto,longer,send;
    private ScrollView thread;
    private final List<Button> signals=new ArrayList<>();
    private final List<TextView> clocks=new ArrayList<>();
    private boolean fixed, chatVisible;
    private long connectBy;

    @Override public void onCreate(Bundle ignored){
        super.onCreate(null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);
        root=column();
        root.setBackgroundColor(PAPER);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if(Build.VERSION.SDK_INT>=29)
            root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,wi)->{
                android.graphics.Insets in=wi.getInsets(WindowInsets.Type.systemBars()|
                        WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
                v.setPadding(in.left,in.top,in.right,in.bottom);return wi;
            });
        }
        setContentView(root);
        BluetoothManager manager=getSystemService(BluetoothManager.class);
        adapter=manager==null ? null : manager.getAdapter();
        setup("");
    }
    private void hush(View v) {
        v.setSoundEffectsEnabled(false);v.setHapticFeedbackEnabled(false);v.setSaveEnabled(false);
    }
    private int dp(int x) {return Math.round(getResources().getDisplayMetrics().density*x);}
    private static long now(){return SystemClock.elapsedRealtime();}
    private LinearLayout column(){
        LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);hush(l);return l;
    }
    private LinearLayout row(){
        LinearLayout l=column();l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);
        l.setBaselineAligned(false);return l;
    }
    private void add(LinearLayout p,View v,int w,int h,float weight,int top,int left){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(w,h,weight);
        lp.topMargin=dp(top);lp.leftMargin=dp(left);p.addView(v,lp);
    }
    private void put(LinearLayout p,View v,int top){add(p,v,MATCH,WRAP,0,top,0);}
    private void share(LinearLayout p,View v,int gap){add(p,v,0,WRAP,1,0,gap);}
    private GradientDrawable shape(int bg,int radius){
        GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(radius));g.setColor(bg);return g;
    }
    private TextView text(String s,int size,int color,boolean bold){
        TextView t=new TextView(this);hush(t);
        t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setIncludeFontPadding(false);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);t.setLineSpacing(0,1.08f);
        return t;
    }
    private TextView note(String s){return text(s,14,MUTED,false);}
    private TextView label(String s){
        TextView t=text(s.toUpperCase(Locale.ROOT),11,MUTED,true);t.setLetterSpacing(.11f);return t;
    }
    private void tone(Button b,int bg,int fg) {
        b.setTextColor(fg);b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2211695b),shape(bg,15),null));
        b.setPadding(dp(11),dp(11),dp(11),dp(11));
    }
    private Button button(String s,int bg,int fg,View.OnClickListener click){
        Button b=new Button(this);hush(b);b.setAllCaps(false);b.setTextSize(15);b.setText(s);
        b.setStateListAnimator(null);b.setElevation(0);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinimumHeight(dp(48));b.setMinHeight(dp(48));tone(b,bg,fg);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setOnClickListener(click);
        return b;
    }
    private Button solid(String s,View.OnClickListener click){return button(s,INK,WHITE,click);}
    private Button soft(String s,View.OnClickListener click){return button(s,PALE,INK,click);}
    private EditText field(String placeholder,int limit,boolean message){
        EditText e=new EditText(this);hush(e);e.setHint(placeholder);e.setHintTextColor(0xff677d78);
        e.setSingleLine(true);e.setTextSize(17);e.setTextColor(INK);e.setMinHeight(dp(51));
        e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS|
            (message ? InputType.TYPE_TEXT_FLAG_CAP_SENTENCES : InputType.TYPE_TEXT_FLAG_CAP_WORDS));
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|
            (message ? EditorInfo.IME_ACTION_SEND : EditorInfo.IME_ACTION_DONE));
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setLongClickable(false);
        GradientDrawable bg=shape(WHITE,14);bg.setStroke(dp(1),0xffb7cac2);e.setBackground(bg);
        e.setPadding(dp(14),dp(10),dp(14),dp(10));
        return e;
    }
    private void hideKeys(){
        InputMethodManager im=getSystemService(InputMethodManager.class);
        if(im!=null)im.hideSoftInputFromWindow(root.getWindowToken(),0);
    }
    private void wipe(View v){
        if(v instanceof ViewGroup){
            ViewGroup g=(ViewGroup)v;
            for(int j=g.getChildCount()-1;j>=0;j--)wipe(g.getChildAt(j));
        }else if(v instanceof EditText) ((EditText)v).getText().clear();
        else if(v instanceof TextView)((TextView)v).setText("");
    }
    private void resetViews(){
        hideKeys();chatVisible=false;
        wipe(root);root.removeAllViews();clocks.clear();signals.clear();
        name=null;draft=null;hint=null;counter=null;empty=null;phone=null;auto=null;longer=null;send=null;
        thread=null;messages=null;picker=null;content=null;
    }
    private View mark(){
        View v=new View(this){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            protected void onDraw(Canvas c){
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(3));p.setColor(TEAL);
                c.drawCircle(dp(12),dp(16),dp(10),p);c.drawCircle(dp(25),dp(16),dp(10),p);
            }
        };hush(v);return v;
    }
    private void header(boolean ending){
        LinearLayout top=row();top.setPadding(dp(19),dp(10),dp(17),dp(8));
        add(top,mark(),dp(38),dp(32),0,0,0);
        share(top,text("Roomtone",21,INK,true),9);
        if(ending)add(top,soft("End",v->end("Session cleared.")),WRAP,WRAP,0,0,6);
        else add(top,label("Offline"),WRAP,dp(34),0,0,0);
        if(!ending)((TextView)top.getChildAt(2)).setGravity(Gravity.CENTER);
        put(root,top,0);
    }
    private void page(boolean ending){
        resetViews();header(ending);
        ScrollView scroll=new ScrollView(this);hush(scroll);scroll.setFillViewport(true);
        content=column();content.setPadding(dp(21),dp(14),dp(21),dp(22));
        scroll.addView(content,new ScrollView.LayoutParams(MATCH,WRAP));
        add(root,scroll,MATCH,0,1,0,0);
    }
    private void setup(String status){
        page(false);
        put(content,text("Just the two of you",27,INK,true),3);
        put(content,note("Pair both Android phones in Bluetooth settings first. Compare the pairing number in person."),7);
        put(content,label("Your name for this session"),22);
        name=field("Enter your name",48,false);put(content,name,7);
        put(content,label("Their phone"),18);
        phone=soft("Choose a paired phone  ▾",v->pick());put(content,phone,7);
        picker=column();put(content,picker,0);
        put(content,label("Time on screen"),18);
        LinearLayout times=row();
        auto=soft("15–45 sec",v->{fixed=false;showPace();});
        longer=soft("Always 45 sec",v->{fixed=true;showPace();});
        share(times,auto,0);share(times,longer,7);put(content,times,7);showPace();
        put(content,note("Longer text gets more time. If either of you picks 45 seconds, both get 45."),8);
        LinearLayout roles=row();share(roles,solid("Wait",v->start(true)),0);
        share(roles,solid("Join",v->start(false)),8);put(content,roles,22);
        hint=note("");put(content,hint,9);
        inform(status.isEmpty()?"One person taps Wait. When ready, the other taps Join.":status,false);
        put(content,button("Bluetooth settings",Color.TRANSPARENT,TEAL,v->settings()),6);
        put(content,note("No message history. Switching apps ends the session. Anyone looking at your screen can read it."),7);
    }
    private void inform(String s,boolean problem){
        if(hint==null)return;
        hint.setTextColor(problem?WARN:MUTED);hint.setText(s);
        if(problem){hint.post(()->{if(hint!=null)hint.requestRectangleOnScreen(new android.graphics.Rect(0,0,hint.getWidth(),hint.getHeight()));});}
    }
    private void settings(){
        try {startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));}
        catch(RuntimeException ex){inform("Open Bluetooth in Android Settings.",true);}
    }
    private void showPace(){
        tone(auto,fixed?PALE:INK,fixed?INK:WHITE);
        tone(longer,fixed?INK:PALE,fixed?WHITE:INK);
        auto.setSelected(!fixed);longer.setSelected(fixed);
    }
    private boolean permitted(){
        return Build.VERSION.SDK_INT<31 || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED;
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==REQUEST_BT && phone!=null){
            if(permitted())pick();
            else inform("Allow Nearby devices in Android’s app settings to choose a paired phone.",true);
        }
    }
    private String deviceLabel(BluetoothDevice d){
        String s=d.getName();
        if(s==null || s.trim().isEmpty())s="Paired device";
        String addr=d.getAddress();
        return Policy.clean(s)+"   ·   "+addr.substring(Math.max(0,addr.length()-5));
    }
    private void pick(){
        hideKeys();
        if(!permitted()){
            requestPermissions(new String[]{Manifest.permission.BLUETOOTH_CONNECT},REQUEST_BT);return;
        }
        if(picker.getChildCount()>0){picker.removeAllViews();return;}
        try{
            if(adapter==null || !adapter.isEnabled()){inform("Turn on Bluetooth in Settings, then choose a phone.",true);return;}
            ArrayList<BluetoothDevice> devices=new ArrayList<>(adapter.getBondedDevices());
            // Leave unclassified phones available. Exclude known speakers and input accessories.
            devices.removeIf(d->{
                BluetoothClass kind=d.getBluetoothClass();
                if(d.getType()==BluetoothDevice.DEVICE_TYPE_LE)return true;
                if(kind==null)return false;
                int major=kind.getMajorDeviceClass();
                return major==BluetoothClass.Device.Major.AUDIO_VIDEO ||
                    major==BluetoothClass.Device.Major.PERIPHERAL;
            });
            devices.sort(Comparator.comparing(this::deviceLabel));
            if(devices.isEmpty()){inform("Pair the two phones in Bluetooth settings, then return here.",true);return;}
            for(BluetoothDevice d:devices){
                Button b=button(deviceLabel(d),WHITE,INK,v->{
                    selected=d;phone.setText(((Button)v).getText());picker.removeAllViews();
                    inform("One person taps Wait. Then the other taps Join.",false);
                });put(picker,b,4);
            }
        }catch(RuntimeException ex){inform("Check Nearby devices permission and Bluetooth settings.",true);}
    }
    private void start(boolean host){
        String me=Policy.clean(name.getText().toString());
        if(!Policy.nameOK(me)){
            name.setError("Use 1–24 characters, including a letter or number. Maximum 64 UTF-8 bytes.");name.requestFocus();return;
        }
        if(selected==null){inform("Select the other person’s paired phone first.",true);pick();return;}
        try{
            if(!permitted() || adapter==null || !adapter.isEnabled() || selected.getBondState()!=BluetoothDevice.BOND_BONDED){
                inform("Turn on Bluetooth and confirm these two phones are still paired.",true);return;
            }
            String dest=deviceLabel(selected);
            session=new Conversation(me,host?100000+rng.nextInt(900000):0,fixed);
            page(true);
            put(content,label(host?"Waiting for":"Joining"),29);
            put(content,text(dest,24,INK,true),10);
            put(content,note(host?"Ask the other person to choose your phone and tap Join.":"The other person needs to tap Wait first."),13);
            hint=note("Connection closes after one minute.");put(content,hint,18);
            connectBy=now()+60000L;
            radio=new Radio(this);radio.start(adapter,selected,host);
            schedule();
        }catch(RuntimeException ex){end("Check Bluetooth access and try again.");}
    }
    @Override public void connected(Radio r) {
        if(r!=radio || session==null)return;
        r.send(session.hello(now()));
        connectBy=now()+10000L;
        inform("Checking the other phone…",false);schedule();
    }
    private void confirmScreen(){
        page(true);
        put(content,label("Confirm in person"),18);
        put(content,text(session.other,30,INK,true),10);
        put(content,note("You appear as "+session.me+". Check both names and compare these digits on the other screen."),10);
        TextView code=text(String.format(Locale.ROOT,"%03d   %03d",session.code/1000,session.code%1000),34,INK,true);
        code.setGravity(Gravity.CENTER);code.setPadding(0,dp(18),0,dp(18));code.setBackground(shape(MINT,20));
        put(content,code,18);
        put(content,note("Each message clears after "+(session.fixed?"45 seconds.":"15–45 seconds, depending on length.")+" End now if anything differs."),17);
        put(content,note("You can agree what ● means. Tapping it sends just the dot."),12);
        Button ok=solid("Names and digits match",v->{
            try{
                if(radio==null || session==null)return;
                radio.send(session.agree(now()));
                if(session.live())chat();
                else{v.setEnabled(false);v.setAlpha(.55f);inform("Waiting for their confirmation…",false);}
            }catch(IOException ex){end("Confirmation expired. Start again.");}
        });
        put(content,ok,24);
        hint=note("");put(content,hint,9);
    }
    private void chat(){
        resetViews();chatVisible=true;
        LinearLayout top=row();top.setPadding(dp(18),dp(6),dp(14),dp(5));
        add(top,mark(),dp(38),dp(32),0,0,0);
        LinearLayout who=column();
        TextView other=text(session.other,20,INK,true);
        other.setSingleLine(true);other.setEllipsize(android.text.TextUtils.TruncateAt.END);
        put(who,other,0);put(who,note(session.fixed?"Connected  ·  45 sec":"Connected  ·  15–45 sec"),3);
        share(top,who,10);add(top,soft("End",v->end("Session cleared.")),WRAP,WRAP,0,0,5);
        put(root,top,0);
        thread=new ScrollView(this);hush(thread);thread.setFillViewport(true);
        messages=column();messages.setPadding(dp(15),dp(4),dp(15),dp(9));
        thread.addView(messages,new ScrollView.LayoutParams(MATCH,WRAP));
        add(root,thread,MATCH,0,1,0,0);
        LinearLayout actions=column();actions.setPadding(dp(14),dp(4),dp(14),dp(8));
        LinearLayout quick=row();
        for(String s:Policy.SIGNALS){
            boolean dot=s.equals("●");
            Button q=button(s,dot?MINT:PALE,INK,v->transmit(s,false));
            if(dot)q.setTextSize(21);
            q.setContentDescription(dot?"Send shared dot":"Send "+s);
            share(quick,q,signals.isEmpty()?0:6);signals.add(q);
        }
        put(actions,quick,0);
        LinearLayout compose=row();draft=field("Message",600,true);
        draft.setOnEditorActionListener((v,id,event)->{
            if(id==EditorInfo.IME_ACTION_SEND || (event!=null && event.getKeyCode()==KeyEvent.KEYCODE_ENTER)){
                if(event==null || event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0)
                    submit();
                return true;
            }
            return false;
        });
        draft.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){updateActions();}
        });
        share(compose,draft,0);send=solid("Send",v->submit());
        add(compose,send,WRAP,WRAP,0,0,7);
        put(actions,compose,7);
        counter=text("",12,MUTED,false);put(actions,counter,5);
        put(root,actions,0);render(true);schedule();
    }
    private void submit(){if(draft!=null)transmit(Policy.clean(draft.getText().toString()),true);}
    private void transmit(String s,boolean typed){
        if(!chatVisible || session==null || !session.canSend() || !Policy.textOK(s))return;
        try{
            Wire.Frame f=session.send(s,now());radio.send(f);
            if(typed)draft.setText("");
            render(true);schedule();
        }catch(IOException e){end("Could not send. Session cleared.");}
    }
    private void updateActions(){
        if(!chatVisible || session==null || counter==null)return;
        String s=Policy.clean(draft.getText().toString());
        boolean ready=session.canSend(), valid=Policy.textOK(s);
        int n=Policy.bytes(s);
        send.setEnabled(ready && valid);send.setAlpha(send.isEnabled()?1f:.5f);
        for(Button q:signals){q.setEnabled(ready);q.setAlpha(ready?1f:.55f);}
        counter.setTextColor(n>Policy.MAX_TEXT?WARN:MUTED);
        if(n>Policy.MAX_TEXT)counter.setText("Shorten by "+(n-Policy.MAX_TEXT)+" bytes.");
        else if(!ready)counter.setText(session.awaiting()?"Sending…":"Wait for an earlier message to clear.");
        else if(n==0)counter.setText("No history  ·  Leaving clears this session");
        else counter.setText(n+" / 512 bytes  ·  "+Policy.seconds(s,session.fixed)+" sec on screen");
    }
    private void render(boolean bottom){
        if(!chatVisible)return;
        wipe(messages);messages.removeAllViews();clocks.clear();
        if(session.lines.isEmpty()){
            messages.setGravity(Gravity.CENTER);
            empty=text("You and "+session.other+"\n\nTap a reply or type below.\n● sends your shared signal.",16,MUTED,false);
            empty.setGravity(Gravity.CENTER);put(messages,empty,0);
        }else{
            messages.setGravity(Gravity.BOTTOM);
            for(Conversation.Line line:session.lines){
                LinearLayout wrap=column();
                wrap.setGravity(line.mine?Gravity.END:Gravity.START);
                wrap.setPadding(line.mine?dp(27):0,0,line.mine?0:dp(27),0);
                LinearLayout bubble=column();
                bubble.setBackground(shape(line.mine?INK:WHITE,17));
                bubble.setPadding(dp(14),dp(10),dp(14),dp(10));
                boolean dot=line.text.equals("●");
                TextView body=text(line.text,dot?28:17,dot?(line.mine?MINT:TEAL):(line.mine?WHITE:INK),false);
                if(dot)body.setContentDescription("Shared dot");
                add(bubble,body,WRAP,WRAP,0,0,0);
                TextView clock=text("",12,line.mine?MINT:MUTED,true);
                add(bubble,clock,WRAP,WRAP,0,5,0);
                clocks.add(clock);
                add(wrap,bubble,WRAP,WRAP,0,0,0);
                put(messages,wrap,8);
            }
            refreshClocks(now());
        }
        updateActions();
        if(bottom){
            final ScrollView sv=thread;
            sv.post(()->{if(thread==sv && chatVisible)sv.scrollTo(0,messages.getHeight());});
        }
    }
    private void refreshClocks(long time){
        for(int j=0;j<clocks.size();j++){
            Conversation.Line l=session.lines.get(j);
            String nameText=l.mine?(l.pending?"Sending":"You"):session.other;
            String next=nameText+"  ·  "+l.left(time)+"s";
            if(!next.contentEquals(clocks.get(j).getText()))clocks.get(j).setText(next);
        }
    }
    @Override public void received(Radio r,Wire.Frame f){
        if(radio!=r || session==null)return;
        try{
            long time=now();
            Wire.Frame receipt=session.receive(f,time);
            if(f.kind==Wire.HELLO){confirmScreen();schedule();return;}
            if(session.live()){
                if(!chatVisible)chat();
                else if(f.kind==Wire.ACK && clocks.size()==session.lines.size()){
                    refreshClocks(time);updateActions();
                }else render(true);
                if(receipt!=null)r.send(receipt);
                schedule();
            }
        }catch(IOException e){end("Session closed. Check that both phones use the same version.");}
    }
    @Override public void failed(Radio r){
        if(radio==r)end(chatVisible?"Connection ended. Session cleared.":"Connection closed. Use Wait on one phone first, then Join on the other.");
    }
    private void schedule(){
        ui.removeCallbacks(tick);
        if(session==null)return;
        long t=now();
        long due=session.other==null ? connectBy : session.nextWake(t);
        if(due!=Long.MAX_VALUE)ui.postDelayed(tick,Math.max(0,due-t));
    }
    private final Runnable tick=new Runnable(){
        @Override public void run(){
            if(session==null)return;
            long t=now();
            if((session.other==null && t>=connectBy) || session.timedOut(t)){
                end("Connection timed out. Session cleared.");return;
            }
            if(chatVisible){
                if(session.expire(t))render(false);else refreshClocks(t);
            }
            schedule();
        }
    };
    private void clearSession(){
        ui.removeCallbacks(tick);
        chatVisible=false;
        if(radio!=null){radio.close();radio=null;}
        if(session!=null){session.close();session=null;}
        selected=null;fixed=false;connectBy=0;
        resetViews();
    }
    private void end(String result){
        clearSession();setup(result);
    }
    @Override public void onPause(){
        if(session!=null)end("Session cleared when you left.");
        super.onPause();
    }
    @Override protected void onDestroy(){
        clearSession();super.onDestroy();
    }
    @Override public void onBackPressed(){
        if(session!=null)end("Session cleared.");else super.onBackPressed();
    }
    @Override public boolean dispatchKeyEvent(KeyEvent event){
        if(chatVisible && event.isCtrlPressed() && event.getKeyCode()>=KeyEvent.KEYCODE_1 &&
                event.getKeyCode()<=KeyEvent.KEYCODE_4){
            if(event.getAction()==KeyEvent.ACTION_DOWN && event.getRepeatCount()==0)
                transmit(Policy.SIGNALS[event.getKeyCode()-KeyEvent.KEYCODE_1],false);
            return true;
        }
        return super.dispatchKeyEvent(event);
    }
}
