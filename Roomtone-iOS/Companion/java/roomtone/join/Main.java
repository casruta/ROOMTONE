package roomtone.join;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.*;
import android.text.InputFilter;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;

public final class Main extends Activity implements JoinLink.Owner {
    private static final int PAPER=0xfff4f6f1, INK=0xff102f31, SUB=0xff46615e, MINT=0xffbdf2df,
        SOFT=0xffe1ebe5, WHITE=Color.WHITE, TEAL=0xff126855;
    private static final String[] PERMISSIONS={Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT};
    private final Handler ui=new Handler(Looper.getMainLooper());
    private BluetoothAdapter adapter;
    private TextView phoneInfo;
    private Button capabilities;
    private boolean checkReturn;
    private LinearLayout root,body,thread;
    private TextView empty;
    private Button tapSwitch;
    private boolean taps=true;
    private TextView note,heading,state,digits,hint,ttl,limit;
    private EditText name,other,code,draft;
    private Button start,match,send,finish,sizeAlert;
    private boolean oversizedEdit;
    private Button checkDelivery,sendOK,resetCount;
    private LinearLayout deliveryPanel;
    private TextView counts;
    private Button[] quick;
    private JoinLink radio;
    private Exchange exchange;
    private String me,partner;
    private boolean front,permissionReturn,requesting,chat;
    private long nextStateCheck;
    private static long now(){return SystemClock.elapsedRealtime();}
    @Override public void onCreate(Bundle b){
        super.onCreate(null);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false);
        root=column();root.setBackgroundColor(PAPER);
        root.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        root.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((v,wi)->{
            android.graphics.Insets in=wi.getInsets(WindowInsets.Type.systemBars()|
                WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());
            v.setPadding(in.left,in.top,in.right,in.bottom);return wi;
        });
        setContentView(root);
        BluetoothManager manager=getSystemService(BluetoothManager.class);
        adapter=manager==null?null:manager.getAdapter();
        setup("");
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private void quiet(View v){v.setSaveEnabled(false);v.setSoundEffectsEnabled(false);v.setHapticFeedbackEnabled(false);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);quiet(l);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout row(){LinearLayout l=column();l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);l.setBaselineAligned(false);return l;}
    private GradientDrawable bg(int color){GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(15));g.setColor(color);return g;}
    private void add(LinearLayout p,View v,int width,float weight,int top,int left){
        LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(width,-2,weight);
        l.topMargin=dp(top);l.leftMargin=dp(left);p.addView(v,l);
    }
    private void put(View v,int top){add(body,v,-1,0,top,0);}
    private TextView text(String s,int sp,int color,boolean bold){
        TextView t=new TextView(this);quiet(t);t.setText(s);t.setTextSize(sp);t.setTextColor(color);
        t.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
        t.setIncludeFontPadding(false);t.setLineSpacing(0,1.05f);return t;
    }
    private TextView caption(String s){return text(s,14,SUB,false);}
    private TextView label(String s){TextView t=text(s.toUpperCase(Locale.ROOT),11,SUB,true);t.setLetterSpacing(.09f);return t;}
    private void style(Button b,int fill){b.setBackground(bg(fill));b.setTextColor(fill==INK?WHITE:INK);b.setPadding(dp(11),dp(11),dp(11),dp(11));}
    private void enable(View v,boolean enabled){v.setEnabled(enabled);v.setAlpha(enabled?1f:.44f);}
    private Button button(String s,int fill,View.OnClickListener fn){
        Button b=new Button(this);quiet(b);b.setText(s);b.setTextSize(15);b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setStateListAnimator(null);b.setTypeface(Typeface.create("sans-serif-medium",0));
        style(b,fill);b.setOnClickListener(fn);return b;
    }
    private EditText input(String hint,int max,int type){
        EditText e=new EditText(this);quiet(e);e.setSingleLine(true);e.setInputType(type);
        e.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_ACTION_DONE);
        e.setTextSize(17);e.setTextColor(INK);e.setHintTextColor(SUB);e.setHint(hint);
        e.setContentDescription(hint);e.setLongClickable(false);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});
        GradientDrawable g=bg(WHITE);g.setStroke(dp(1),0xffb4cac0);
        e.setBackground(g);e.setPadding(dp(14),dp(11),dp(14),dp(11));e.setMinHeight(dp(50));return e;
    }
    private void hideKeyboard(){
        InputMethodManager keyboard=getSystemService(InputMethodManager.class);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(root.getWindowToken(),0);
    }
    private void clean(){
        if(root==null)return;
        hideKeyboard();
        for(TextView t:new TextView[]{name,other,code,draft,note,heading,state,digits,hint,ttl,limit})
            if(t!=null)t.setText("");
        if(thread!=null){
            while(thread.getChildCount()>0)discardFirst();
            thread=null;
        }
        tapSwitch=null;empty=null;
        phoneInfo=null;capabilities=null;
        deliveryPanel=null;checkDelivery=sendOK=resetCount=null;counts=null;
        root.removeAllViews();body=null;name=other=code=draft=null;
        note=heading=state=digits=hint=ttl=limit=null;
        start=match=send=finish=sizeAlert=null;quick=null;oversizedEdit=false;
    }
    private void page(boolean active){
        clean();
        LinearLayout head=row();head.setPadding(dp(18),dp(12),dp(16),dp(9));
        add(head,text("Roomtone Join",21,INK,true),0,1,0,0);
        if(active){
            finish=button("End",SOFT,v->end("Session cleared."));
            add(head,finish,-2,0,0,6);
        }else {
            capabilities=button("Check phone",SOFT,v->checkPhone());
            capabilities.setTextSize(14);add(head,capabilities,-2,0,0,6);
        }
        add(root,head,-1,0,0,0);
        ScrollView sc=new ScrollView(this);quiet(sc);body=column();body.setPadding(dp(18),dp(12),dp(18),dp(24));
        sc.addView(body,new ScrollView.LayoutParams(-1,-2));root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void setup(String why){
        page(false);
        phoneInfo=caption("");phoneInfo.setBackground(bg(WHITE));phoneInfo.setPadding(dp(13),dp(12),dp(13),dp(12));
        phoneInfo.setVisibility(View.GONE);put(phoneInfo,0);
        put(text("Join an iPhone",26,INK,true),5);
        put(caption("On the iPhone, open Roomtone, choose Notes and select Host. Swap the two names here and enter the same six digits."),8);
        int t=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        put(label("Your name"),19);name=input("Your name",24,t);put(name,6);
        put(label("Partner’s name"),14);other=input("Partner’s name",24,t);put(other,6);
        put(label("Shared room code"),14);code=input("Six matching digits",6,InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        put(code,6);
        start=button("Join a room",INK,v->begin());put(start,18);
        note=caption(why.isEmpty()?"Turn on Bluetooth and keep both apps open. Compare the new number in person before confirming.":why);put(note,10);
        put(caption("The host picks 15 or 35 seconds per message. Check the timer before you confirm."),15);
        put(caption("The room closes after five minutes or when you leave. No saved chat history."),9);
    }
    private void checkPhone(){
        if(phoneInfo==null||!front||requesting)return;
        if(phoneInfo.getVisibility()==View.VISIBLE){
            phoneInfo.setVisibility(View.GONE);capabilities.setText("Check phone");return;
        }
        if(!granted()){requesting=true;requestPermissions(PERMISSIONS,10);return;}
        String report;
        try{
            if(adapter==null||!adapter.isEnabled())report="Turn on Bluetooth before checking this phone.";
            else{
                report=adapter.getBluetoothLeScanner()!=null
                    ? "Bluetooth is on. You can look for an iPhone hosting a room."
                    : "Bluetooth scanning unavailable. Turn Bluetooth on again.";
            }
        }catch(RuntimeException problem){report="Android could not report Bluetooth support.";}
        phoneInfo.setText(report);phoneInfo.setVisibility(View.VISIBLE);capabilities.setText("Hide check");
    }
    private boolean granted(){
        for(String p:PERMISSIONS)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)return false;
        return true;
    }
    private void begin(){
        if(radio!=null||name==null||!front||requesting)return;
        String mine=Protocol.clean(name.getText().toString()),peer=Protocol.clean(other.getText().toString());
        String key=code.getText().toString();
        if(!Protocol.named(mine)||!Protocol.named(peer)||mine.equalsIgnoreCase(peer)){
            note.setText("Enter two different names, each with a letter or number.");return;
        }
        if(!key.matches("[0-9]{6}")){note.setText("Enter the same six digits on both phones.");return;}
        if(!granted()){requesting=true;requestPermissions(PERMISSIONS,9);return;}
        try{
            if(adapter==null||!adapter.isEnabled()){note.setText("Turn on Bluetooth first.");return;}
            me=mine;partner=peer;
            exchange=new Exchange(key,mine,peer,now(),Protocol.LONG);
            radio=new JoinLink(this,adapter,exchange.theirs,this);
            if(!radio.listen()){end("Bluetooth scanning is unavailable.");return;}
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            meeting();ui.post(tick);
        }catch(GeneralSecurityException|RuntimeException ex){end("Could not start a session. Check Bluetooth and Nearby devices permission.");}
    }
    @Override public void onRequestPermissionsResult(int id,String[] p,int[] result){
        super.onRequestPermissionsResult(id,p,result);
        if(id==10&&phoneInfo!=null){
            requesting=false;
            if(granted()){if(front)checkPhone();else checkReturn=true;}
            else{
                phoneInfo.setText("Allow Nearby devices to read Bluetooth capabilities. This check sends no announcements.");
                phoneInfo.setVisibility(View.VISIBLE);capabilities.setText("Hide check");
            }
            return;
        }
        if(id==9&&note!=null){
            requesting=false;
            if(granted()){if(front)begin();else permissionReturn=true;}
            else note.setText("Allow Nearby devices in Android Settings to try again.");
        }
    }
    private void meeting(){
        page(true);
        heading=label(me+"   /   "+partner);put(heading,12);
        state=text("Looking for "+partner,26,INK,true);put(state,14);
        hint=caption("Keep both apps open. Check that the iPhone is hosting and both names and the room code agree.");put(hint,11);
        LinearLayout panel=column();panel.setBackground(bg(WHITE));panel.setPadding(dp(18),dp(22),dp(18),dp(22));
        TextView l=label("Compare on both screens");l.setGravity(Gravity.CENTER);add(panel,l,-1,0,0,0);
        digits=text("— — —   — — —",33,TEAL,true);digits.setGravity(Gravity.CENTER);
        digits.setLetterSpacing(.06f);add(panel,digits,-1,0,14,0);put(panel,23);
        match=button("The numbers match",INK,v->confirm());enable(match,false);put(match,20);
        put(button("Different or unsure · End",SOFT,v->end("Numbers not confirmed. Pick a new room code and try again.")),9);
        put(caption("This number comes from both phones’ temporary keys. Check it together in person. The room code alone cannot verify your partner."),20);
        ttl=label("");put(ttl,18);
    }
    private void confirm(){
        if(exchange==null||exchange.digits()==null||exchange.localOK())return;
        try{exchange.confirm(now());render();}
        catch(GeneralSecurityException|RuntimeException ex){end("Could not confirm this session. Please start again.");}
    }
    private void discardFirst(){
        LinearLayout bubble=(LinearLayout)thread.getChildAt(0);
        for(int i=0;i<bubble.getChildCount();i++)((TextView)bubble.getChildAt(i)).setText("");
        bubble.setTag(null);thread.removeViewAt(0);
    }
    private void showMessages(long time){
        // Reconcile only arrivals and expirations. Countdown refreshes never signal a new text.
        while(thread.getChildCount()>0&&(exchange.messages.isEmpty()||
              thread.getChildAt(0).getTag()!=exchange.messages.get(0)))discardFirst();
        empty.setVisibility(exchange.messages.isEmpty()?View.VISIBLE:View.GONE);
        boolean added=false;
        for(int i=0;i<exchange.messages.size();i++){
            Exchange.Message message=exchange.messages.get(i);
            if(i==thread.getChildCount()){
                LinearLayout bubble=column();bubble.setTag(message);
                bubble.setPadding(dp(14),dp(11),dp(14),dp(11));
                bubble.setBackground(bg(message.mine?MINT:WHITE));
                add(bubble,label(message.mine?"You":partner),-1,0,0,0);
                TextView line=text(message.text,18,INK,true);
                line.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
                add(bubble,line,-1,0,6,0);add(bubble,caption(""),-1,0,6,0);
                LinearLayout.LayoutParams box=new LinearLayout.LayoutParams(-2,-2);
                box.gravity=message.mine?Gravity.END:Gravity.START;
                box.topMargin=dp(8);
                if(message.mine)box.setMarginStart(dp(24));else box.setMarginEnd(dp(24));
                thread.addView(bubble,box);added=true;
            }
            LinearLayout bubble=(LinearLayout)thread.getChildAt(i);
            String status=!message.mine?(time-message.created<2000?"New":"Received"):
                message.status==Exchange.WAITING?"Awaiting receipt":message.status==Exchange.DELIVERED?
                "Received by phone":"No receipt · delivery unknown";
            change((TextView)bubble.getChildAt(2),status+"  ·  "+lifespan(message.until,time));
        }
        if(added){
            LinearLayout visible=thread;
            visible.post(()->{
                if(thread!=visible||visible.getChildCount()==0)return;
                View last=visible.getChildAt(visible.getChildCount()-1);
                last.requestRectangleOnScreen(new android.graphics.Rect(0,0,last.getWidth(),last.getHeight()+dp(74)),true);
            });
        }
    }
    private void conversation(){
        page(true);chat=true;
        LinearLayout top=row();
        heading=label("Bluetooth · "+exchange.seconds+" s per text");
        tapSwitch=button("Taps on",SOFT,v->{
            taps=!taps;tapSwitch.setText(taps?"Taps on":"Taps off");
        });
        add(top,heading,0,1,0,0);add(top,tapSwitch,-2,0,0,8);put(top,0);
        empty=caption("Just the two of you. Each message disappears after "+exchange.seconds+" seconds.");
        empty.setBackground(bg(WHITE));empty.setPadding(dp(14),dp(18),dp(14),dp(18));put(empty,10);
        thread=column();put(thread,0);
        put(label("New message"),16);
        draft=input("Write a short note",Protocol.LIMIT,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        // Replace the character filter. An oversized paste is rejected as a unit.
        draft.setFilters(new InputFilter[]{this::checkDraft});
        draft.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_ACTION_SEND);
        draft.setOnEditorActionListener((v,id,event)->{if(id==EditorInfo.IME_ACTION_SEND){transmit(draft.getText().toString());return true;}return false;});
        put(draft,7);
        sizeAlert=button("Edit exceeds "+Protocol.LIMIT+" bytes. Tap to keep the current draft.",SOFT,
            v->{oversizedEdit=false;updateButtons();});
        sizeAlert.setVisibility(View.GONE);put(sizeAlert,8);
        LinearLayout controls=row();
        limit=caption("0 / "+Protocol.LIMIT+" bytes");
        send=button("Send",INK,v->transmit(draft.getText().toString()));
        add(controls,limit,0,1,0,0);add(controls,send,0,1,0,8);put(controls,8);
        LinearLayout row=row();String[] words={"Here","Yes","No","Wait"};quick=new Button[words.length];
        for(int i=0;i<words.length;i++){
            String w=words[i];quick[i]=button(w,SOFT,v->transmit(w));
            quick[i].setPadding(dp(4),dp(10),dp(4),dp(10));add(row,quick[i],0,1,0,i==0?0:6);
        }
        put(row,10);
        hint=caption("Tap a word to send it. A receipt confirms arrival on the other phone.");put(hint,14);
        ttl=label("");put(ttl,15);
        checkDelivery=button("Delivery check",SOFT,v->{
            hideKeyboard();
            deliveryPanel.setVisibility(deliveryPanel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);
            if(deliveryPanel.getVisibility()==View.VISIBLE)deliveryPanel.post(()->{
                if(deliveryPanel!=null&&deliveryPanel.getVisibility()==View.VISIBLE)
                    deliveryPanel.requestRectangleOnScreen(new android.graphics.Rect(0,0,deliveryPanel.getWidth(),deliveryPanel.getHeight()));
            });
        });
        put(checkDelivery,14);
        deliveryPanel=column();deliveryPanel.setVisibility(View.GONE);
        counts=caption("");add(deliveryPanel,counts,-1,0,12,0);
        add(deliveryPanel,caption("Reset at each distance. Tap Send OK five times, waiting for each receipt. Every note counts. Swap directions to test the return path."),-1,0,9,0);
        LinearLayout buttons=row();
        sendOK=button("Send OK",INK,v->transmit("OK"));
        resetCount=button("Reset",SOFT,v->{if(exchange!=null){exchange.resetCheck();updateButtons();}});
        add(buttons,sendOK,0,1,0,0);add(buttons,resetCount,0,1,0,8);
        add(deliveryPanel,buttons,-1,0,10,0);put(deliveryPanel,0);
        draft.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable e){updateButtons();}
        });
    }
    private CharSequence checkDraft(CharSequence source,int start,int end,Spanned dest,int from,int to){
        int units=dest.length()-(to-from)+(end-start);
        boolean large=units>Protocol.LIMIT;
        if(!large){
            String candidate=dest.subSequence(0,from).toString()+source.subSequence(start,end)
                +dest.subSequence(to,dest.length());
            large=candidate.getBytes(StandardCharsets.UTF_8).length>Protocol.LIMIT;
        }
        oversizedEdit=large;
        if(large){
            updateButtons();
            return dest.subSequence(from,to);
        }
        return null;
    }
    private void updateButtons(){
        if(draft==null||exchange==null||!chat||send==null||quick==null||sizeAlert==null)return;
        sizeAlert.setVisibility(oversizedEdit?View.VISIBLE:View.GONE);
        String s=draft.getText().toString();int n=s.getBytes(StandardCharsets.UTF_8).length;
        boolean ready=!oversizedEdit&&exchange.status!=Exchange.WAITING&&exchange.ends-now()>=exchange.lifetime();
        String count=n+" / "+Protocol.LIMIT+" bytes";
        change(limit,count);limit.setTextColor(n>=Protocol.LIMIT?0xff992f15:SUB);
        boolean can=ready&&Protocol.validText(s);
        if(send.isEnabled()!=can)enable(send,can);
        if(checkDelivery!=null){
            change(checkDelivery,"Delivery check  ·  "+exchange.confirmedCount+"/"+exchange.sentCount+" confirmed");
            change(counts,exchange.receivedCount+" received here"+(exchange.delay<0?"":"  ·  Last receipt after "+exchange.delay+" ms"));
            enable(sendOK,ready&&s.isEmpty());
            enable(resetCount,exchange.status!=Exchange.WAITING);
        }
        for(Button b:quick)if(b.isEnabled()!=(ready&&s.isEmpty()))enable(b,ready&&s.isEmpty());
    }
    private void transmit(String s){
        if(oversizedEdit||exchange==null||!exchange.ready())return;
        try{
            if(!exchange.send(s.trim(),now())){
                hint.setText("Check the length and time left, or wait for the previous receipt.");return;
            }
            draft.setText("");hideKeyboard();hint.setText("Delivery is unconfirmed until a receipt arrives.");
            render();
        }catch(GeneralSecurityException|RuntimeException problem){end("Sending stopped. Start a new session.");}
    }
    private void change(TextView v,String next){if(!next.contentEquals(v.getText()))v.setText(next);}
    private static String lifespan(long until,long now){return Math.max(0,(until-now+999)/1000)+" s left";}
    private void render(){
        if(exchange==null)return;
        long t=now();
        byte[] frame=exchange.air(t);
        if(exchange.closed()){end(chat?"Five minutes elapsed. Session cleared.":"Meeting expired. Check the two phones and start again.");return;}
        if(t>=nextStateCheck){
            nextStateCheck=t+2000;
            if(!granted()||adapter==null||!adapter.isEnabled()){end("Bluetooth unavailable. Session cleared.");return;}
        }
        radio.publish(frame);
        if(exchange==null)return;
        if(exchange.ready()&&!chat)conversation();
        if(!chat){
            if(exchange.digits()!=null){
                String d=exchange.digits();change(digits,d.substring(0,3)+" "+d.substring(3));
                change(state,exchange.localOK()?"Waiting for "+partner:"Check with "+partner);
                change(hint,"Each message lasts "+exchange.seconds+" seconds. "+
                    (exchange.localOK()?"Waiting for your partner to confirm.":"Confirm only if all six digits match."));
                if(match.isEnabled()==exchange.localOK())enable(match,!exchange.localOK());
                change(match,exchange.localOK()?"You confirmed":"The numbers match");
            }
        }else{
            showMessages(t);
            updateButtons();
            if(exchange.ends-t<exchange.lifetime())change(hint,"Session ending. Start a new one to send another note.");
        }
        long sec=(exchange.deadline()-t+999)/1000;
        change(ttl,String.format(Locale.ROOT,"%s ENDS IN %d:%02d",chat?"SESSION":"MEETING",sec/60,sec%60));
    }
    private final Runnable tick=new Runnable(){
        public void run(){
            if(exchange==null)return;
            try{render();}
            catch(RuntimeException err){end("Bluetooth interrupted. Session cleared.");return;}
            if(exchange!=null)ui.postDelayed(this,150);
        }
    };
    public void record(byte[] packet){
        if(exchange==null||!front)return;
        boolean arrived;
        try{arrived=exchange.accept(packet,now());}
        catch(RuntimeException problem){end("The session could not continue. Please start again.");return;}
        if(!arrived||!taps)return;
        // Optional feedback respects system settings. A device without a working
        // haptic motor can still display the message and send its receipt.
        try{
            root.setHapticFeedbackEnabled(true);
            root.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }catch(RuntimeException ignored){
            // "New" remains visible beside the countdown.
        }finally{root.setHapticFeedbackEnabled(false);}
    }
    public void error(String reason){end(reason);}
    private void close(){
        ui.removeCallbacksAndMessages(null);
        if(radio!=null){radio.close();radio=null;}
        if(exchange!=null){exchange.close();exchange=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        chat=false;taps=true;me=partner=null;nextStateCheck=0;
    }
    private void end(String msg){close();setup(msg);}
    @Override protected void onResume(){
        super.onResume();front=true;
        if(checkReturn){checkReturn=false;checkPhone();}
        if(permissionReturn){permissionReturn=false;begin();}
    }
    @Override protected void onPause(){
        front=false;
        if(exchange!=null)end("Session ended when you left.");
        else if(!requesting&&!permissionReturn&&!checkReturn)setup("");
        super.onPause();
    }
    @Override protected void onDestroy(){close();clean();super.onDestroy();}
    @Override public void onBackPressed(){if(exchange!=null)end("Session cleared.");else super.onBackPressed();}
}
