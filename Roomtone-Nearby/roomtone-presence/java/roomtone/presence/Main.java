package roomtone.presence;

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
import java.util.UUID;

public final class Main extends Activity implements Beacon.Receiver {
    private static final int PAPER=0xfff4f6f1, INK=0xff102f31, SUB=0xff46615e, MINT=0xffdcf59f,
        SOFT=0xffe1ebe5, WHITE=Color.WHITE, TEAL=0xff126855;
    private static final String[] PERMISSIONS={Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_ADVERTISE,Manifest.permission.BLUETOOTH_CONNECT};
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Timing.Decoder decoder=new Timing.Decoder();
    private final Meter meter=new Meter();
    private BluetoothAdapter adapter;
    private TextView phoneInfo;
    private Button capabilities;
    private boolean checkReturn;
    private LinearLayout root,body;
    private TextView note,state,signal,received,ttl,tx,heading,manualStatus;
    private EditText name,other,code,letter;
    private CheckBox coded;
    private Button counts,morse,checked,words,start,send,announce;
    private Button[] wordButtons;
    private LinearLayout wordPad,entry;
    private Button switchPage,resetMeter;
    private boolean measuring;
    private String partner;
    private long panelStarted;
    private Beacon beacon;
    private boolean permissionReturn,front,requesting;
    private long nextRadioCheck;
    private int format=Timing.COUNT;
    private long shutdown,manualUntil,quietUntil;
    private static final long MANUAL_LIMIT=6000;
    private int position;
    private String pattern;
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
        for(TextView t:new TextView[]{name,other,code,letter,heading,state,received,signal,tx,ttl,note,manualStatus})
            if(t!=null)t.setText("");
        phoneInfo=null;capabilities=null;
        root.removeAllViews();body=null;
        name=other=code=letter=null;coded=null;
        heading=state=received=signal=tx=ttl=note=manualStatus=null;
        counts=morse=checked=words=start=send=announce=switchPage=resetMeter=null;
        wordButtons=null;wordPad=entry=null;
    }
    private void page(boolean active){
        clean();
        LinearLayout head=row();head.setPadding(dp(18),dp(12),dp(16),dp(9));
        add(head,text(active?(measuring?"Range test":"Roomtone"):"Roomtone Presence",21,INK,true),0,1,0,0);
        if(active){
            switchPage=button(measuring?"Signals":"Range",SOFT,v->switchTrial());
            add(head,switchPage,-2,0,0,6);
            add(head,button("End",SOFT,v->end("Trial cleared.")),-2,0,0,6);
        }
        else {
            capabilities=button("Check phone",SOFT,v->checkPhone());
            capabilities.setTextSize(14);add(head,capabilities,-2,0,0,6);
        }
        add(root,head,-1,0,0,0);
        ScrollView sc=new ScrollView(this);quiet(sc);
        body=column();body.setPadding(dp(18),dp(12),dp(18),dp(24));
        sc.addView(body,new ScrollView.LayoutParams(-1,-2));
        root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));
    }
    private void setup(String why){
        page(false);
        phoneInfo=caption("");phoneInfo.setBackground(bg(WHITE));phoneInfo.setPadding(dp(13),dp(12),dp(13),dp(12));
        phoneInfo.setVisibility(View.GONE);put(phoneInfo,0);
        put(text("Can you see me?",27,INK,true),4);
        put(caption("Use two nearby Android phones. Turn on Bluetooth. Agree on two different names and a new six-digit code."),7);
        int t=InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;
        put(label("Your name"),19);name=input("Your name",24,t);put(name,6);
        put(label("Partner’s name"),14);other=input("Partner’s name",24,t);put(other,6);
        put(label("Shared test code"),14);
        code=input("Six matching digits",6,InputType.TYPE_CLASS_NUMBER|InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        put(code,6);
        coded=new CheckBox(this);quiet(coded);coded.setMinHeight(dp(48));coded.setTextColor(INK);
        coded.setText("Use LE Coded on both phones");coded.setTextSize(15);put(coded,5);
        coded.setOnCheckedChangeListener((v,on)->{
            if(note!=null)note.setText(on?"Both phones need extended advertising and LE Coded. Range varies.":"Use standard mode on both phones.");
        });
        start=button("Start listening",INK,v->begin());put(start,7);
        note=caption(why.isEmpty()?"Swap the names on the second phone. Both tap Start listening.":why);put(note,10);
        put(caption("No pairing. Announce, Send and word buttons start a signal. Nearby radios can observe and copy it. Use test messages only."),16);
        put(caption("Both screens stay on for up to five minutes. Leaving clears the trial."),9);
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
                boolean has=adapter.getBluetoothLeScanner()!=null && adapter.getBluetoothLeAdvertiser()!=null;
                boolean extended=has&&adapter.isLeExtendedAdvertisingSupported();
                int bytes=extended?adapter.getLeMaximumAdvertisingDataLength():0;
                boolean noteOK=extended&&bytes>=217;
                boolean codedOK=extended&&adapter.isLeCodedPhySupported();
                report="Reported capabilities\nPresence  ·  "+(has?"Ready to try":"Unavailable")+
                   "\nNote  ·  "+(noteOK?"Enough space":"Needs 217 extended bytes")+
                   "\nLE Coded  ·  "+(codedOK?"Available":"Unavailable")+
                   (extended?"\nExtended capacity  ·  "+bytes+" bytes":"")+
                   "\nCheck both phones. Range still needs a trial.";
            }
        }catch(RuntimeException problem){report="Android could not report Bluetooth support.";}
        phoneInfo.setText(report);phoneInfo.setVisibility(View.VISIBLE);capabilities.setText("Hide check");
    }
    private boolean granted(){
        for(String p:PERMISSIONS)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)return false;
        return true;
    }
    private void begin(){
        if(beacon!=null||name==null||!front||requesting)return;
        String me=Timing.clean(name.getText().toString()),peer=Timing.clean(other.getText().toString());
        String key=code.getText().toString();
        if(!Timing.named(me)||!Timing.named(peer)||me.equalsIgnoreCase(peer)){
            note.setText("Enter two different names, each with a letter or number.");return;
        }
        if(!key.matches("[0-9]{6}")){note.setText("Enter the same six digits on both phones.");return;}
        if(!granted()){requesting=true;requestPermissions(PERMISSIONS,9);return;}
        try{
            if(adapter==null||!adapter.isEnabled()){note.setText("Turn on Bluetooth in Settings first.");return;}
            boolean wantsCoded=coded.isChecked();
            if(wantsCoded&&!Beacon.supportsCoded(adapter)){
                note.setText("This phone does not report LE Coded with extended advertising. Uncheck it on both phones.");return;
            }
            UUID mine=Timing.marker(key,me,peer),theirs=Timing.marker(key,peer,me);
            beacon=new Beacon(adapter,mine,theirs,wantsCoded,this);
            if(!beacon.listen()){end("This trial needs both BLE scanning and advertising.");return;}
            shutdown=now()+300000L;getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            partner=peer;panelStarted=now();active(peer);
            ui.post(tick);
        }catch(RuntimeException problem){end("Could not start. Check Bluetooth, Nearby devices permission and BLE support.");}
    }
    @Override public void onRequestPermissionsResult(int id,String[] p,int[] results){
        super.onRequestPermissionsResult(id,p,results);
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
            else note.setText("Allow Nearby devices in Android Settings to start.");
        }
    }
    private void switchTrial(){
        if(beacon==null||pattern!=null||manualUntil!=0||quietUntil!=0||!switchPage.isEnabled())return;
        measuring=!measuring;panelStarted=now();
        meter.clear(panelStarted);decoder.wipe();
        if(measuring)rangePage();else active(partner);
        ui.removeCallbacks(tick);ui.post(tick);
    }
    private void rangePage(){
        page(true);
        LinearLayout panel=column();panel.setBackground(bg(WHITE));panel.setPadding(dp(16),dp(16),dp(16),dp(16));
        heading=label("Listening for "+partner);add(panel,heading,-1,0,0,0);
        state=text("0 of 10 bursts",26,INK,true);add(panel,state,-1,0,10,0);
        signal=caption("Listening for a signal.");add(panel,signal,-1,0,6,0);
        received=text("",16,INK,true);received.setBackground(bg(SOFT));
        received.setPadding(dp(12),dp(10),dp(12),dp(10));add(panel,received,-1,0,13,0);put(panel,0);
        resetMeter=button("Reset count",SOFT,v->{if(pattern==null){meter.clear(now());tx.setText("Ready to listen.");}});
        put(resetMeter,10);
        put(label("Test one direction at a time"),22);
        put(caption("Open Range on both phones. Reset the receiving phone, then tap Send 10 bursts on the other. Allow about 50 s."),9);
        send=button("Send 10 bursts",INK,v->sendTrain());put(send,12);
        tx=caption("Ready to listen.");put(tx,9);
        put(caption("A burst can produce many reports. A readable burst spans 0.5 to 2.5 s between its first and last reports. Sparse reports can reveal presence but miss the timing."),18);
        put(caption("Compare both directions. Reset before repeating. Counts clear when you leave Range. Distance is never estimated."),9);
        ttl=label("");put(ttl,18);
    }
    private void sendTrain(){
        if(pattern!=null){end("Range test stopped. Trial cleared.");return;}
        if(meter.busy(now()))return;
        String seq=Meter.train();
        if(now()+Timing.elapsed(seq,Timing.COUNT)+Meter.TRIAL_SIZE*600L>shutdown){
            tx.setText("Too little time left. End this trial and start a new one.");return;
        }
        pattern=seq;position=0;enable(switchPage,false);enable(resetMeter,false);
        send.setText("Stop and end");style(send,SOFT);burst();
    }
    private void meterTick(long time){
        boolean recent=meter.recent(time);
        state.setTextColor(recent?TEAL:INK);
        int n=meter.bursts();
        change(state,n>Meter.TRIAL_SIZE?n+" bursts · reset needed":n+" of 10 bursts");
        change(signal,n==0?"No matching burst yet.":recent?"Signal seen in the past 2 s.":"Last seen "+meter.sinceLast(time)/1000+" s ago.");
        change(received,meter.fits()+" readable  ·  "+meter.reports()+" scan reports");
        if(pattern==null){
            boolean busy=meter.busy(time);
            if(send.isEnabled()==busy)enable(send,!busy);
            if(busy)change(tx,"Receiving. Wait for the other phone to finish.");
            else if(tx.getText().toString().startsWith("Receiving."))change(tx,"Listening. More bursts may still arrive.");
        }
    }
    private void active(String peer){
        page(true);
        LinearLayout panel=column();panel.setBackground(bg(WHITE));panel.setPadding(dp(15),dp(14),dp(15),dp(14));
        heading=label("Listening for "+peer);add(panel,heading,-1,0,0,0);
        state=text("Waiting for a signal",22,INK,true);add(panel,state,-1,0,8,0);
        signal=caption("No matching burst yet.");add(panel,signal,-1,0,6,0);
        received=text("No letter decoded",16,INK,true);received.setBackground(bg(SOFT));
        received.setPadding(dp(12),dp(10),dp(12),dp(10));add(panel,received,-1,0,14,0);put(panel,0);
        announce=button("Announce",MINT,v->togglePresence());put(announce,12);
        manualStatus=caption("Tap once to be seen for up to 6 s. Tap again to go quiet.");
        put(manualStatus,6);
        put(label("Choose the same code on both phones"),20);
        LinearLayout tabs=row();
        counts=button("Count",INK,v->{format=Timing.COUNT;mode();});
        morse=button("Morse",SOFT,v->{format=Timing.MORSE;mode();});
        checked=button("Checked",SOFT,v->{format=Timing.CHECKED;mode();});
        words=button("Words",SOFT,v->{format=Timing.WORDS;mode();});
        add(tabs,counts,0,1,0,0);add(tabs,morse,0,1,0,4);add(tabs,checked,0,1.22f,0,4);add(tabs,words,0,1,0,4);put(tabs,7);
        wordPad=column();wordButtons=new Button[4];
        for(int i=0;i<4;i+=2){
            LinearLayout r=row();
            for(int k=i;k<i+2;k++){
                final int item=k;
                wordButtons[k]=button(Timing.WORD[k],INK,v->transmitWord(item));
                add(r,wordButtons[k],0,1,0,k==i?0:7);
            }
            add(wordPad,r,-1,0,i==0?0:7,0);
        }
        put(wordPad,10);
        entry=row();letter=input("A–Z",1,InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        letter.setFilters(new InputFilter[]{new InputFilter.AllCaps(Locale.ROOT),new InputFilter.LengthFilter(1)});
        letter.setGravity(Gravity.CENTER);
        add(entry,letter,dp(81),0,0,0);
        send=button("Send",INK,v->{if(pattern==null)transmit();else end("Transmission stopped. Trial cleared.");});
        add(entry,send,0,1,0,8);put(entry,10);
        tx=caption("");put(tx,10);mode();
        letter.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){}
            public void afterTextChanged(Editable e){estimate();}
        });
        put(caption("2 s of silence separates bursts. 8 s ends a message. Results clear after 15 s. A question mark means the code did not fit."),15);
        put(caption("Signals can be missed or copied. No delivery receipt. Use test messages only."),9);
        ttl=label("");put(ttl,20);
    }
    private void mode(){
        Button[] choices={counts,morse,checked,words};
        for(int i=0;i<choices.length;i++){
            style(choices[i],i==format?INK:SOFT);choices[i].setSelected(i==format);
            choices[i].setTextSize(14);choices[i].setPadding(dp(3),dp(11),dp(3),dp(11));
        }
        showComposer();
        estimate();
    }
    private void showComposer(){
        boolean quick=format==Timing.WORDS;
        if(quick){hideKeyboard();letter.setText("");}
        wordPad.setVisibility(quick&&pattern==null?View.VISIBLE:View.GONE);
        entry.setVisibility(quick&&pattern==null?View.GONE:View.VISIBLE);
        letter.setVisibility(quick?View.GONE:View.VISIBLE);
    }
    private void enableQuick(boolean on){for(Button b:wordButtons)enable(b,on);}
    private void enableModes(boolean on){
        for(Button b:new Button[]{counts,morse,checked,words})enable(b,on);
    }
    private void estimate(){
        if(tx==null||letter==null||pattern!=null)return;
        String s=letter.getText().toString();
        if(format==Timing.WORDS){
            tx.setText("Tap a word to send two bursts. The gap checks the timing. Allow 15 to 21 s.");
        }else if(s.matches("[A-Z]")){
            String seq=Timing.sequence(s.charAt(0),format);
            int n=Timing.burstCount(seq);
            tx.setText(String.format(Locale.ROOT,"%d burst%s  ·  about %.1f s including the final wait",n,n==1?"":"s",Timing.elapsed(seq,format)/1000.0));
        }else if(format==Timing.CHECKED){
            tx.setText("Four bursts with two timing checks. A missing burst gives a failed check. Try B.");
        }else if(format==Timing.MORSE){
            tx.setText("Short and long bursts. Try A for one of each.");
        }else tx.setText("A = 2 bursts, B = 3 and so on. Try B.");
    }
    private final Runnable quietAgain=()->{
        if(beacon==null||manualUntil==0)return;
        beacon.off();manualUntil=0;quietUntil=now()+Timing.END;
        announce.setText("Announce");style(announce,MINT);
        manualStatus.setText("Quiet. Wait about 3 s between bursts.");
    };
    private void togglePresence(){
        if(pattern!=null||beacon==null)return;
        if(manualUntil>0){
            ui.removeCallbacks(quietAgain);quietAgain.run();return;
        }
        hideKeyboard();quietUntil=0;enable(announce,false);enable(send,false);enableQuick(false);
        enable(switchPage,false);
        manualStatus.setText("Starting signal…");
        ui.postDelayed(stuck,3500);
        beacon.on(()->{
            ui.removeCallbacks(stuck);
            manualUntil=now()+MANUAL_LIMIT;
            announce.setText("Go quiet");style(announce,INK);enable(announce,true);
            manualStatus.setText("Announcing for up to 6 s.");
            ui.postDelayed(quietAgain,MANUAL_LIMIT);
        });
    }
    private void transmit(){
        if(manualUntil>0||quietUntil>0||!announce.isEnabled()||format==Timing.WORDS)return;
        String s=letter.getText().toString().toUpperCase(Locale.ROOT);
        if(!s.matches("[A-Z]")){tx.setText("Enter one letter from A to Z.");return;}
        transmitSequence(Timing.sequence(s.charAt(0),format));
    }
    private void transmitWord(int index){
        if(manualUntil>0||quietUntil>0||!announce.isEnabled()||format!=Timing.WORDS||pattern!=null)return;
        transmitSequence(Timing.sequence((char)('A'+index),format));
    }
    private void transmitSequence(String next){
        if(now()+Timing.elapsed(next,format)+Timing.burstCount(next)*600L>shutdown){
            tx.setText("Too little time left. End this trial and start a new one.");return;
        }
        hideKeyboard();pattern=next;position=0;
        enable(switchPage,false);
        enable(announce,false);manualStatus.setText("Automatic timing is on for this message.");
        letter.setText("");enable(letter,false);enableModes(false);showComposer();
        send.setText("Stop and end");style(send,SOFT);
        burst();
    }
    private final Runnable stuck=()->end("Advertising timed out. Check BLE support and retry.");
    private void burst(){
        if(beacon==null||pattern==null)return;
        int bursts=Timing.burstCount(pattern);
        if(position==bursts){
            tx.setText(measuring?"Quiet for 8 seconds to finish the test.":"Quiet for 8 seconds to end the message.");
            ui.postDelayed(()->{
                if(beacon==null)return;
                pattern=null;enable(switchPage,true);
                if(measuring){
                    enable(resetMeter,true);send.setText("Send 10 bursts");style(send,INK);
                    tx.setText("Sent 10. Read the count on the receiving phone.");return;
                }
                enable(letter,true);enableModes(true);showComposer();
                enable(announce,true);manualStatus.setText("Tap once to be seen for up to 6 s. Tap again to go quiet.");
                send.setText("Send");style(send,INK);
                tx.setText("Finished. Check the other screen for the result.");
            },Timing.END);return;
        }
        tx.setText("Starting burst "+(position+1)+"…");ui.postDelayed(stuck,3500);
        beacon.on(()->{
            ui.removeCallbacks(stuck);
            boolean shortBurst=pattern.charAt(2*position)=='.';
            String progress=(position+1)+" of "+bursts;
            tx.setText((shortBurst?"Short":"Long")+" burst  ·  "+progress);
            ui.postDelayed(()->{
                if(beacon==null)return;
                beacon.off();position++;
                if(position<bursts){
                    long gap=Timing.interval(pattern,2*position-1,measuring?Timing.COUNT:format);
                    tx.setText((gap<=Timing.GAP?"Quiet":"Long gap")+"  ·  "+progress);ui.postDelayed(this::burst,gap);
                }else burst();
            },Timing.interval(pattern,2*position,measuring?Timing.COUNT:format));
        });
    }
    public void observation(long timestamp){
        if(beacon==null||timestamp<panelStarted)return;
        if(measuring)meter.observe(timestamp);else decoder.observe(timestamp);
    }
    public void error(String reason){end(reason);}
    private void change(TextView v,String msg){if(!msg.contentEquals(v.getText()))v.setText(msg);}
    private final Runnable tick=new Runnable(){
        public void run(){
            if(beacon==null)return;
            long time=now(),left=shutdown-time;
            if(left<=0){end("Five minutes elapsed. Trial cleared.");return;}
            if(time>=nextRadioCheck){
                nextRadioCheck=time+2000;
                try{
                    if(!granted()||adapter==null||!adapter.isEnabled()){
                        end("Bluetooth unavailable. Trial cleared.");return;
                    }
                }catch(RuntimeException lost){end("Bluetooth interrupted. Trial cleared.");return;}
            }
            long sec=(left+999)/1000;
            change(ttl,String.format(Locale.ROOT,"%s  ·  TRIAL ENDS IN %d:%02d",beacon.isCoded()?"LE CODED":"STANDARD",sec/60,sec%60));
            if(measuring){meterTick(time);ui.postDelayed(this,200);return;}
            if(manualUntil>0){
                change(manualStatus,"Announcing  ·  "+Math.max(0,(manualUntil-time+999)/1000)+" s left");
            }else if(quietUntil>0){
                if(time>=quietUntil){
                    quietUntil=0;enable(send,true);enableQuick(true);enable(switchPage,true);
                    change(manualStatus,"Quiet. You can announce or send.");
                }else{
                    long seconds=(time+Timing.END-quietUntil)/1000;
                    change(manualStatus,"Quiet for "+seconds+" s  ·  Try 3 s between bursts, 8 s to finish.");
                }
            }
            decoder.advance(time);
            boolean recent=decoder.recent(time);
            String status=recent?"Signal seen":decoder.bursts()>0?"Quiet so far":"Listening";
            change(state,status);
            state.setTextColor(recent?TEAL:INK);
            String detail=decoder.bursts()>0?decoder.bursts()+" burst"+(decoder.bursts()==1?"":"s")+"  ·  "+
                (recent?"seen within 2 s":(int)Math.ceil((Timing.END-decoder.silence(time))/1000.0)+" s to finish"):
                "No current signal. The other phone may be quiet or out of range.";
            change(signal,detail);
            if(decoder.hasResult()){
                boolean invalid=decoder.result(format)=='?';
                if(!Boolean.valueOf(invalid).equals(received.getTag())){
                    received.setBackground(bg(invalid?0xffffe5d7:MINT));received.setTag(invalid);
                }
                String method=format==Timing.CHECKED?"Checked":format==Timing.MORSE?"Morse":"Count";
                String output=format==Timing.CHECKED&&invalid?"Check failed. Try again.":method+"  "+decoder.result(format);
                if(format==Timing.WORDS)output=invalid?"Check failed. Try again.":Timing.WORD[decoder.byWord-'A'];
                change(received,decoder.finished+" observed  ·  "+output);
            }else{
                if(received.getTag()!=null){received.setBackground(bg(SOFT));received.setTag(null);}
                change(received,format==Timing.WORDS?"No word decoded":"No letter decoded");
            }
            ui.postDelayed(this,200);
        }
    };
    private void close(){
        ui.removeCallbacksAndMessages(null);
        if(beacon!=null){beacon.close();beacon=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pattern=null;format=Timing.COUNT;position=0;manualUntil=quietUntil=0;decoder.wipe();
        measuring=false;partner=null;meter.clear(0);panelStarted=nextRadioCheck=0;
    }
    private void end(String msg){close();setup(msg);}
    @Override protected void onResume(){
        super.onResume();front=true;
        if(checkReturn){checkReturn=false;checkPhone();}
        if(permissionReturn){permissionReturn=false;begin();}
    }
    @Override protected void onPause(){
        front=false;
        if(beacon!=null)end("Trial ended when you left.");
        else if(!requesting&&!permissionReturn&&!checkReturn)setup("");
        super.onPause();
    }
    @Override protected void onDestroy(){close();clean();super.onDestroy();}
    @Override public void onBackPressed(){if(beacon!=null)end("Trial cleared.");else super.onBackPressed();}
}
