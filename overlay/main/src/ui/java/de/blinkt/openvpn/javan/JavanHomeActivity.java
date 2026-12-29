/*
 * Javan VPN - dashboard and per-profile exclusion editor.
 * SPDX-License-Identifier: GPL-2.0-only
 * Integrates with OpenVPN for Android; see upstream doc/LICENSE.txt.
 */
package de.blinkt.openvpn.javan;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.RadialGradient;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.RippleDrawable;
import android.view.ViewGroup;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.text.TextUtils;
import android.widget.*;
import android.text.TextWatcher;
import android.text.Editable;

import de.blinkt.openvpn.LaunchVPN;
import de.blinkt.openvpn.VpnProfile;
import de.blinkt.openvpn.activities.ConfigConverter;
import de.blinkt.openvpn.activities.DisconnectVPN;
import de.blinkt.openvpn.activities.LogWindow;
import de.blinkt.openvpn.activities.MainActivity;
import de.blinkt.openvpn.activities.VPNPreferences;
import de.blinkt.openvpn.core.ConnectionStatus;
import de.blinkt.openvpn.core.ProfileManager;
import de.blinkt.openvpn.core.VpnStatus;
import java.util.*;

public final class JavanHomeActivity extends Activity implements VpnStatus.StateListener, VpnStatus.ByteCountListener {
    private static final int PICK_PROFILE = 100;
    private static final int BG = 0xffF3F7F5, PANEL = 0xffE8EFEB, TEXT = 0xff12362E, MUTED = 0xff5B746A, GREEN = 0xff087D5C, INK = 0xffFFFFFF, MINT = 0xffB2F5CB, BORDER = 0xffD8E5DE;
    private static final int BLUE=0xff07694F, BLUE_SOFT=0xffD9F0E5, RED=0xffA44337, AMBER=0xff96601E;
    private LinearLayout root, body, nav;
    private FrameLayout pageHost;
    private final LinearLayout[] pages=new LinearLayout[4], navItems=new LinearLayout[4];
    private final NavIcon[] navIcons=new NavIcon[4];
    private final TextView[] navTitles=new TextView[4];
    private Typeface regular,bold;
    private LinearLayout serverRows;
    private TextView downValue,upValue,splitCount,splitNotice,appEmpty,sessionTimer,locationFlag;
    private final android.os.Handler timerHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private static long observedConnectedAt=0;
    private boolean timerVisible=false,catalogLoading=false;
    private Set<String> detectedUi=Collections.emptySet();
    private final TehranClock tehran = new TehranClock();
    private TextView persianDate, tehranTime;
    private long shownMinute = Long.MIN_VALUE;
    private void updateClock(){
        long now=System.currentTimeMillis();
        if(persianDate==null || shownMinute==now/60000L)return;
        shownMinute=now/60000L;
        persianDate.setText(tehran.date(now));
        tehranTime.setText(tehran.time(now));
    }
    private void addClockStrip(){
        LinearLayout strip=horizontal();
        strip.setPadding(dp(6),0,dp(6),0);
        persianDate=label("",12,MUTED,false);
        persianDate.setSingleLine();persianDate.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
        persianDate.setEllipsize(TextUtils.TruncateAt.END);
        fill(strip,persianDate);
        TextView city=label("تهران",11,MUTED,false);
        strip.addView(city);spacer(strip,6);
        View dot=new View(this);dot.setBackground(shape(BLUE,3));
        strip.addView(dot,new LinearLayout.LayoutParams(dp(4),dp(4)));spacer(strip,6);
        tehranTime=label("",13,BLUE,true);
        tehranTime.setTextDirection(View.TEXT_DIRECTION_LTR);tehranTime.setSingleLine();
        strip.addView(tehranTime);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.setMargins(dp(16),dp(2),dp(16),dp(2));
        strip.setMinimumHeight(dp(21));root.addView(strip,lp);
        View line=new View(this);line.setBackgroundColor(BORDER);
        LinearLayout.LayoutParams divider=new LinearLayout.LayoutParams(-1,1);
        divider.setMargins(dp(20),0,dp(20),0);root.addView(line,divider);
        updateClock();
    }
    private final Runnable timerTick=new Runnable(){public void run(){if(!timerVisible)return;updateClock();syncWire();if(showingRay)ray.poll();smartTick();refreshTimer();timerHandler.postDelayed(this,smartBusy()||showingWire&&isBusy()?250:1000);}};
    private EditText appSearch;
    private ListView appList;
    private AppAdapter appAdapter;
    private List<VpnProfile> cachedProfiles=Collections.emptyList();
    private List<AppCatalogIndex.Entry> catalog=Collections.emptyList();
    private AppCatalogIndex catalogIndex;
    private AppCatalogStore catalogStore;
    private boolean catalogChecked=false, catalogRefreshAgain=false, forceRefreshAgain=false, catalogPersisted=false, receiverRegistered=false;
    private String queuedConnectId;
    private final Set<String> dirtyPackages=new HashSet<>();
    private TextView cacheNotice;
    private final android.util.LruCache<String,Drawable> iconCache=new android.util.LruCache<>(40);
    private final ExecutorService iconWorker=Executors.newSingleThreadExecutor();
    private final BroadcastReceiver packageChanges=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(Intent.ACTION_PACKAGE_REMOVED.equals(intent.getAction())&&intent.getBooleanExtra(Intent.EXTRA_REPLACING,false))return;
            Uri data=intent.getData();
            if(data==null||getPackageName().equals(data.getSchemeSpecificPart()))return;
            // Package broadcasts are coalesced; only changed metadata is re-read.
            dirtyPackages.add(data.getSchemeSpecificPart());catalogChecked=false;loadAppCatalog();
        }
    };
    private Set<String> installedUi=Collections.emptySet();
    private boolean catalogReady=false, destroyed=false;
    private String serverSignature=null;
    private final ExecutorService catalogWorker=Executors.newSingleThreadExecutor();

    private java.util.concurrent.Future<?> catalogTask;
    private int tab=0;
    private boolean compact=false;
    private final Set<String> direct=new HashSet<>(), forceVpn=new HashSet<>();
    private boolean autoIran=true;
    private static final Set<String> IRAN=IranianAppDetector.KNOWN;
    private boolean policyLoaded=false;
    private long lastLaunch=0;

    private TextView status, traffic, excluded, locationName, locationDetail, heroHint, statusDot;
    private PowerView power;
    private TextView connectAction;
    private TextView[] engineButtons;
    private LinearLayout[] engineCards;
    private NavIcon[] engineMarks;
    private ProgressBar smartProgress;
    private LinearLayout warpOrganizationCard;
    private TextView warpOrganizationName;
    private VpnProfile selected;
    private String selectedId, activeId;
    private ConnectionStatus level = ConnectionStatus.UNKNOWN_LEVEL;
    private boolean listening;
    private long bytesIn=0,bytesOut=0;
    private int dp(float d) { return (int)(d * getResources().getDisplayMetrics().density + .5f); }
    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(dp(radius)); return d;
    }
    private TextView label(String t, int size, int color, boolean bold) {
        TextView v = new TextView(this); v.setText(t); v.setTextSize(size); v.setTextColor(color);
        v.setTypeface(bold ? this.bold : regular);v.setIncludeFontPadding(false);
        return v;
    }
    private LinearLayout stack() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private void gap(LinearLayout l, int h) { l.addView(new View(this), new LinearLayout.LayoutParams(1, dp(h))); }
    private void add(LinearLayout l, View v) { l.addView(v, new LinearLayout.LayoutParams(-1,-2)); }
    private GradientDrawable outlined(int color,int radius) { GradientDrawable d=shape(color,radius); d.setStroke(1,BORDER);return d; }
    private GradientDrawable glass(int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffFFFFFF,0xffFCFEFD});d.setCornerRadius(dp(radius));d.setStroke(1,BORDER);return d;}
    private Drawable glassRipple(int radius){return new RippleDrawable(ColorStateList.valueOf(0x17205D45),glass(radius),shape(Color.WHITE,radius));}
    private GradientDrawable gradient(int start,int end,int radius){GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{start,end});d.setCornerRadius(dp(radius));return d;}
    private LinearLayout horizontal() { LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l; }
    private void fill(LinearLayout l,View v) {l.addView(v,new LinearLayout.LayoutParams(0,-2,1));}
    private TextView action(String t, int color, View.OnClickListener click) {
        TextView v=label(t,15,color,true);v.setGravity(Gravity.CENTER);v.setPadding(dp(12),dp(13),dp(12),dp(13));
        v.setMinHeight(dp(48));v.setBackground(ripple(PANEL,16));v.setClickable(true);v.setFocusable(true);v.setOnClickListener(click);return v;
    }
    private TextView centered(String t,int size,int color,boolean bold) {TextView v=label(t,size,color,bold);v.setGravity(Gravity.CENTER);return v;}
    private LinearLayout card() {LinearLayout l=stack();l.setBackground(glass(19));l.setPadding(dp(14),dp(12),dp(14),dp(12));return l;}
    private Drawable ripple(int color,int radius){return new RippleDrawable(ColorStateList.valueOf(0x18205D45),shape(color,radius),shape(Color.WHITE,radius));}
    private void pad(LinearLayout l,int n){l.setPadding(dp(n),dp(n),dp(n),dp(n));}
    private TextView chip(String t){TextView v=centered(t,11,GREEN,true);v.setPadding(dp(10),dp(4),dp(10),dp(4));v.setBackground(shape(0xffDDF4E6,20));return v;}
    private void setSwitch(Switch sw){sw.setThumbTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{GREEN,MUTED}));sw.setTrackTintList(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{0xffA4DCD3,0xffC6D2E3}));}
    private void spacer(LinearLayout l,int w){l.addView(new View(this),new LinearLayout.LayoutParams(dp(w),1));}
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        ray=(RayUi)getFragmentManager().findFragmentByTag("ray");
        if(ray==null){ray=new RayUi();getFragmentManager().beginTransaction().add(ray,"ray").commitNow();}
        wires=new WireProfiles(this);if(b!=null)permissionId=b.getString("wg_permission");
        selectedId=getPreferences(MODE_PRIVATE).getString("selected",null);
        if(b!=null)smartSessionId=b.getString("smart_session");
        String legacy=getPreferences(MODE_PRIVATE).getString("ray",null);
        if(legacy!=null){selectedId="ray:"+legacy;getPreferences(MODE_PRIVATE).edit().remove("ray").putString("selected",selectedId).apply();}
        browseProtocol=Protocol.restore(b==null?null:b.getString("protocol_tab"),b!=null&&b.getBoolean("wire_tab"),selectedId);
        if(b!=null&&b.getBoolean("ray_tab"))browseProtocol=Protocol.V2RAY;
        if(b!=null){restorePage=b.getInt("server_page",0);importProtocol=Protocol.restore(b.getString("import_protocol"),true,selectedId);}
        try{regular=Typeface.createFromAsset(getAssets(),"fonts/Vazirmatn-Regular.ttf");bold=Typeface.createFromAsset(getAssets(),"fonts/Vazirmatn-Bold.ttf");}
        catch(RuntimeException e){regular=Typeface.create("sans-serif",Typeface.NORMAL);bold=Typeface.create("sans-serif",Typeface.BOLD);}
        compact=getResources().getConfiguration().screenHeightDp<725;
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        root=stack();root.setBackground(gradient(0xffF9FCFA,0xffE7F0EB,0));root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if(android.os.Build.VERSION.SDK_INT>=30) root.setOnApplyWindowInsetsListener((v,insets)->{
            android.graphics.Insets i=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(i.left,i.top,i.right,i.bottom);return insets;
        });
        addClockStrip();
        LinearLayout header=horizontal();header.setPadding(dp(18),dp(8),dp(18),dp(8));
        NavIcon mark=new NavIcon(4,Color.WHITE);mark.setBackground(gradient(0xff0C5846,0xff20A275,14));header.addView(mark,new LinearLayout.LayoutParams(dp(40),dp(40)));spacer(header,10);
        TextView brand=label("Javan VPN",24,TEXT,true);brand.setTextDirection(View.TEXT_DIRECTION_LTR);brand.setGravity(Gravity.RIGHT);fill(header,brand);
        protocol=label("OpenVPN",11,MUTED,false);protocol.setTextDirection(View.TEXT_DIRECTION_LTR);protocol.setBackground(outlined(Color.WHITE,12));protocol.setPadding(dp(9),dp(5),dp(9),dp(5));header.addView(protocol);add(root,header);
        pageHost=new FrameLayout(this);root.addView(pageHost,new LinearLayout.LayoutParams(-1,0,1));
        for(int i=0;i<4;i++){body=stack();body.setPadding(dp(18),0,dp(18),0);pages[i]=body;pageHost.addView(body,new FrameLayout.LayoutParams(-1,-1));
            if(i==0)home();else if(i==1)locations();else if(i==2)split();else settings();
            body.setVisibility(View.GONE);
        }
        nav=horizontal();nav.setBackground(glass(25));nav.setElevation(dp(5));pad(nav,5);
        LinearLayout.LayoutParams np=new LinearLayout.LayoutParams(-1,-2);np.setMargins(dp(14),dp(7),dp(14),dp(9));root.addView(nav,np);
        String[] names={"خانه","سرورها","تقسیم تونل","تنظیمات"};
        for(int i=0;i<4;i++){final int index=i;LinearLayout item=stack();item.setGravity(Gravity.CENTER);item.setPadding(0,dp(4),0,dp(4));
            NavIcon icon=new NavIcon(i,MUTED);item.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(27)));
            TextView title=centered(names[i],11,MUTED,true);add(item,title);
            item.setContentDescription(names[i]);item.setFocusable(true);item.setOnClickListener(v->showTab(index));
            navItems[i]=item;navIcons[i]=icon;navTitles[i]=title;nav.addView(item,new LinearLayout.LayoutParams(0,dp(53),1));
        }
        setContentView(root);showTab(b==null?0:b.getInt("ui_tab",0));
        catalogStore=new AppCatalogStore(this);
        AppCatalogIndex saved=catalogStore.read();
        if(saved!=null){catalogPersisted=true;publishCatalog(saved);}
        IntentFilter changes=new IntentFilter();
        changes.addAction(Intent.ACTION_PACKAGE_ADDED);changes.addAction(Intent.ACTION_PACKAGE_REMOVED);
        changes.addAction(Intent.ACTION_PACKAGE_REPLACED);changes.addAction(Intent.ACTION_PACKAGE_CHANGED);
        changes.addDataScheme("package");
        if(android.os.Build.VERSION.SDK_INT>=33)registerReceiver(packageChanges,changes,Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(packageChanges,changes);
        receiverRegistered=true;
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putInt("ui_tab",tab);out.putString("protocol_tab",browseProtocol.name());out.putString("import_protocol",importProtocol.name());out.putInt("server_page",serverPage);out.putString("wg_permission",permissionId);out.putString("smart_session",smartSessionId);}
    private void showTab(int target){
        if(target<0||target>=pages.length)return;
        if(pages[target].getVisibility()==View.VISIBLE)return;
        tab=target;
        protocol.setVisibility(target==1?View.INVISIBLE:View.VISIBLE);
        if(target==1)measureServers();else stopMeasurements();
        for(int i=0;i<pages.length;i++){
            pages[i].animate().cancel();pages[i].setAlpha(1f);pages[i].setVisibility(i==target?View.VISIBLE:View.GONE);
            boolean active=i==target;
            navItems[i].setBackground(ripple(active?BLUE_SOFT:Color.TRANSPARENT,18));
            navItems[i].setSelected(active);navTitles[i].setTextColor(active?BLUE:MUTED);
            navIcons[i].active=active;navIcons[i].color=active?BLUE:MUTED;navIcons[i].invalidate();
            navIcons[i].animate().cancel();navIcons[i].animate().scaleX(active?1.11f:1f).scaleY(active?1.11f:1f).setDuration(140).start();
        }
        pages[target].setAlpha(.88f);pages[target].animate().alpha(1f).setDuration(130).start();
        if(target==0&&power!=null)power.invalidate();
    }
    private void home(){
        LinearLayout content=scrollBody();content.setPadding(0,dp(4),0,dp(4));
        LinearLayout hero=stack();hero.setGravity(Gravity.CENTER_HORIZONTAL);hero.setPadding(dp(16),dp(14),dp(16),dp(13));
        GradientDrawable heroBg=gradient(0xff082E2A,0xff116B55,28);heroBg.setStroke(dp(1),0xff266F5E);hero.setBackground(heroBg);hero.setElevation(dp(3));add(content,hero);
        LinearLayout top=horizontal();statusDot=chip("●  آماده اتصال");top.addView(statusDot);
        sessionTimer=centered("00:00:00",15,0xffE1F2E8,true);sessionTimer.setTypeface(Typeface.MONOSPACE);sessionTimer.setTextDirection(View.TEXT_DIRECTION_LTR);
        fill(top,new View(this));top.addView(sessionTimer);add(hero,top);
        power=new PowerView();int d=compact?118:140;
        LinearLayout.LayoutParams pp=new LinearLayout.LayoutParams(dp(d),dp(d));pp.gravity=Gravity.CENTER;pp.topMargin=dp(5);hero.addView(power,pp);
        power.setContentDescription("اتصال یا قطع VPN");power.setFocusable(true);power.setClickable(true);power.setOnClickListener(v->requestConnection());
        status=centered("آماده اتصال",24,Color.WHITE,true);status.setMaxLines(2);add(hero,status);gap(hero,5);
        connectAction=centered("اتصال دستی",14,0xffFFFFFF,true);connectAction.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF),outlined(0xff235D50,16),shape(Color.WHITE,16)));
        connectAction.setOnClickListener(v->requestConnection());connectAction.setFocusable(true);
        LinearLayout connectModes=horizontal();connectModes.setGravity(Gravity.CENTER);connectModes.addView(connectAction,new LinearLayout.LayoutParams(0,dp(49),1));spacer(connectModes,8);
        smartAction=centered("اتصال هوشمند",14,0xff073C2E,true);smartAction.setBackground(ripple(0xffB2F5CB,16));smartAction.setFocusable(true);smartAction.setOnClickListener(v->startSmart());
        connectModes.addView(smartAction,new LinearLayout.LayoutParams(0,dp(49),1));add(hero,connectModes);
        heroHint=centered("",11,0xffE1F2E8,false);heroHint.setMaxLines(2);heroHint.setVisibility(View.GONE);add(hero,heroHint);
        smartProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);smartProgress.setIndeterminate(true);smartProgress.setIndeterminateTintList(ColorStateList.valueOf(MINT));smartProgress.setVisibility(View.GONE);hero.addView(smartProgress,new LinearLayout.LayoutParams(-1,dp(6)));
        gap(content,10);
        LinearLayout engines=horizontal();engines.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        engineButtons=new TextView[Protocol.values().length];engineCards=new LinearLayout[engineButtons.length];engineMarks=new NavIcon[engineButtons.length];
        for(Protocol engine:Protocol.values()){
            if(engine.ordinal()>0)spacer(engines,6);
            LinearLayout tile=stack();tile.setGravity(Gravity.CENTER);tile.setBackground(glassRipple(16));tile.setPadding(dp(2),dp(6),dp(2),dp(6));tile.setFocusable(true);
            NavIcon mark=new NavIcon(8+engine.ordinal(),GREEN);mark.setBackground(shape(BLUE_SOFT,10));tile.addView(mark,new LinearLayout.LayoutParams(dp(31),dp(31)));gap(tile,4);
            TextView choice=centered(engine.label,11,TEXT,true);choice.setSingleLine();choice.setTextDirection(View.TEXT_DIRECTION_LTR);add(tile,choice);
            tile.setOnClickListener(v->{changeProtocol(engine);showTab(1);});engineButtons[engine.ordinal()]=choice;engineCards[engine.ordinal()]=tile;engineMarks[engine.ordinal()]=mark;
            engines.addView(tile,new LinearLayout.LayoutParams(0,dp(66),1));
        }
        add(content,engines);gap(content,10);
        // Keep the existing traffic field and formatter intact; only project its text into two tiles.
        traffic=centered("↓  —     ↑  —",12,MUTED,false);
        LinearLayout stats=horizontal();stats.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        fill(stats,statTile("دریافت","↓",true));spacer(stats,8);fill(stats,statTile("ارسال","↑",false));add(content,stats);gap(content,8);
        traffic.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){
            String str=s.toString();int arrow=str.indexOf('↑');if(arrow>=0){downValue.setText(str.substring(0,arrow).replace("↓","").trim());upValue.setText(str.substring(arrow+1).trim());}
        }public void afterTextChanged(Editable e){}});
        LinearLayout location=card();location.setBackground(glassRipple(19));location.setOnClickListener(v->showTab(1));location.setFocusable(true);
        LinearLayout row=horizontal();locationFlag=flagTile("");row.addView(locationFlag,new LinearLayout.LayoutParams(dp(48),dp(43)));
        LinearLayout info=stack();info.setPadding(dp(10),0,dp(10),0);add(info,label("سرور انتخاب‌شده",11,MUTED,false));
        locationName=label("انتخاب سرور",16,TEXT,true);locationName.setMaxLines(1);locationName.setEllipsize(TextUtils.TruncateAt.END);add(info,locationName);
        locationDetail=label("OpenVPN",11,MUTED,false);locationDetail.setMaxLines(1);locationDetail.setEllipsize(TextUtils.TruncateAt.END);add(info,locationDetail);fill(row,info);row.addView(centered("‹",26,GREEN,true));add(location,row);add(content,location);
        gap(content,7);
        LinearLayout tunnel=card();tunnel.setBackground(glassRipple(19));LinearLayout r=horizontal();NavIcon shield=new NavIcon(2,GREEN);shield.setBackground(shape(0xffE0EEE3,14));r.addView(shield,new LinearLayout.LayoutParams(dp(44),dp(44)));
        LinearLayout ti=stack();ti.setPadding(dp(10),0,dp(10),0);add(ti,label("برنامه‌های ایرانی",15,TEXT,true));excluded=label("در حال بررسی…",11,MUTED,false);add(ti,excluded);fill(r,ti);r.addView(centered("‹",26,GREEN,true));add(tunnel,r);tunnel.setOnClickListener(v->showTab(2));tunnel.setFocusable(true);add(content,tunnel);
    }
    private LinearLayout statTile(String title,String arrow,boolean down){
        LinearLayout tile=stack();tile.setBackground(glass(18));tile.setPadding(dp(12),dp(10),dp(12),dp(10));
        LinearLayout top=horizontal();TextView ic=centered(arrow,17,down?GREEN:BLUE,true);ic.setBackground(shape(BLUE_SOFT,9));top.addView(ic,new LinearLayout.LayoutParams(dp(27),dp(27)));spacer(top,7);fill(top,label(title,12,MUTED,false));add(tile,top);gap(tile,3);
        TextView value=label("—",19,TEXT,true);value.setTypeface(Typeface.MONOSPACE);value.setTextDirection(View.TEXT_DIRECTION_LTR);value.setGravity(Gravity.RIGHT);add(tile,value);if(down)downValue=value;else upValue=value;return tile;
    }
    private LinearLayout scrollBody(){
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout list=stack();scroll.addView(list);body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));return list;
    }
    private void section(String title,String subtitle){add(body,label(title,26,TEXT,true));if(subtitle!=null){gap(body,4);add(body,label(subtitle,12,MUTED,false));}gap(body,14);}
    private static final int PICK_WIRE=101, ALLOW_WIRE=102;
    private RayUi ray;
    private boolean showingRay;
    private int rayPolicy;
    private long launchingRayUntil;
    private TextView rayTab;

    String rayKey() {
        return selectedId!=null && selectedId.startsWith("ray:") ? selectedId.substring(4) : null;
    }
    boolean vpnActive() { return isRunning() || showingRay || WireService.current!=null; }

    void rayChanged(boolean edited) {
        if (edited) { serverPage=0; restorePage=-1; }
        for(String id:ray.names().keySet())pingCache.remove(id);
        if (!smartBusy()&&smartSessionId==null&&rayKey()!=null && !ray.names().containsKey(selectedId) && !showingRay) {
            selectedId=null;
            getPreferences(MODE_PRIVATE).edit().remove("selected").apply();
        }
        serverSignature=null;
        refresh();
        ray.poll();
    }

    void launchRay(String key) {
        if(vpnActive() || !key.equals(rayKey()))return;
        if(autoIran&&!catalogReady){requestConnection();return;}
        try {
            Set<String> plan=effective();
            startForegroundService(new Intent(this,RayService.class).setAction("connect")
                    .putExtra("node",key).putStringArrayListExtra("direct",new ArrayList<>(plan)));
            launchingRayUntil=android.os.SystemClock.elapsedRealtime()+5000;
            showingRay=true; rayPolicy=plan.hashCode();
            level=ConnectionStatus.LEVEL_START;
            renderState();
        } catch(RuntimeException e) { message("شروع سرویس V2Ray ممکن نشد"); }
    }

    void rayStatus(Bundle state) {
        String key=state.getString("key");
        SmartRun run=smart;
        if(run!=null&&run.phase==SmartPhase.CONNECTING&&run.candidate!=null&&Protocol.of(run.candidate)==Protocol.V2RAY){
            if(run.candidate.equals("ray:"+key))run.seenEngine=true;
            if(run.seenEngine&&run.candidate.equals("ray:"+state.getString("userStoppedKey"))){stopSmartAttempt(run,true);}
        }
        if(key==null) {
            if(showingRay && android.os.SystemClock.elapsedRealtime()>=launchingRayUntil){
                showingRay=false;level=openLevel;bytesIn=bytesOut=observedConnectedAt=0;
                refresh();renderState();
            }
            return;
        }
        launchingRayUntil=0;
        showingRay=true;
        rayPolicy=state.getInt("policy");
        if(!("ray:"+key).equals(selectedId)){selectedId="ray:"+key;refresh();}
        observedConnectedAt=state.getLong("started");
        level=observedConnectedAt>0?ConnectionStatus.LEVEL_CONNECTED:ConnectionStatus.LEVEL_START;
        renderState();
    }

    private WireProfiles wires;
    private Map<String,String> wireNames=Collections.emptyMap();
    private TextView protocol;
    private String permissionId;
    private boolean showingWire,lastWireUp,lastWireStopping;
    private ConnectionStatus openLevel=ConnectionStatus.UNKNOWN_LEVEL;

    private boolean wireSelected(){return selectedId!=null && wireNames.containsKey(selectedId);}
    private void message(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void selectProfile(String id){
        if(smartBusy() || vpnActive() || permissionId!=null || ray.permissionPending()){message("ابتدا اتصال فعلی را قطع کنید.");return;}
        queuedConnectId=null;
        selectedId=id;selected=null;
        for(VpnProfile p:cachedProfiles)if(p.getUUIDString().equals(id)){selected=p;break;}
        getPreferences(MODE_PRIVATE).edit().putString("selected",id).apply();
        showTab(0);renderServers();renderState();
    }
    private void importWire(Uri uri,Protocol type){
        profileWorker.submit(()->{
            try{
                wires.add(uri,type);
                runOnUiThread(()->{
                    if(destroyed)return;
                    refresh();message("حساب "+type.label+" اضافه شد؛ آن را انتخاب کنید.");
                });
            }catch(Exception | LinkageError e){
                String reason=e instanceof WireConfig.AppPolicyConflict?
                    "این فایل فهرست برنامه دارد. از فایل بدون فهرست و تنظیمات تقسیم تونل استفاده کنید.":
                    "ورود حساب ممکن نشد. فرمت استاندارد WireGuard (.conf) را بررسی کنید.";
                runOnUiThread(()->{if(!destroyed)message(reason);});
            }
        });
    }
    private void pasteWire(Protocol type){
        if(!type.encrypted())return;
        LinearLayout form=stack();form.setPadding(dp(18),dp(10),dp(18),dp(10));
        EditText name=new EditText(this);name.setSingleLine();name.setHint("نام حساب");name.setTypeface(regular);name.setText(type.label);
        EditText config=new EditText(this);config.setHint("[Interface] ... [Peer] ...");config.setTypeface(Typeface.MONOSPACE);
        config.setTextDirection(View.TEXT_DIRECTION_LTR);config.setGravity(Gravity.TOP|Gravity.LEFT);config.setMinLines(5);config.setMaxLines(9);
        config.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        config.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(262144)});
        config.setSaveEnabled(false);config.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);if(android.os.Build.VERSION.SDK_INT>=26)config.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        add(form,name);add(form,config);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("افزودن "+type.label+" شخصی").setView(form)
            .setMessage("متن کامل کانفیگ استاندارد WireGuard را وارد کنید. کلید در حافظه خصوصی و رمزنگاری‌شده دستگاه ذخیره می‌شود.")
            .setNegativeButton("لغو",null).setPositiveButton("ذخیره",null).create();
        dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button->{
            if(config.length()==0){config.setError("متن کانفیگ را وارد کنید");return;}
            String title=name.getText().toString();byte[] raw=config.getText().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            config.setText("");dialog.dismiss();
            profileWorker.submit(()->{
                try{
                    wires.add(title,new java.io.ByteArrayInputStream(raw),type);
                    runOnUiThread(()->{if(!destroyed){refresh();message("حساب "+type.label+" اضافه شد؛ آن را انتخاب کنید.");}});
                }catch(Exception|LinkageError e){
                    runOnUiThread(()->{if(!destroyed)message("کانفیگ معتبر نیست یا فرمت آن پشتیبانی نمی‌شود.");});
                }finally{java.util.Arrays.fill(raw,(byte)0);}
            });
        }));
        if(dialog.getWindow()!=null)dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
    }
    private void dispatchConnection(){
        WireService.Session s=WireService.current;
        if(s!=null){s.stop();syncWire();return;}
        if(showingWire){syncWire();return;}
        if(showingRay){try{startService(new Intent(this,RayService.class).setAction("stop"));launchingRayUntil=0;}catch(RuntimeException e){message("قطع V2Ray ممکن نشد");}return;}
        if(!isRunning()&&rayKey()!=null){ray.connect();return;}
        if(isRunning()||!wireSelected()){toggle();return;}
        if(permissionId!=null)return;
        try{
            Intent prompt=android.net.VpnService.prepare(this);
            if(prompt!=null){permissionId=selectedId;startActivityForResult(prompt,ALLOW_WIRE);return;}
            WireService.connect(this,selectedId,effective());syncWire();
        }catch(RuntimeException e){permissionId=null;message("مجوز VPN در دسترس نیست");}
    }
    private void syncWire(){
        WireService.Session s=WireService.current;
        if(s==null){
            if(showingWire){
                showingWire=false;level=openLevel;bytesIn=bytesOut=observedConnectedAt=0;
                refresh();renderState();
            }
            return;
        }
        boolean first=!showingWire;showingWire=true;
        if(!s.id.equals(selectedId)){selectedId=s.id;refresh();}
        ConnectionStatus next=s.confirmed&&!s.stopping?ConnectionStatus.LEVEL_CONNECTED:ConnectionStatus.LEVEL_START;
        boolean changed=first||level!=next||bytesIn!=s.rx||bytesOut!=s.tx||lastWireUp!=s.up||lastWireStopping!=s.stopping;
        level=next;bytesIn=s.rx;bytesOut=s.tx;observedConnectedAt=s.started;
        if(!changed)return;
        lastWireUp=s.up;lastWireStopping=s.stopping;
        renderState();
        if(level!=ConnectionStatus.LEVEL_CONNECTED){
            String text=s.stopping?"در حال قطع اتصال…":s.up?"در انتظار پاسخ سرور":"در حال اتصال…";
            status.setText(text);statusDot.setText("●  "+Protocol.of(selectedId).label);
            if(s.up&&!s.stopping&&!smartBusy()){heroHint.setText("در انتظار نخستین پاسخ WireGuard؛ یک سایت باز کنید.");heroHint.setVisibility(View.VISIBLE);}
        }
    }
    private static final int ALLOW_SMART=103;
    private enum SmartPhase { WAITING, SCANNING, READY, PERMISSION, PREFLIGHT, CONNECTING, STOPPING }
    private static final class SmartRun {
        final android.net.Network network;
        SmartPhase phase=SmartPhase.WAITING;
        long deadline=android.os.SystemClock.elapsedRealtime()+15000,nextHealth,attemptStart,stopNotBefore;
        String detail="در حال آماده‌سازی…",candidate;
        final List<SmartSelector.Ranked> ranked=new ArrayList<>();
        List<String> deferred=new ArrayList<>();
        final Map<String,VpnProfile> open=new LinkedHashMap<>();
        final Set<String> allIds=new LinkedHashSet<>();
        final long waitStarted=android.os.SystemClock.elapsedRealtime();
        int attempts,done,total,rounds,healthAttempts;
        boolean rayDeferred;
        final Set<String> tried=new HashSet<>();
        final EnumSet<Protocol> triedProtocols=EnumSet.noneOf(Protocol.class);
        boolean cancelled,preflightPassed,healthPassed,healthPending,seenEngine,stopBound,stopAck,healthGrace,permissionChecked;
        WireService.Session wire;
        java.util.concurrent.Future<?> task,health;
        android.content.ServiceConnection stopConnection;
        SmartRun(android.net.Network network){this.network=network;}
    }
    private final ExecutorService smartCoordinator=Executors.newSingleThreadExecutor();
    private final ExecutorService smartWorkers=Executors.newFixedThreadPool(SmartSelector.PARALLELISM);
    private SmartRun smart;
    private String smartSessionId;
    private android.net.Network smartCacheNetwork;
    private final android.util.LruCache<ServerLatency.Target,PingSample> smartProbeCache=new android.util.LruCache<>(256);
    private TextView smartAction;
    boolean smartBusy(){return smart!=null;}
    private long smartNow(){return android.os.SystemClock.elapsedRealtime();}
    private boolean knownProfile(String id){
        if(id==null)return false;
        if(id.startsWith("ray:"))return ray.names().containsKey(id);
        if(wireNames.containsKey(id))return true;
        for(VpnProfile p:cachedProfiles)if(id.equals(p.getUUIDString()))return true;
        return false;
    }
    private void transientSelection(String id){
        selectedId=id;selected=null;
        for(VpnProfile p:cachedProfiles)if(p.getUUIDString().equals(id)){selected=p;break;}
        serverSignature=null;renderServers();renderState();
    }
    private void restoreManualSelection(){
        String id=getPreferences(MODE_PRIVATE).getString("selected",null);
        transientSelection(knownProfile(id)?id:null);
    }
    private void startSmart(){
        if(smart!=null){cancelSmart();return;}
        if(vpnActive()||permissionId!=null||ray.permissionPending()||queuedConnectId!=null||
                SmartHealth.hasVisibleVpn(this)){message("ابتدا اتصال فعلی را قطع کنید.");return;}
        android.net.Network network=SmartHealth.active(this);
        if(network==null){message("اینترنت در دسترس نیست.");return;}
        if(smartSessionId!=null){smartSessionId=null;restoreManualSelection();}
        if(!network.equals(smartCacheNetwork)){smartProbeCache.evictAll();smartCacheNetwork=network;}
        smart=new SmartRun(network);stopMeasurements();showTab(0);updateControls();smartTick();
    }
    private boolean sameUnderlying(SmartRun r){return r.network.equals(SmartHealth.active(this));}
    private void beginSmartScan(SmartRun r){
        for(VpnProfile p:cachedProfiles)r.open.put(p.getUUIDString(),p);
        r.allIds.addAll(r.open.keySet());r.allIds.addAll(ray.names().keySet());r.allIds.addAll(wireNames.keySet());
        r.rayDeferred=!ray.loaded();
        if(r.allIds.isEmpty()){finishSmart(r,"هیچ کانفیگی وارد نشده است.",false);return;}
        r.deferred=new ArrayList<>(r.allIds);r.total=r.allIds.size();beginSmartWindow(r);
    }
    private void addLateRay(SmartRun r){
        if(!r.rayDeferred||!ray.loaded())return;
        r.rayDeferred=false;
        for(String id:ray.names().keySet())if(r.allIds.add(id))r.deferred.add(id);
        r.total=r.allIds.size();
    }
    private void beginSmartWindow(SmartRun r){
        addLateRay(r);
        if(r.deferred.isEmpty()||r.rounds>=SmartSelector.MAX_SCAN_ROUNDS){r.phase=SmartPhase.READY;return;}
        List<String> ids=new ArrayList<>(r.deferred);
        r.rounds++;r.phase=SmartPhase.SCANNING;r.detail="سنجش سریع "+r.done+" از "+r.total;
        final int completed=r.done;
        final int round=r.rounds;
        String preferred=getPreferences(MODE_PRIVATE).getString("smart_last_success",null);
        // Share DNS/endpoint measurements across equivalent profiles. The cache is short-lived and scoped to the same Android network.
        java.util.concurrent.ConcurrentHashMap<ServerLatency.Target,java.util.concurrent.FutureTask<ServerLatency.Result>> samples=new java.util.concurrent.ConcurrentHashMap<>();
        r.task=smartCoordinator.submit(()->{
            try{
                SmartSelector.Window result=SmartSelector.scanFast(ids,preferred,smartWorkers,id->{
                    ServerLatency.Target target=id.startsWith("ray:")?ray.target(id):endpoint(id,r.open.get(id));
                    if(target==null)return null;
                    PingSample recent=smartProbeCache.get(target);
                    if(recent!=null&&recent.result!=null&&recent.result.ms>0&&smartNow()-recent.timestamp<15000)return recent.result;
                    java.util.concurrent.FutureTask<ServerLatency.Result> candidate=new java.util.concurrent.FutureTask<>(()->ServerLatency.measure(target.host,target.port));
                    java.util.concurrent.FutureTask<ServerLatency.Result> shared=samples.putIfAbsent(target,candidate);
                    if(shared==null){shared=candidate;shared.run();}
                    ServerLatency.Result measured=shared.get();
                    if(measured!=null&&measured.ms>0&&!Thread.currentThread().isInterrupted()&&r.network.equals(SmartHealth.active(getApplicationContext())))
                        smartProbeCache.put(target,new PingSample(measured));
                    return measured;
                },(done,total)->{
                    if(done==total||done%Math.max(1,total/40)==0)runOnUiThread(()->{
                        if(smart!=r||destroyed||r.phase!=SmartPhase.SCANNING||r.rounds!=round)return;
                        r.detail="سنجش "+(completed+done)+" از "+r.total+" کانفیگ";showSmartControls();
                    });
                });
                runOnUiThread(()->{
                    if(smart!=r||destroyed||r.phase!=SmartPhase.SCANNING||r.rounds!=round)return;
                    for(SmartSelector.Ranked item:result.ranked)pingCache.put(item.id,new PingSample(item.sample));
                    r.ranked.addAll(result.ranked);SmartSelector.sort(r.ranked);r.done=r.ranked.size();
                    r.deferred=new ArrayList<>(result.deferred);addLateRay(r);
                    r.phase=SmartPhase.READY;r.deadline=smartNow()+12000;r.detail="یافتن سریع‌ترین گزینه از "+r.done+" نتیجه…";
                    updateControls();smartTick();
                });
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
            catch(Exception|LinkageError e){runOnUiThread(()->{if(smart==r&&!destroyed)finishSmart(r,"سنجش ناموفق بود؛ دوباره تلاش کنید.",false);});}
        });
        updateControls();
    }
    private void nextSmart(SmartRun r){
        if(smart!=r||!timerVisible)return;
        if(r.cancelled){finishSmart(r,"اتصال هوشمند لغو شد.",false);return;}
        if(!sameUnderlying(r)){finishSmart(r,"شبکه تغییر کرده است؛ اتصال هوشمند را دوباره بزنید.",false);return;}
        if(autoIran&&!catalogReady){
            if(!catalogLoading)loadAppCatalog();
            r.detail="در حال آماده‌سازی تقسیم تونل…";updateControls();
            if(smartNow()>=r.deadline)finishSmart(r,"فهرست اولیه برنامه‌ها آماده نشد.",false);
            return;
        }
        if(vpnActive()||SmartHealth.hasVisibleVpn(this)){finishSmart(r,"اتصال دیگری هنوز فعال است.",false);return;}
        if(r.attempts>=SmartSelector.MAX_ATTEMPTS){
            finishSmart(r,"اتصال قابل تأیید پیدا نشد؛ انتخاب دستی همچنان در دسترس است.",false);return;
        }
        addLateRay(r);
        for(SmartSelector.Ranked next:r.ranked)if(!knownProfile(next.id))r.tried.add(next.id);
        SmartSelector.Ranked item=SmartSelector.next(r.ranked,r.tried,r.triedProtocols,r.attempts);
        // A new scan window is only required when the current shortlist has no responsive remaining endpoint.
        if((item==null||item.confidence()!=0)&&!r.deferred.isEmpty()&&r.rounds<SmartSelector.MAX_SCAN_ROUNDS){beginSmartWindow(r);return;}
        if(item==null){finishSmart(r,"اتصال قابل تأیید پیدا نشد؛ انتخاب دستی همچنان در دسترس است.",false);return;}
        try{
            Intent permission=android.net.VpnService.prepare(this);
            if(permission!=null&&r.permissionChecked){finishSmart(r,"مجوز VPN تغییر کرد؛ دوباره تلاش کنید.",false);return;}
            if(permission!=null){r.phase=SmartPhase.PERMISSION;r.detail="در انتظار مجوز VPN";updateControls();startActivityForResult(permission,ALLOW_SMART);return;}
        }catch(RuntimeException e){finishSmart(r,"مجوز VPN در دسترس نیست.",false);return;}
        r.permissionChecked=true;
        if(lastLaunch!=0&&smartNow()-lastLaunch<1500)return;
        r.candidate=item.id;r.tried.add(item.id);r.triedProtocols.add(Protocol.of(item.id));r.attempts++;r.preflightPassed=false;r.healthPassed=false;r.healthPending=false;r.healthGrace=false;r.seenEngine=false;r.wire=null;r.nextHealth=0;r.healthAttempts=0;
        Protocol type=Protocol.of(r.candidate);
        transientSelection(r.candidate);
        r.detail="تلاش "+r.attempts+" · "+type.label+(item.sample!=null&&item.sample.ms>0?" · "+item.sample.ms+" ms":"");
        if(type==Protocol.V2RAY){
            r.phase=SmartPhase.PREFLIGHT;r.deadline=smartNow()+6500;
            r.task=smartCoordinator.submit(()->{
                boolean passed=false;
                try{
                    Bundle b=getContentResolver().call(RayProvider.uri(this),"smartProbe",r.candidate.substring(4),null);
                    passed=b!=null&&b.getBoolean("ok");
                }catch(RuntimeException ignored){}
                final boolean result=passed;
                runOnUiThread(()->{
                    if(smart!=r||r.phase!=SmartPhase.PREFLIGHT||destroyed)return;
                    if(!result){r.phase=SmartPhase.READY;r.deadline=smartNow()+15000;r.detail="آزمایش V2Ray ناموفق؛ گزینه بعدی…";updateControls();smartTick();return;}
                    r.preflightPassed=true;launchSmartCandidate(r);
                });
            });
            updateControls();
        }else launchSmartCandidate(r);
    }
    private void launchSmartCandidate(SmartRun r){
        if(smart!=r||!timerVisible||destroyed)return;
        if(!knownProfile(r.candidate)||!sameUnderlying(r)||vpnActive()||SmartHealth.hasVisibleVpn(this)){
            finishSmart(r,"شبکه یا سرور تغییر کرده است؛ دوباره تلاش کنید.",false);return;
        }
        r.phase=SmartPhase.CONNECTING;r.attemptStart=smartNow();
        Protocol kind=Protocol.of(r.candidate);
        r.deadline=r.attemptStart+(kind==Protocol.OPENVPN?11500:kind==Protocol.V2RAY?7000:8500);
        try{
            switch(Protocol.of(r.candidate)){
                case V2RAY:launchRay(r.candidate.substring(4));break;
                case WIREGUARD:case WARP:
                    WireService.connect(this,r.candidate,effective());r.wire=WireService.current;syncWire();if(r.wire==null)stopSmartAttempt(r,false);break;
                case OPENVPN:connect();break;
            }
        }catch(RuntimeException e){stopSmartAttempt(r,false);return;}
        updateControls();
    }
    private void healthSmart(SmartRun r){
        if(!r.healthGrace){r.healthGrace=true;r.deadline=Math.max(r.deadline,smartNow()+3600);}
        if(r.healthPending||r.healthPassed||smartNow()<r.nextHealth)return;
        r.healthPending=true;r.nextHealth=smartNow()+500;final boolean alternate=r.healthAttempts++%2==1;
        r.health=smartWorkers.submit(()->{
            boolean passed=SmartHealth.verify(getApplicationContext(),alternate);
            runOnUiThread(()->{
                if(smart!=r||r.phase!=SmartPhase.CONNECTING||destroyed)return;
                r.healthPending=false;r.healthPassed=passed;smartTick();
            });
        });
    }
    private void stopSmartAttempt(SmartRun r,boolean cancelled){
        if(smart!=r)return;
        r.cancelled|=cancelled;
        if(r.phase==SmartPhase.STOPPING){updateControls();return;}
        if(r.health!=null)r.health.cancel(true);
        r.phase=SmartPhase.STOPPING;r.stopNotBefore=smartNow()+350;r.deadline=smartNow()+6500;r.stopAck=false;
        r.detail=r.cancelled?"در حال لغو اتصال…":"قطع گزینه ناموفق؛ آماده تلاش بعدی…";
        Protocol type=Protocol.of(r.candidate);
        if(type.encrypted()){
            WireService.Session session=WireService.current;
            if(session!=null&&session.id.equals(r.candidate))session.stop();
        }else if(type==Protocol.V2RAY){
            if(showingRay)try{startService(new Intent(this,RayService.class).setAction("stop"));launchingRayUntil=0;}catch(RuntimeException ignored){}
        }else{
            // Same internal service interface used by the upstream DisconnectVPN activity.
            r.stopConnection=new android.content.ServiceConnection(){
                public void onServiceConnected(android.content.ComponentName name,android.os.IBinder binder){
                    if(smart!=r||r.phase!=SmartPhase.STOPPING)return;
                    try{
                        ProfileManager.setConnectedVpnProfileDisconnected(JavanHomeActivity.this);
                        de.blinkt.openvpn.core.IOpenVPNServiceInternal.Stub.asInterface(binder).stopVPN(false);r.stopAck=true;
                    }catch(Exception ignored){}
                }
                public void onServiceDisconnected(android.content.ComponentName name){}
            };
            Intent stop=new Intent(this,de.blinkt.openvpn.core.OpenVPNService.class).setAction(de.blinkt.openvpn.core.OpenVPNService.START_SERVICE);
            try{r.stopBound=bindService(stop,r.stopConnection,Context.BIND_AUTO_CREATE);}catch(RuntimeException ignored){}
        }
        updateControls();
    }
    private void releaseSmart(SmartRun r){
        if(r.task!=null)r.task.cancel(true);
        if(r.health!=null)r.health.cancel(true);
        if(r.stopBound){try{unbindService(r.stopConnection);}catch(RuntimeException ignored){}r.stopBound=false;}
    }
    private void finishSmart(SmartRun r,String text,boolean success){
        if(smart!=r)return;
        releaseSmart(r);smart=null;
        if(success&&r.candidate!=null)getPreferences(MODE_PRIVATE).edit().putString("smart_last_success",r.candidate).apply();
        if(success||vpnActive()||SmartHealth.hasVisibleVpn(this)){smartSessionId=r.candidate;renderState();}
        else {smartSessionId=null;restoreManualSelection();}
        renderState();if(tab==1)measureServers();if(text!=null)message(text);
    }
    private void cancelSmart(){
        SmartRun r=smart;if(r==null)return;
        if(r.phase==SmartPhase.CONNECTING||r.phase==SmartPhase.STOPPING){stopSmartAttempt(r,true);return;}
        r.cancelled=true;finishSmart(r,"اتصال هوشمند لغو شد.",false);
    }
    private void smartTick(){
        if(destroyed||!timerVisible)return;
        SmartRun r=smart;
        if(r==null){
            if(smartSessionId!=null&&!vpnActive()&&!SmartHealth.hasVisibleVpn(this)){smartSessionId=null;restoreManualSelection();}
            return;
        }
        long now=smartNow();
        switch(r.phase){
            case WAITING:
                if(!sameUnderlying(r)){finishSmart(r,"شبکه تغییر کرد.",false);return;}
                if(!ray.loaded()){
                    boolean others=!cachedProfiles.isEmpty()||!wireNames.isEmpty();
                    if(ray.loading()&&(now-r.waitStarted<750||!others&&now-r.waitStarted<3500))return;
                    if(!others){finishSmart(r,"فهرست V2Ray آماده نشد؛ دوباره تلاش کنید.",false);return;}
                }
                beginSmartScan(r);break;
            case SCANNING:
                if(!sameUnderlying(r))finishSmart(r,"شبکه تغییر کرد؛ سنجش را دوباره آغاز کنید.",false);
                break;
            case READY:nextSmart(r);break;
            case PERMISSION:break;
            case PREFLIGHT:
                if(!sameUnderlying(r)||now>=r.deadline){
                    finishSmart(r,"سنجش V2Ray متوقف شد؛ دوباره تلاش کنید.",false);
                }else if(r.preflightPassed)launchSmartCandidate(r);
                break;
            case CONNECTING:
                Protocol type=Protocol.of(r.candidate);
                if(type.encrypted()){
                    WireService.Session w=WireService.current;
                    if(r.wire!=null&&r.wire.userStopped){stopSmartAttempt(r,true);return;}
                    if(w!=null&&w.id.equals(r.candidate)){
                        r.seenEngine=true;
                        if(w.up&&!w.stopping)healthSmart(r);
                        if(w.confirmed&&r.healthPassed&&!w.stopping){finishSmart(r,"اتصال هوشمند برقرار شد: "+type.label,true);return;}
                    }else if(r.seenEngine){stopSmartAttempt(r,false);return;}
                }else if(type==Protocol.V2RAY){
                    if(showingRay&&observedConnectedAt>0&&r.candidate.equals(selectedId)){r.seenEngine=true;healthSmart(r);if(r.healthPassed){finishSmart(r,"اتصال هوشمند برقرار شد: V2Ray",true);return;}}
                    if(r.seenEngine&&!showingRay){stopSmartAttempt(r,false);return;}
                }else{
                    long manualStop=getSharedPreferences("javan_smart_control",MODE_PRIVATE).getLong("manual_stop",0);
                    if(manualStop>=r.attemptStart){finishSmart(r,"اتصال هوشمند با انتخاب کاربر پایان یافت.",false);return;}
                    boolean ours=r.candidate.equals(activeId)||r.candidate.equals(VpnStatus.getLastConnectedVPNProfile());
                    if(ours&&(isBusy()||level==ConnectionStatus.LEVEL_CONNECTED))r.seenEngine=true;
                    if(ours&&level==ConnectionStatus.LEVEL_CONNECTED){healthSmart(r);if(r.healthPassed){finishSmart(r,"اتصال هوشمند برقرار شد: OpenVPN",true);return;}}
                    if(r.seenEngine&&(level==ConnectionStatus.LEVEL_AUTH_FAILED||level==ConnectionStatus.LEVEL_NOTCONNECTED)){stopSmartAttempt(r,false);return;}
                }
                if(now>=r.deadline)stopSmartAttempt(r,false);
                break;
            case STOPPING:
                if(Protocol.of(r.candidate)==Protocol.OPENVPN&&getSharedPreferences("javan_smart_control",MODE_PRIVATE).getLong("manual_stop",0)>=r.attemptStart)r.cancelled=true;
                if(r.wire!=null&&r.wire.userStopped)r.cancelled=true;
                // Do not start another VPN until the previous engine and Android VPN have stopped.
                if(now>=r.stopNotBefore&&!vpnActive()&&!SmartHealth.hasVisibleVpn(this)&&(Protocol.of(r.candidate)!=Protocol.OPENVPN||r.stopAck)){
                    if(r.stopBound){try{unbindService(r.stopConnection);}catch(RuntimeException ignored){}r.stopBound=false;}
                    if(r.cancelled){finishSmart(r,"اتصال هوشمند لغو شد.",false);return;}
                    r.phase=SmartPhase.READY;r.deadline=now+15000;r.detail="در حال انتخاب گزینه بعدی…";updateControls();
                }else if(now>=r.deadline){finishSmart(r,"قطع اتصال قبلی تأیید نشد؛ ابتدا آن را دستی قطع کنید.",false);}
                break;
        }
    }
    private void showSmartControls(){
        if(smartAction==null)return;
        SmartRun r=smart;
        smartAction.setEnabled(r!=null||!vpnActive()&&permissionId==null&&!ray.permissionPending()&&queuedConnectId==null);
        smartAction.setAlpha(smartAction.isEnabled()?1f:.6f);
        smartAction.setText(r!=null?"لغو هوشمند":smartSessionId!=null&&vpnActive()?"هوشمند فعال":"اتصال هوشمند");
        if(smartProgress!=null)smartProgress.setVisibility(r==null?View.GONE:View.VISIBLE);
        if(r==null)return;
        connectAction.setEnabled(false);connectAction.setAlpha(.6f);
        status.setText(r.phase==SmartPhase.SCANNING?"سنجش هوشمند سرورها":"اتصال هوشمند");
        status.setTextColor(Color.WHITE);statusDot.setText("●  هوشمند");statusDot.setTextColor(AMBER);statusDot.setBackground(shape(0xffFFF1DB,20));
        heroHint.setText(r.detail);heroHint.setVisibility(View.VISIBLE);
    }

    private final java.util.concurrent.ThreadPoolExecutor pingPool=new java.util.concurrent.ThreadPoolExecutor(
            12,12,0,java.util.concurrent.TimeUnit.MILLISECONDS,new java.util.concurrent.LinkedBlockingQueue<>());
    private static final long PING_TTL=30000;
    private static final class PingSample {
        final ServerLatency.Result result;final long timestamp;
        PingSample(ServerLatency.Result result){this.result=result;timestamp=android.os.SystemClock.elapsedRealtime();}
        boolean fresh(){return android.os.SystemClock.elapsedRealtime()-timestamp<PING_TTL;}
    }
    private final android.util.LruCache<String,PingSample> pingCache=new android.util.LruCache<>(128);
    private final android.util.LruCache<String,ServerLatency.Target> wireEndpoints=new android.util.LruCache<>(128);
    private final ExecutorService profileWorker=Executors.newSingleThreadExecutor();
    private final List<java.util.concurrent.Future<?>> pingTasks=new ArrayList<>();
    private final Map<String,TextView> badges=new LinkedHashMap<>();
    private final Map<String,VpnProfile> visibleOvpn=new HashMap<>();
    private int pingGeneration, serverPage, restorePage=-1, rowsPerPage=4;
    private LinearLayout pager;
    private TextView ovpnTab,wireTab,warpTab,importButton,pasteButton,pageLabel,previousPage,nextPage;
    private Protocol browseProtocol=Protocol.OPENVPN,importProtocol=Protocol.WIREGUARD;
    private final Runnable pingCycle=this::measureServers;

    private void stopMeasurements(){
        ++pingGeneration;
        timerHandler.removeCallbacks(pingCycle);
        for(java.util.concurrent.Future<?> task:pingTasks)task.cancel(true);
        pingTasks.clear();pingPool.purge();
    }
    private void drawPing(TextView badge,ServerLatency.Result sample){
        long ms=sample==null?-1:sample.ms;
        int color=ms<0?MUTED:ms<100?GREEN:ms<200?AMBER:RED;
        badge.setTextColor(color);badge.setBackground(shape(0x14000000|(color&0xffffff),11));
        badge.setText(ms<0?"بی‌پاسخ":ms+" ms"+(sample.tcp?" ᵀ":""));
        badge.setContentDescription(ms<0?"پاسخ پینگ دریافت نشد؛ معیار اتصال VPN نیست":(sample.tcp?"TCP":"ICMP")+" "+ms+" میلی‌ثانیه");
    }
    private ServerLatency.Target endpoint(String id,VpnProfile profile) throws Exception {
        if(profile==null){
            ServerLatency.Target cached=wireEndpoints.get(id);if(cached!=null)return cached;
            for(var peer:wires.read(id,Collections.emptySet()).getPeers()){
                if(peer.getEndpoint().isPresent()&&!peer.getAllowedIps().isEmpty()){
                    ServerLatency.Target e=new ServerLatency.Target(peer.getEndpoint().get().getHost(),0);wireEndpoints.put(id,e);return e;
                }
            }
        }else if(profile.mConnections!=null){
            for(var remote:profile.mConnections){
                if(remote==null||!remote.mEnabled)continue;
                int port=0;
                if(!remote.mUseUdp)try{port=Integer.parseInt(remote.mServerPort);}catch(NumberFormatException ignored){}
                return new ServerLatency.Target(remote.mServerName,port);
            }
        }
        return null;
    }
    private void measureServers(){
        stopMeasurements();
        if(!timerVisible||tab!=1||badges.isEmpty()||smartBusy()||SmartHealth.isVpn(this,SmartHealth.active(this)))return;
        if(isBusy()||queuedConnectId!=null){timerHandler.postDelayed(pingCycle,1500);return;}
        final int generation=pingGeneration;
        for(Map.Entry<String,TextView> item:badges.entrySet()){
            String id=item.getKey();TextView badge=item.getValue();VpnProfile profile=visibleOvpn.get(id);
            PingSample cached=pingCache.get(id);
            if(cached!=null){drawPing(badge,cached.result);if(cached.fresh())continue;}
            else {badge.setText("سنجش…");badge.setTextColor(MUTED);}
            pingTasks.add(pingPool.submit(()->{
                ServerLatency.Result result=null;
                try{
                    if(id.startsWith("ray:"))result=ray.ping(id);
                    else {
                        ServerLatency.Target e=endpoint(id,profile);
                        if(Thread.currentThread().isInterrupted())return;
                        if(e!=null)result=ServerLatency.measure(e.host,e.port);
                    }
                }catch(InterruptedException interrupted){Thread.currentThread().interrupt();return;}
                catch(Exception|LinkageError ignored){}
                final ServerLatency.Result sample=result;
                runOnUiThread(()->{
                    if(destroyed||generation!=pingGeneration)return;
                    pingCache.put(id,new PingSample(sample));drawPing(badge,sample);
                });
            }));
        }
        timerHandler.postDelayed(pingCycle,60000);
    }
    private void changeProtocol(Protocol protocol){
        if(browseProtocol==protocol)return;
        browseProtocol=protocol;serverPage=0;renderServers();
    }
    private void styleTab(TextView button,String title,int count,boolean active){
        button.setText(title+"\n"+count);button.setSelected(active);
        button.setBackground(active?gradient(BLUE,0xff287A57,15):ripple(Color.TRANSPARENT,15));
        button.setTextColor(active?Color.WHITE:MUTED);
        button.setElevation(active?dp(2):0);
    }
    private String warpTeam(){return getPreferences(MODE_PRIVATE).getString("warp_org_team","");}
    private void updateWarpCard(){
        if(warpOrganizationCard==null)return;
        warpOrganizationCard.setVisibility(browseProtocol==Protocol.WARP?View.VISIBLE:View.GONE);
        String team=warpTeam();warpOrganizationName.setText(team.isEmpty()?"ورود با نام سازمان":team+" · برنامه رسمی");
    }
    private void showWarpOrganization(){
        if(smartBusy()||vpnActive()||permissionId!=null||ray.permissionPending()||queuedConnectId!=null){message("ابتدا اتصال جوان را قطع کنید.");return;}
        EditText team=new EditText(this);team.setSingleLine(true);team.setTextDirection(View.TEXT_DIRECTION_LTR);
        team.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);
        team.setHint("team-name");team.setText(warpTeam());team.selectAll();
        LinearLayout box=stack();box.setPadding(dp(22),dp(12),dp(22),dp(4));
        add(box,label("نام تیم یا نشانی cloudflareaccess.com را وارد کنید. ورود و اتصال در Cloudflare One Agent انجام می‌شود.",13,TEXT,false));gap(box,12);add(box,team);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("WARP سازمانی").setView(box).setNegativeButton("لغو",null).setPositiveButton("ورود و اتصال",null).create();
        dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String valid=WarpOrganization.normalize(team.getText().toString());
            if(valid==null){team.setError("نام یا نشانی معتبر سازمان را وارد کنید.");return;}
            getPreferences(MODE_PRIVATE).edit().putString("warp_org_team",valid).apply();updateWarpCard();dialog.dismiss();
            openWarpOrganization(valid);
        });
    }
    private void openWarpOrganization(String team){
        if(smartBusy()||vpnActive()){message("ابتدا اتصال جوان را قطع کنید.");return;}
        Intent enrollment=new Intent(Intent.ACTION_VIEW,Uri.parse(WarpOrganization.enrollment(team)))
                .setPackage(WarpOrganization.PACKAGE).addCategory(Intent.CATEGORY_BROWSABLE);
        try{startActivity(enrollment);return;}catch(android.content.ActivityNotFoundException ignored){}
        Intent launch=getPackageManager().getLaunchIntentForPackage(WarpOrganization.PACKAGE);
        if(launch!=null){message("نام سازمان را در برنامه رسمی وارد کنید.");startActivity(launch);return;}
        new AlertDialog.Builder(this).setTitle("نصب Cloudflare One Agent")
                .setMessage("برای اتصال سازمانی، برنامه رسمی Cloudflare One Agent لازم است.")
                .setNegativeButton("بعداً",null).setPositiveButton("فروشگاه",(d,w)->{
                    try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(WarpOrganization.STORE)));}
                    catch(android.content.ActivityNotFoundException e){message("مرورگر یا فروشگاه در دسترس نیست.");}
                }).show();
    }
    private void locations(){
        boolean shortScreen=getResources().getConfiguration().screenHeightDp<480;
        LinearLayout title=horizontal();
        fill(title,label("سرورها",22,TEXT,true));
        TextView retry=centered("↻  سنجش پینگ",12,BLUE,true);
        retry.setBackground(ripple(BLUE_SOFT,14));
        retry.setOnClickListener(v->{
            for(String id:badges.keySet())pingCache.remove(id);
            for(TextView b:badges.values()){b.setText("");b.setTextColor(MUTED);b.setBackground(shape(PANEL,11));}
            measureServers();
        });
        title.addView(retry,new LinearLayout.LayoutParams(dp(114),dp(40)));
        if(!shortScreen){add(body,title);gap(body,8);}
        LinearLayout tabs=horizontal();tabs.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        tabs.setBackground(outlined(0xffE5EFEA,18));pad(tabs,4);
        ovpnTab=centered("OpenVPN",11,BLUE,true);rayTab=centered("V2Ray",11,BLUE,true);wireTab=centered("WireGuard",11,BLUE,true);warpTab=centered("WARP",11,BLUE,true);
        ovpnTab.setOnClickListener(v->changeProtocol(Protocol.OPENVPN));
        rayTab.setOnClickListener(v->changeProtocol(Protocol.V2RAY));
        wireTab.setOnClickListener(v->changeProtocol(Protocol.WIREGUARD));
        warpTab.setOnClickListener(v->changeProtocol(Protocol.WARP));
        for(TextView button:new TextView[]{ovpnTab,rayTab,wireTab,warpTab}){
            button.setMaxLines(2);button.setEllipsize(TextUtils.TruncateAt.END);button.setTextDirection(View.TEXT_DIRECTION_LTR);button.setFocusable(true);
            tabs.addView(button,new LinearLayout.LayoutParams(0,dp(shortScreen?39:48),1));
        }
        add(body,tabs);gap(body,shortScreen?4:10);
        warpOrganizationCard=horizontal();warpOrganizationCard.setBackground(glassRipple(17));warpOrganizationCard.setPadding(dp(10),dp(6),dp(10),dp(6));warpOrganizationCard.setFocusable(true);
        NavIcon cloud=new NavIcon(11,GREEN);cloud.setBackground(shape(BLUE_SOFT,11));warpOrganizationCard.addView(cloud,new LinearLayout.LayoutParams(dp(35),dp(35)));spacer(warpOrganizationCard,10);
        LinearLayout orgText=stack();add(orgText,label("Cloudflare One · WARP سازمانی",13,TEXT,true));warpOrganizationName=label("",11,MUTED,false);warpOrganizationName.setSingleLine(true);warpOrganizationName.setEllipsize(TextUtils.TruncateAt.END);add(orgText,warpOrganizationName);fill(warpOrganizationCard,orgText);
        warpOrganizationCard.addView(centered("‹",23,GREEN,true));warpOrganizationCard.setOnClickListener(v->showWarpOrganization());add(body,warpOrganizationCard);updateWarpCard();
        importButton=centered("",14,BLUE,true);importButton.setBackground(ripple(BLUE_SOFT,14));
        importButton.setOnClickListener(v->{
            if(smartBusy()){message("ابتدا اتصال هوشمند را لغو کنید.");return;}
            if(browseProtocol==Protocol.V2RAY)ray.menu();
            else if(browseProtocol.encrypted()){
                importProtocol=browseProtocol;
                startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),PICK_WIRE);
            }else pickProfile();
        });
        pasteButton=centered("درج متن",13,BLUE,true);pasteButton.setBackground(ripple(BLUE_SOFT,14));
        pasteButton.setOnClickListener(v->{if(smartBusy())message("ابتدا اتصال هوشمند را لغو کنید.");else pasteWire(browseProtocol);});
        LinearLayout imports=horizontal();imports.addView(importButton,new LinearLayout.LayoutParams(0,dp(shortScreen?40:48),1));
        spacer(imports,6);imports.addView(pasteButton,new LinearLayout.LayoutParams(dp(82),dp(shortScreen?40:48)));
        add(body,imports);
        TextView instruction=label("سرور را انتخاب کنید، سپس اتصال را بزنید. ᵀ = سنجش TCP",11,MUTED,false);
        if(!shortScreen){gap(body,6);add(body,instruction);}
        gap(body,shortScreen?4:10);
        LinearLayout space=stack();body.addView(space,new LinearLayout.LayoutParams(-1,0,1));
        serverRows=stack();space.addView(serverRows,new LinearLayout.LayoutParams(-1,0,1));
        pager=horizontal();previousPage=centered("قبلی",13,BLUE,true);
        nextPage=centered("بعدی",13,BLUE,true);pageLabel=centered("",12,MUTED,true);
        previousPage.setOnClickListener(v->{serverPage--;renderServers();});
        nextPage.setOnClickListener(v->{serverPage++;renderServers();});
        for(TextView t:new TextView[]{previousPage,pageLabel,nextPage}){
            if(t!=pageLabel)t.setBackground(ripple(BLUE_SOFT,13));
            pager.addView(t,new LinearLayout.LayoutParams(0,dp(40),1));
        }
        add(space,pager);
        space.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(b-t!=ob-ot&&b>t)renderServers();
        });
        serverSpace=space;
    }
    private LinearLayout serverSpace;
    private void renderServers(){
        if(serverRows==null)return;
        updateWarpCard();
        int available=serverSpace.getHeight();
        int rowHeight=dp(76+Math.max(0,getResources().getConfiguration().fontScale-1)*24);
        Map<String,String> labels=new LinkedHashMap<>();
        Map<String,VpnProfile> profiles=new HashMap<>();
        if(browseProtocol==Protocol.V2RAY)labels.putAll(ray.names());
        else if(browseProtocol.encrypted()){
            List<String> ids=new ArrayList<>(wireNames.keySet());
            ids.sort(Comparator.comparing(wireNames::get,String.CASE_INSENSITIVE_ORDER));
            for(String id:ids)if(Protocol.of(id)==browseProtocol)labels.put(id,wireNames.get(id));
        }else for(VpnProfile p:cachedProfiles){
            labels.put(p.getUUIDString(),p.mName);profiles.put(p.getUUIDString(),p);
        }
        boolean paged=labels.size()>Math.max(1,available/rowHeight);
        rowsPerPage=Math.max(1,(available-(paged?dp(40):0))/rowHeight);
        int pagesCount=Math.max(1,(labels.size()+rowsPerPage-1)/rowsPerPage);
        if(restorePage>=0&&available>0&&timerVisible){serverPage=restorePage;restorePage=-1;}
        serverPage=Math.max(0,Math.min(pagesCount-1,serverPage));
        String signature=browseProtocol+"|"+serverPage+"|"+available+"|"+selectedId+"|"+labels+"|"+cachedProfiles.size()+"|"+wireNames.size()+"|"+ray.names().size();
        if(signature.equals(serverSignature))return;
        serverSignature=signature;
        int wireCount=0,warpCount=0;
        for(String id:wireNames.keySet())if(Protocol.of(id)==Protocol.WARP)warpCount++;else wireCount++;
        styleTab(ovpnTab,"OpenVPN",cachedProfiles.size(),browseProtocol==Protocol.OPENVPN);
        styleTab(rayTab,"V2Ray",ray.names().size(),browseProtocol==Protocol.V2RAY);
        styleTab(wireTab,"WireGuard",wireCount,browseProtocol==Protocol.WIREGUARD);
        styleTab(warpTab,"WARP",warpCount,browseProtocol==Protocol.WARP);
        importButton.setText(browseProtocol==Protocol.V2RAY?"＋  افزودن لینک یا اشتراک":browseProtocol.encrypted()?"＋  افزودن فایل .conf":"＋  افزودن فایل .ovpn");
        pasteButton.setVisibility(browseProtocol.encrypted()?View.VISIBLE:View.GONE);
        pager.setVisibility(pagesCount>1?View.VISIBLE:View.GONE);
        pageLabel.setText((serverPage+1)+" از "+pagesCount);
        previousPage.setEnabled(serverPage>0);nextPage.setEnabled(serverPage+1<pagesCount);
        previousPage.setAlpha(previousPage.isEnabled()?1f:.38f);nextPage.setAlpha(nextPage.isEnabled()?1f:.38f);
        serverRows.removeAllViews();badges.clear();visibleOvpn.clear();
        if(labels.isEmpty()){
            TextView empty=centered(browseProtocol==Protocol.WARP?"فایل .conf برای اتصال داخلی؛ ورود سازمانی از کارت بالا.":browseProtocol==Protocol.V2RAY?"لینک VLESS، VMess، Trojan، Shadowsocks یا اشتراک را اضافه کنید.":"هنوز حسابی در این سربرگ ندارید",12,MUTED,false);
            empty.setPadding(dp(12),dp(5),dp(12),dp(5));
            empty.setBackground(glass(18));serverRows.addView(empty,new LinearLayout.LayoutParams(-1,dp(68)));
        }
        int start=serverPage*rowsPerPage,index=0;
        for(Map.Entry<String,String> entry:labels.entrySet()){
            if(index++<start)continue;
            if(index>start+rowsPerPage)break;
            String id=entry.getKey();
            if(browseProtocol==Protocol.OPENVPN)visibleOvpn.put(id,profiles.get(id));
            serverCard(id,entry.getValue(),Math.min(rowHeight,Math.max(dp(56),available-(paged?dp(40):0))));
        }
        measureServers();
    }
    private void serverCard(String id,String name,int height){
        int separator=id.startsWith("ray:")?name.indexOf("  ·  "):-1;
        String kind=separator<0?null:name.substring(0,separator);
        CountryParser.Country country=CountryParser.parse(separator<0?name:name.substring(separator+5));
        boolean chosen=id.equals(selectedId);
        LinearLayout row=horizontal();row.setPadding(dp(9),0,dp(7),0);
        GradientDrawable bg=chosen?gradient(0xffDDF3E8,0xffFFFFFF,18):glass(18);
        bg.setStroke(chosen?dp(1.5f):1,chosen?BLUE:BORDER);
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(0x17205D45),bg,shape(Color.WHITE,18)));
        row.setElevation(chosen?dp(2):dp(1));
        row.setSelected(chosen);row.setFocusable(true);
        row.setOnClickListener(v->selectProfile(id));
        row.addView(flagTile(country.flag),new LinearLayout.LayoutParams(dp(42),dp(42)));
        spacer(row,8);
        LinearLayout text=stack();
        TextView title=label(country.name,15,chosen?BLUE:TEXT,true);
        title.setSingleLine();title.setEllipsize(TextUtils.TruncateAt.END);title.setGravity(Gravity.RIGHT);add(text,title);
        if(kind!=null||!country.code.isEmpty()){
            TextView raw=label(kind==null?country.raw:country.code.isEmpty()?kind:kind+" · "+country.raw,11,MUTED,false);
            raw.setSingleLine();raw.setEllipsize(TextUtils.TruncateAt.MIDDLE);raw.setGravity(Gravity.RIGHT);
            raw.setTextDirection(View.TEXT_DIRECTION_LTR);gap(text,3);add(text,raw);
        }
        fill(row,text);spacer(row,5);
        TextView badge=centered("",12,MUTED,true);badge.setTextDirection(View.TEXT_DIRECTION_LTR);
        badge.setSingleLine();badge.setBackground(shape(PANEL,11));badges.put(id,badge);
        row.addView(badge,new LinearLayout.LayoutParams(dp(74),dp(31)));
        spacer(row,6);
        TextView check=centered(chosen?"✓":"○",18,chosen?Color.WHITE:MUTED,true);
        check.setTypeface(Typeface.DEFAULT_BOLD);check.setBackground(shape(chosen?BLUE:Color.TRANSPARENT,20));
        row.addView(check,new LinearLayout.LayoutParams(dp(24),dp(24)));
        if(browseProtocol!=Protocol.OPENVPN){
            TextView more=centered("⋮",23,MUTED,true);more.setTypeface(Typeface.DEFAULT_BOLD);
            more.setContentDescription("مدیریت "+country.raw);
            more.setBackground(ripple(Color.TRANSPARENT,14));
            more.setOnClickListener(v->{if(id.startsWith("ray:"))ray.manage(id);else confirmDelete(id,country.raw);});
            row.addView(more,new LinearLayout.LayoutParams(dp(32),dp(48)));
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,height-dp(7));
        lp.bottomMargin=dp(7);serverRows.addView(row,lp);
    }
    private void confirmDelete(String id,String name){
        new AlertDialog.Builder(this).setTitle("حذف حساب "+Protocol.of(id).label+"؟").setMessage(name)
            .setNegativeButton("لغو",null).setPositiveButton("حذف",(dialog,which)->{
                if(smartBusy()||vpnActive()||permissionId!=null||ray.permissionPending()){message("ابتدا اتصال فعلی را قطع کنید.");return;}
                wires.remove(id);pingCache.remove(id);wireEndpoints.remove(id);
                if(id.equals(selectedId)){
                    selectedId=null;queuedConnectId=null;
                    getPreferences(MODE_PRIVATE).edit().remove("selected").apply();
                }
                refresh();
            }).show();
    }
    private TextView flagTile(String flag){TextView v=centered(flag.isEmpty()?"◎":flag,26,TEXT,false);v.setTypeface(Typeface.DEFAULT);v.setBackground(glass(13));v.setTextDirection(View.TEXT_DIRECTION_LTR);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;}
    private boolean isRunning(){return level==ConnectionStatus.LEVEL_CONNECTED||isBusy()||level==ConnectionStatus.LEVEL_VPNPAUSED||level==ConnectionStatus.LEVEL_NONETWORK;}
    private Set<String> effective(){
        // No inventory scan, resource lookup or icon load on the normal connection path.
        if(catalogReady)return displayPlan();
        // Automatic routing has been explicitly disabled before the first snapshot.
        Set<String> installed=new HashSet<>();
        for(String pkg:direct)try{getPackageManager().getApplicationInfo(pkg,0);installed.add(pkg);}
            catch(PackageManager.NameNotFoundException ignored){}
        return IranianAppDetector.effective(direct,Collections.emptySet(),forceVpn,installed,false,getPackageName());
    }
    private void loadPolicy(List<VpnProfile> all){
        if(policyLoaded)return;policyLoaded=true;
        android.content.SharedPreferences prefs=getPreferences(MODE_PRIVATE);
        autoIran=prefs.getBoolean("iran_auto",true);
        direct.addAll(prefs.getStringSet("direct_packages",Collections.emptySet()));
        forceVpn.addAll(prefs.getStringSet("force_vpn",Collections.emptySet()));
        if(!prefs.getBoolean("policy_migrated",false)){
            for(VpnProfile p:all)if(p.mAllowedAppsVpnAreDisallowed&&p.mAllowedAppsVpn!=null)direct.addAll(p.mAllowedAppsVpn);
            savePolicy();
        }
    }
    private void savePolicy(){getPreferences(MODE_PRIVATE).edit().putBoolean("iran_auto",autoIran).putStringSet("direct_packages",new HashSet<>(direct)).putStringSet("force_vpn",new HashSet<>(forceVpn)).putBoolean("policy_migrated",true).apply();}
    private boolean possibleBank(String name){String n=name.toLowerCase(Locale.ROOT);return n.contains("بانک")||n.contains("همراه‌بانک")||n.contains("bank")||n.contains("همراه بانک");}
    // Same published last-known-good snapshot for the UI and the next connection.
    private Set<String> displayPlan(){
        return IranianAppDetector.effective(direct,detectedUi,forceVpn,installedUi,autoIran,getPackageName());
    }
    private void publishCatalog(AppCatalogIndex next){
        boolean changed=catalogIndex!=next&&!next.unchangedFrom(catalogIndex);
        catalogIndex=next;catalog=next.entries;installedUi=next.installed;detectedUi=next.detected;catalogReady=true;
        if(changed)iconCache.evictAll();
        updateControls();filterApps();
    }
    private void loadAppCatalog(){loadAppCatalog(false);}
    private void loadAppCatalog(boolean force){
        if(destroyed)return;
        if(catalogLoading){catalogRefreshAgain=true;forceRefreshAgain|=force;return;}
        final AppCatalogIndex previous=catalogIndex;
        final boolean wasPersisted=catalogPersisted;
        final Set<String> dirty=new HashSet<>(dirtyPackages);dirtyPackages.clear();
        final String locale=getResources().getConfiguration().getLocales().toLanguageTags();
        catalogLoading=true;updateControls();
        catalogTask=catalogWorker.submit(()->{
            try{
                PackageManager pm=getPackageManager();List<AppCatalogIndex.Entry> records=new ArrayList<>();
                // Only enumerate package IDs/timestamps once on cold start or package change.
                // Never resolve labels or run the detector again for an unchanged package.
                for(PackageInfo info:pm.getInstalledPackages(0)){
                    if(Thread.currentThread().isInterrupted())return;
                    ApplicationInfo a=info.applicationInfo;
                    String pkg=info.packageName;
                    if(a==null||pkg.equals(getPackageName()))continue;
                    AppCatalogIndex.Entry cached=force||dirty.contains(pkg)||previous==null?null:
                        previous.reusable(locale,pkg,info.firstInstallTime,info.lastUpdateTime);
                    if(cached!=null){records.add(cached);continue;}
                    boolean launchable=pm.getLaunchIntentForPackage(pkg)!=null;
                    String name=pm.getApplicationLabel(a).toString();
                    IranianAppDetector.Result result=IranianAppDetector.detect(pkg,name,(a.flags&ApplicationInfo.FLAG_SYSTEM)!=0);
                    records.add(new AppCatalogIndex.Entry(pkg,name,launchable,result.iranian,result.bank,
                        result.reason,info.firstInstallTime,info.lastUpdateTime));
                }
                AppCatalogIndex next=new AppCatalogIndex(locale,records);
                if(Thread.currentThread().isInterrupted())return;
                boolean saved=(wasPersisted&&next.unchangedFrom(previous))||catalogStore.write(next);
                runOnUiThread(()->finishCatalog(next,saved));
            }catch(RuntimeException e){runOnUiThread(()->{if(!destroyed)dirtyPackages.addAll(dirty);finishCatalog(null,false);});}
        });
    }
    private void finishCatalog(AppCatalogIndex next,boolean saved){
        if(destroyed)return;
        catalogLoading=false;
        if(next!=null){catalogPersisted=saved;catalogChecked=true;publishCatalog(next);}
        else{
            // A temporary error must never erase or block a valid snapshot.
            catalogChecked=false;updateControls();
            if(!catalogReady)appEmpty.setText("بارگذاری ناموفق؛ دوباره تلاش کنید.");
        }
        if(catalogRefreshAgain){
            boolean force=forceRefreshAgain;catalogRefreshAgain=false;forceRefreshAgain=false;
            loadAppCatalog(force);return;
        }
        String requested=queuedConnectId;queuedConnectId=null;updateControls();
        if(requested!=null&&timerVisible&&!isRunning()&&!smartBusy()&&(selected!=null||wireSelected()||rayKey()!=null)&&requested.equals(selectedId)){
            if(catalogReady||!autoIran)dispatchConnection();
            else Toast.makeText(this,"فهرست اولیه آماده نشد؛ دوباره تلاش کنید یا انتخاب خودکار را خاموش کنید.",Toast.LENGTH_LONG).show();
        }
    }
    private void split(){
        section("تقسیم تونل","برنامه‌های انتخاب‌شده با اینترنت مستقیم متصل می‌شوند.");
        LinearLayout preset=card();Switch auto=new Switch(this);auto.setTypeface(bold);auto.setText("انتخاب خودکار برنامه‌های ایرانی");auto.setTextColor(TEXT);auto.setTextSize(15);auto.setChecked(autoIran);setSwitch(auto);add(preset,auto);
        splitCount=label("در حال بررسی برنامه‌ها…",12,GREEN,true);gap(preset,5);add(preset,splitCount);cacheNotice=label("",11,MUTED,false);gap(preset,3);add(preset,cacheNotice);gap(preset,4);add(preset,label("تشخیص بر اساس نام و شناسه؛ انتخاب دستی اولویت دارد.",10,MUTED,false));add(body,preset);gap(body,8);
        splitNotice=label("تغییرات پس از قطع و اتصال مجدد اعمال می‌شوند.",12,AMBER,true);splitNotice.setVisibility(View.GONE);add(body,splitNotice);
        appSearch=new EditText(this);appSearch.setTypeface(regular);appSearch.setTextColor(TEXT);appSearch.setHintTextColor(MUTED);appSearch.setSingleLine(true);appSearch.setTextSize(14);appSearch.setHint("جستجوی برنامه یا همراه‌بانک");appSearch.setPadding(dp(14),dp(10),dp(14),dp(10));appSearch.setBackground(outlined(PANEL,18));add(body,appSearch);gap(body,8);
        appList=new ListView(this);appList.setDivider(null);appList.setDividerHeight(dp(5));appList.setCacheColorHint(Color.TRANSPARENT);appList.setVerticalScrollBarEnabled(false);appList.setItemsCanFocus(true);
        appEmpty=centered("در حال بارگذاری برنامه‌ها…",13,MUTED,false);add(body,appEmpty);body.addView(appList,new LinearLayout.LayoutParams(-1,0,1));
        appAdapter=new AppAdapter();appList.setAdapter(appAdapter);
        auto.setOnCheckedChangeListener((v,c)->{changeAutoIran(c);});
        appSearch.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int a,int c,int f){}public void onTextChanged(CharSequence s,int a,int b,int c){filterApps();}public void afterTextChanged(Editable e){}});
        // initial policy load happens in refresh(); sync the switch without invoking savePolicy.
        autoSwitch=auto;
    }
    private void changeAutoIran(boolean enabled){
        autoIran=enabled;savePolicy();filterApps();updateControls();
        if(!enabled&&queuedConnectId!=null){
            String requested=queuedConnectId;queuedConnectId=null;updateControls();
            if(timerVisible&&!isRunning()&&!smartBusy()&&(selected!=null||wireSelected()||rayKey()!=null)&&requested.equals(selectedId))dispatchConnection();
        }
    }
    private Switch autoSwitch;
    private void filterApps(){
        if(appAdapter==null)return;
        String q=appSearch.getText().toString().trim().toLowerCase(Locale.ROOT);List<AppCatalogIndex.Entry> visible=new ArrayList<>();
        for(AppCatalogIndex.Entry a:catalog){
            if(!a.iranian&&!direct.contains(a.pkg)&&!a.launchable)continue;
            if(q.isEmpty()||a.lower.contains(q)||a.pkg.toLowerCase(Locale.ROOT).contains(q))visible.add(a);
        }
        Set<String> chosen=displayPlan();visible.sort(Comparator.comparing((AppCatalogIndex.Entry a)->!(a.iranian&&chosen.contains(a.pkg))).thenComparing(a->!a.iranian).thenComparing(a->!a.bank).thenComparing(a->a.name,String.CASE_INSENSITIVE_ORDER));appAdapter.rows=visible;appAdapter.checked=chosen;appAdapter.notifyDataSetChanged();
        updateSplitCount();
        appEmpty.setText(catalogReady?"برنامه‌ای پیدا نشد.":"در حال بارگذاری برنامه‌ها…");appEmpty.setVisibility(visible.isEmpty()?View.VISIBLE:View.GONE);
    }
    private void updateSplitCount(){
        if(splitCount!=null)splitCount.setText(catalogReady?displayPlan().size()+" برنامه برای اتصال مستقیم انتخاب شده":"در حال آماده‌سازی فهرست اولیه…");
        if(cacheNotice!=null)cacheNotice.setText(catalogReady?
            (catalogLoading?"بررسی تغییرات در پس‌زمینه؛ اتصال در دسترس است":!catalogPersisted?"فهرست آماده است؛ ذخیره پایدار ناموفق بود":!catalogChecked?"فهرست ذخیره‌شده؛ بررسی تغییرات ناموفق بود":"فهرست آماده و ذخیره شده است")
            :catalogLoading?"فقط اولین بار نیاز به تشخیص اولیه دارد.":"برای تلاش مجدد، بازخوانی فهرست را بزنید.");
    }
    private String appTag(AppCatalogIndex.Entry a){String kind=a.bank?"بانکی":"ایرانی";if(forceVpn.contains(a.pkg))return "عبور از VPN · دستی";if(direct.contains(a.pkg))return a.iranian&&autoIran?kind+" · خودکار + دستی":"اتصال مستقیم · دستی";if(a.iranian)return kind+(autoIran?" · خودکار":" · خودکار غیرفعال")+" · "+a.reason;return "عبور از VPN";}
    private void bindAppIcon(ImageView view,AppCatalogIndex.Entry entry){
        String key=entry.pkg+":"+entry.installedAt+":"+entry.updatedAt;view.setTag(key);
        Drawable cached=iconCache.get(key);
        if(cached!=null){view.setImageDrawable(cached.getConstantState()==null?cached:cached.getConstantState().newDrawable());return;}
        view.setImageResource(android.R.drawable.sym_def_app_icon);
        iconWorker.submit(()->{
            Drawable icon;try{icon=getPackageManager().getApplicationIcon(entry.pkg);}catch(PackageManager.NameNotFoundException|RuntimeException e){return;}
            runOnUiThread(()->{
                if(destroyed||catalogIndex==null||catalogIndex.byPackage.get(entry.pkg)!=entry)return;
                if(icon.getConstantState()!=null)iconCache.put(key,icon);
                if(key.equals(view.getTag()))view.setImageDrawable(icon.getConstantState()==null?icon:icon.getConstantState().newDrawable());
            });
        });
    }
    private final class AppHolder{
        LinearLayout row;ImageView icon;TextView name,detail;Switch sw;
    }
    private final class AppAdapter extends BaseAdapter{
        List<AppCatalogIndex.Entry> rows=Collections.emptyList();Set<String> checked=Collections.emptySet();
        public int getCount(){return rows.size();}public Object getItem(int i){return rows.get(i);}public long getItemId(int i){return i;}
        public View getView(int i,View convert,ViewGroup parent){
            AppCatalogIndex.Entry a=rows.get(i);AppHolder h;
            if(convert==null){
                h=new AppHolder();h.row=horizontal();h.row.setBackground(glass(16));h.row.setPadding(dp(10),dp(10),dp(10),dp(10));h.row.setMinimumHeight(dp(58));
                h.icon=new ImageView(JavanHomeActivity.this);h.row.addView(h.icon,new LinearLayout.LayoutParams(dp(36),dp(36)));
                LinearLayout info=stack();info.setPadding(dp(10),0,dp(10),0);h.name=label("",14,TEXT,true);h.name.setMaxLines(1);h.name.setEllipsize(TextUtils.TruncateAt.END);add(info,h.name);h.detail=label("",10,MUTED,false);h.detail.setMaxLines(1);h.detail.setEllipsize(TextUtils.TruncateAt.END);add(info,h.detail);fill(h.row,info);
                h.sw=new Switch(JavanHomeActivity.this);setSwitch(h.sw);h.row.addView(h.sw);h.row.setTag(h);convert=h.row;
            }else h=(AppHolder)convert.getTag();
            bindAppIcon(h.icon,a);h.name.setText(a.name);h.detail.setText(appTag(a));h.detail.setTextColor(a.iranian&&checked.contains(a.pkg)?GREEN:MUTED);
            h.sw.setOnCheckedChangeListener(null);h.sw.setChecked(checked.contains(a.pkg));h.sw.setContentDescription("اتصال مستقیم "+a.name+"؛ "+appTag(a));
            final String pkg=a.pkg;
            h.sw.setOnCheckedChangeListener((v,c)->{if(c){direct.add(pkg);forceVpn.remove(pkg);}else{direct.remove(pkg);forceVpn.add(pkg);}savePolicy();filterApps();updateControls();});
            return convert;
        }
    }
    private void settings(){
        section("تنظیمات",null);LinearLayout list=scrollBody();
        add(list,label("اتصال و پروفایل‌ها",12,MUTED,true));gap(list,7);
        LinearLayout connection=card();connection.setPadding(0,dp(2),0,dp(2));
        settingsTile(connection,5,"گزارش اتصال و خطاها","مشاهده گزارش OpenVPN",v->openLogs());tileDivider(connection);
        settingsTile(connection,6,"تنظیمات پیشرفته پروفایل","ویرایش پروفایل OpenVPN",v->{if(selected==null)showTab(1);else startActivity(new Intent(this,VPNPreferences.class).putExtra(getPackageName()+".profileUUID",selected.getUUIDString()));});tileDivider(connection);
        settingsTile(connection,7,"مدیریت پروفایل‌ها","مدیریت OpenVPN؛ سایر پروفایل‌ها در سرورها",v->startActivity(new Intent(this,MainActivity.class)));tileDivider(connection);
        settingsTile(connection,11,"WARP سازمانی","ورود به سازمان Cloudflare One",v->showWarpOrganization());add(list,connection);gap(list,17);
        add(list,label("سیستم و حریم خصوصی",12,MUTED,true));gap(list,7);
        LinearLayout system=card();system.setPadding(0,dp(2),0,dp(2));
        settingsTile(system,4,"تنظیمات VPN اندروید","مجوز و تنظیمات سیستمی اتصال",v->{try{startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));}catch(Exception e){Toast.makeText(this,"تنظیمات VPN در سیستم در دسترس نیست.",Toast.LENGTH_SHORT).show();}});tileDivider(system);
        settingsTile(system,2,"تقسیم تونل","مدیریت برنامه‌ها با اینترنت مستقیم",v->showTab(2));tileDivider(system);
        settingsTile(system,6,"بازخوانی فهرست برنامه‌ها","تشخیص مجدد؛ بدون قطع اتصال",v->{loadAppCatalog(true);showTab(2);});add(list,system);gap(list,13);
        LinearLayout c=card();add(c,label("اتصال مستقیم برنامه‌ها",14,TEXT,true));gap(c,5);add(c,label("در صورت فعال بودن گزینه مسدودسازی اتصال بدون VPN در اندروید، برنامه‌های مستثنا ممکن است اینترنت نداشته باشند.",11,MUTED,false));add(list,c);gap(list,14);
        add(list,centered("Javan VPN  ·  2.3.0",11,MUTED,false));
    }
    private void settingsTile(LinearLayout parent,int icon,String title,String subtitle,View.OnClickListener click){
        LinearLayout row=horizontal();row.setPadding(dp(12),dp(10),dp(12),dp(10));row.setMinimumHeight(dp(64));row.setBackground(ripple(Color.TRANSPARENT,16));
        NavIcon mark=new NavIcon(icon,GREEN);mark.setBackground(gradient(0xffD6F1E3,0xffEDF6F1,13));row.addView(mark,new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout t=stack();t.setPadding(dp(10),0,dp(8),0);add(t,label(title,14,TEXT,true));gap(t,3);add(t,label(subtitle,11,MUTED,false));fill(row,t);row.addView(centered("‹",23,MUTED,true),new LinearLayout.LayoutParams(dp(22),-2));
        row.setOnClickListener(click);row.setFocusable(true);add(parent,row);
    }
    private void tileDivider(LinearLayout parent){View line=new View(this);line.setBackgroundColor(BORDER);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,1);lp.setMargins(dp(15),0,dp(15),0);parent.addView(line,lp);}
    private class NavIcon extends View {
        final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final int index;int color;boolean active;
        NavIcon(int index,int color){super(JavanHomeActivity.this);this.index=index;this.color=color;}
        @Override protected void onDraw(Canvas c){super.onDraw(c);c.save();c.translate(getWidth()/2f-dp(12),getHeight()/2f-dp(12));c.scale(dp(24)/24f,dp(24)/24f);p.setColor(color);p.setStrokeWidth(1.8f);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setStyle(Paint.Style.STROKE);
            if(index==0){android.graphics.Path a=new android.graphics.Path();a.moveTo(3,10);a.lineTo(12,3);a.lineTo(21,10);a.lineTo(21,21);a.lineTo(15,21);a.lineTo(15,14);a.lineTo(9,14);a.lineTo(9,21);a.lineTo(3,21);a.close();if(active)p.setStyle(Paint.Style.FILL);c.drawPath(a,p);}
            else if(index==1){if(active){p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,9,p);p.setColor(INK);p.setStyle(Paint.Style.STROKE);}else c.drawCircle(12,12,9,p);c.drawOval(new RectF(8,3,16,21),p);c.drawLine(3,12,21,12,p);}
            else if(index==2){p.setStrokeWidth(active?3:1.8f);c.drawLine(4,4,10,10,p);c.drawLine(10,10,10,20,p);c.drawLine(10,10,20,4,p);c.drawLine(15,4,20,4,p);c.drawLine(20,4,20,9,p);}
            else if(index==8){c.drawRoundRect(new RectF(5,10,19,21),3,3,p);c.drawArc(new RectF(8,3,16,15),180,180,false,p);c.drawCircle(12,15,1.3f,p);c.drawLine(12,16,12,18,p);}
            else if(index==9){android.graphics.Path a=new android.graphics.Path();a.moveTo(2,12);a.lineTo(6,12);a.lineTo(9,4);a.lineTo(14,20);a.lineTo(17,12);a.lineTo(22,12);c.drawPath(a,p);}
            else if(index==10){c.drawCircle(12,12,9,p);c.drawArc(new RectF(5,7,19,17),30,150,false,p);c.drawArc(new RectF(5,7,19,17),210,150,false,p);c.drawCircle(12,12,2,p);}
            else if(index==11){android.graphics.Path a=new android.graphics.Path();a.moveTo(7,18);a.cubicTo(1,18,1,9,7,9);a.cubicTo(9,1,20,3,20,10);a.cubicTo(25,13,22,18,18,18);a.close();c.drawPath(a,p);c.drawLine(9,13,16,13,p);c.drawLine(13,10,16,13,p);c.drawLine(13,16,16,13,p);}
            else if(index==5){c.drawRoundRect(new RectF(5,3,19,21),2,2,p);for(int y=8;y<=16;y+=4)c.drawLine(8,y,16,y,p);}
            else if(index==6){c.drawLine(4,6,20,6,p);c.drawLine(4,12,20,12,p);c.drawLine(4,18,20,18,p);c.drawCircle(9,6,2,p);c.drawCircle(15,12,2,p);c.drawCircle(11,18,2,p);}
            else if(index==7){c.drawRoundRect(new RectF(3,5,21,19),2,2,p);c.drawLine(3,10,21,10,p);c.drawLine(7,15,12,15,p);}
            else if(index==4){android.graphics.Path a=new android.graphics.Path();a.moveTo(12,2);a.lineTo(21,6);a.lineTo(20,14);a.quadTo(18,19,12,22);a.quadTo(6,19,4,14);a.lineTo(3,6);a.close();c.drawPath(a,p);c.drawLine(8,12,11,15,p);c.drawLine(11,15,16,9,p);}
            else{if(active){p.setStyle(Paint.Style.FILL);c.drawCircle(12,12,9,p);p.setColor(INK);p.setStyle(Paint.Style.STROKE);}else c.drawCircle(12,12,9,p);c.drawCircle(12,12,4,p);p.setColor(color);for(int i=0;i<8;i++){float a=(float)(i*Math.PI/4);c.drawLine(12+9*(float)Math.cos(a),12+9*(float)Math.sin(a),12+11*(float)Math.cos(a),12+11*(float)Math.sin(a),p);}}c.restore();
        }
    }
    private class PowerView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF arc=new RectF();private Shader glowOn,glowOff,centerOn,centerOff;
        PowerView(){super(JavanHomeActivity.this);}
        @Override protected void onSizeChanged(int w,int h,int ow,int oh){
            float x=w/2f,y=h/2f,r=Math.min(x,y)*.97f;if(r<=0)return;
            glowOn=new RadialGradient(x,y,r,new int[]{0x60A2E8C3,0x24A2E8C3,0x00A2E8C3},null,Shader.TileMode.CLAMP);
            glowOff=new RadialGradient(x,y,r,new int[]{0x45FFFFFF,0x13FFFFFF,0x00FFFFFF},null,Shader.TileMode.CLAMP);
            centerOn=new LinearGradient(x-r,y-r,x+r,y+r,new int[]{0xffAEF4C9,0xff62CE97,0xff35A973},null,Shader.TileMode.CLAMP);
            centerOff=new LinearGradient(x-r,y-r,x+r,y+r,new int[]{0xffF6F6E9,0xffE7EEE0,0xffB9C9B9},null,Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c) {
            super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)*.97f;if(r<=0)return;
            boolean on=level==ConnectionStatus.LEVEL_CONNECTED,busy=isBusy()||queuedConnectId!=null||smartBusy();
            long time=android.os.SystemClock.uptimeMillis();float phase=(time%2200L)/2200f;
            boolean animate=android.animation.ValueAnimator.areAnimatorsEnabled();
            p.setStyle(Paint.Style.FILL);p.setShader(on||busy?glowOn:glowOff);c.drawCircle(x,y,r,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(1.3f));
            p.setColor(0x45FFFFFF);c.drawCircle(x,y,r*.84f,p);
            if(on&&animate){
                p.setColor(android.graphics.Color.argb((int)(125*(1-phase)),162,232,195));
                c.drawCircle(x,y,r*(.73f+.23f*phase),p);
            }
            p.setStyle(Paint.Style.FILL);p.setShader(on?centerOn:centerOff);c.drawCircle(x,y,r*.71f,p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.2f));p.setColor(0xA8FFFFFF);c.drawCircle(x,y,r*.70f,p);
            float a=r*.26f;arc.set(x-a,y-a,x+a,y+a);p.setStrokeWidth(dp(5.5f));p.setColor(0xff184D38);
            c.drawArc(arc,-48,276,false,p);c.drawLine(x,y-r*.36f,x,y-r*.07f,p);
            if(busy){p.setStrokeWidth(dp(3));p.setColor(0xffFAD394);float ring=r*.84f;arc.set(x-ring,y-ring,x+ring,y+ring);
                c.drawArc(arc,animate?(time%1100)*360f/1100f:-90,100,false,p);}
            if((busy||on)&&animate&&timerVisible&&isShown()&&getWindowVisibility()==View.VISIBLE)postInvalidateDelayed(on?32:16);
        }
    }
    private boolean isBusy(){return level==ConnectionStatus.LEVEL_START||level==ConnectionStatus.LEVEL_CONNECTING_NO_SERVER_REPLY_YET||level==ConnectionStatus.LEVEL_CONNECTING_SERVER_REPLIED||level==ConnectionStatus.LEVEL_WAITING_FOR_USER_INPUT;}
    private void toggle(){if(isRunning())startActivity(new Intent(this,DisconnectVPN.class));else if(selected==null)showProfiles();else connect();}
    private void openLogs(){startActivity(new Intent(this,LogWindow.class));}
    private List<VpnProfile> profileList(){ProfileManager pm=ProfileManager.getInstance(this);pm.refreshVPNList(this);List<VpnProfile> all=new ArrayList<>(pm.getProfiles());all.sort(Comparator.comparing(p->p.mName==null?"":p.mName,String.CASE_INSENSITIVE_ORDER));return all;}
    private void showProfiles(){showTab(1);}
    @Override protected void onResume() { super.onResume(); ray.poll(); serverSignature=null;timerVisible=true;refresh();renderState();if(!catalogChecked&&!catalogLoading)loadAppCatalog();timerHandler.removeCallbacks(timerTick);timerTick.run(); }
    @Override protected void onStart() { super.onStart(); listening=true; VpnStatus.addStateListener(this); VpnStatus.addByteCountListener(this); }
    @Override protected void onStop() { listening=false; VpnStatus.removeStateListener(this); VpnStatus.removeByteCountListener(this); super.onStop(); }
    @Override protected void onPause(){timerVisible=false;stopMeasurements();queuedConnectId=null;timerHandler.removeCallbacks(timerTick);super.onPause();}
    @Override protected void onDestroy(){timerHandler.removeCallbacks(timerTick);destroyed=true;if(smart!=null){releaseSmart(smart);smart=null;}smartCoordinator.shutdownNow();smartWorkers.shutdownNow();stopMeasurements();pingPool.shutdownNow();if(receiverRegistered)unregisterReceiver(packageChanges);if(catalogTask!=null)catalogTask.cancel(true);profileWorker.shutdownNow();catalogWorker.shutdownNow();iconWorker.shutdownNow();super.onDestroy();}
    private void refresh() {
        List<VpnProfile> all=profileList();loadPolicy(all);selected=null;
        wireNames=wires.names();
        if(WireService.current!=null)selectedId=WireService.current.id;
        else if(smart!=null&&smart.candidate!=null)selectedId=smart.candidate;
        else if(activeId!=null&&isRunning()&&!showingWire&&!showingRay)selectedId=activeId;
        for(VpnProfile p:all)if(p.getUUIDString().equals(selectedId))selected=p;
        if(smart==null&&smartSessionId==null&&rayKey()==null&&!wireSelected()&&selected==null){
            selectedId=null;
            getPreferences(MODE_PRIVATE).edit().remove("selected").apply();
        }
        cachedProfiles=all;renderServers();
        if(autoSwitch!=null&&autoSwitch.isChecked()!=autoIran){
            autoSwitch.setOnCheckedChangeListener(null);autoSwitch.setChecked(autoIran);
            autoSwitch.setOnCheckedChangeListener((v,c)->{changeAutoIran(c);});
        }
        updateControls();
    }
    private void updateControls() {
        if(locationName==null)return;
        boolean wg=wireSelected(),isRay=rayKey()!=null,has=wg||selected!=null||isRay;
        String protocolName=Protocol.of(selectedId).label;protocol.setText(has?protocolName:"VPN");
        String source=wg?wireNames.get(selectedId):isRay?ray.names().getOrDefault(selectedId,"V2Ray"):selected!=null?selected.mName:null;
        int sep=isRay&&source!=null?source.indexOf("  ·  "):-1;
        CountryParser.Country country=CountryParser.parse(sep<0?source:source.substring(sep+5));
        locationName.setText(has?country.name:"انتخاب سرور");locationFlag.setText(has&&!country.flag.isEmpty()?country.flag:"◎");
        locationDetail.setText(has?protocolName+"  ·  "+(sep<0?country.raw:source):"هنوز سروری وارد نشده است");
        if(engineButtons!=null)for(Protocol engine:Protocol.values()){
            TextView button=engineButtons[engine.ordinal()];if(button==null)continue;
            boolean active=has&&Protocol.of(selectedId)==engine;
            engineCards[engine.ordinal()].setBackground(active?ripple(0xffCDEEDF,16):glassRipple(16));button.setTextColor(active?BLUE:TEXT);engineMarks[engine.ordinal()].setBackground(shape(active?0xffAEE5CB:BLUE_SOFT,10));engineCards[engine.ordinal()].setSelected(active);
        }
        Set<String> plan=displayPlan();boolean pending=isRunning()&&selected!=null&&!plan.equals(selected.mAllowedAppsVpn);
        if(showingRay)pending=rayPolicy!=plan.hashCode();
        if(WireService.current!=null)pending=!plan.equals(WireService.current.direct);
        excluded.setText(catalogReady?plan.size()+" برنامه · "+(pending?"در انتظار اتصال مجدد":catalogLoading?"فهرست ذخیره‌شده؛ اتصال آماده":autoIran?"اتصال مستقیم خودکار":"اتصال مستقیم"):(autoIran?"آماده‌سازی اولیه":"انتخاب خودکار خاموش است"));
        updateSplitCount();if(splitNotice!=null)splitNotice.setVisibility(isRunning()?View.VISIBLE:View.GONE);
        if(queuedConnectId!=null){heroHint.setText("در حال آماده‌سازی اولیه؛ می‌توانید لغو کنید.");heroHint.setVisibility(View.VISIBLE);}
        else if(level==ConnectionStatus.LEVEL_AUTH_FAILED){heroHint.setText("اطلاعات ورود را بررسی کنید.");heroHint.setVisibility(View.VISIBLE);}
        else heroHint.setVisibility(View.GONE);
        connectAction.setEnabled(true);connectAction.setAlpha(1f);
        connectAction.setText(isRunning()?"قطع اتصال":queuedConnectId!=null?"لغو":has?"اتصال دستی":"انتخاب سرور");
        boolean external=!vpnActive()&&!smartBusy()&&SmartHealth.hasVisibleVpn(this);
        if(external){
            status.setText("VPN خارجی فعال است");status.setTextColor(Color.WHITE);
            statusDot.setText("●  اتصال خارجی");statusDot.setTextColor(GREEN);statusDot.setBackground(shape(0xffDDF4E6,20));
            heroHint.setText("مدیریت این اتصال در برنامه یا تنظیمات VPN اندروید");heroHint.setVisibility(View.VISIBLE);
            connectAction.setText("مدیریت اتصال");
        }
        showSmartControls();if(external){smartAction.setEnabled(false);smartAction.setAlpha(.6f);}power.invalidate();
    }
    private void pickProfile() {
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT); i.setType("*/*"); i.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(i,PICK_PROFILE);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(request==ALLOW_SMART){
            SmartRun run=smart;
            if(run!=null&&run.phase==SmartPhase.PERMISSION){
                if(result!=RESULT_OK){finishSmart(run,"مجوز VPN داده نشد.",false);return;}
                run.permissionChecked=true;run.phase=SmartPhase.READY;run.deadline=smartNow()+15000;smartTick();
            }
            return;
        }
        if(request==PICK_WIRE && result==RESULT_OK && data!=null && data.getData()!=null)importWire(data.getData(),importProtocol);
        if(request==ALLOW_WIRE){
            String expected=permissionId;permissionId=null;
            if(result!=RESULT_OK){message("مجوز VPN داده نشد");return;}
            refresh();
            if(expected!=null&&expected.equals(selectedId)&&wireSelected()&&!isRunning())requestConnection();
            return;
        }
        if(request==PICK_PROFILE&&result==RESULT_OK&&data!=null&&data.getData()!=null) {
            Uri uri=data.getData();
            Intent i=new Intent(this,ConfigConverter.class).setAction(Intent.ACTION_VIEW).setData(uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        }
    }
    private void requestConnection(){
        if(smartBusy()){cancelSmart();return;}
        if(!vpnActive()&&SmartHealth.hasVisibleVpn(this)){try{startActivity(new Intent(android.provider.Settings.ACTION_VPN_SETTINGS));}catch(Exception e){message("ابتدا VPN خارجی را قطع کنید.");}return;}
        if(!isRunning()&&(selected!=null||wireSelected()||rayKey()!=null)&&autoIran&&!catalogReady){
            if(queuedConnectId!=null){queuedConnectId=null;updateControls();return;}
            queuedConnectId=selectedId;
            if(!catalogLoading)loadAppCatalog();
            updateControls();return;
        }
        queuedConnectId=null;dispatchConnection();
    }
    private void refreshTimer(){if(sessionTimer==null)return;long elapsed=level==ConnectionStatus.LEVEL_CONNECTED&&observedConnectedAt>0?Math.max(0,(android.os.SystemClock.elapsedRealtime()-observedConnectedAt)/1000):0;String display=String.format(Locale.US,"%02d:%02d:%02d",elapsed/3600,(elapsed/60)%60,elapsed%60);if(!display.contentEquals(sessionTimer.getText()))sessionTimer.setText(display);}
    private void connect() {
        if(selected==null)return;
        long now=android.os.SystemClock.elapsedRealtime();if(lastLaunch!=0&&now-lastLaunch<1500)return;
        final VpnProfile p=selected;
        final Set<String> draft=effective();
        HashSet<String> old=new HashSet<>(p.mAllowedAppsVpn);boolean oldMode=p.mAllowedAppsVpnAreDisallowed,oldBypass=p.mAllowAppVpnBypass;
        if(!old.equals(draft)||!oldMode||oldBypass){
            p.mAllowedAppsVpn=new HashSet<>(draft);p.mAllowedAppsVpnAreDisallowed=true;p.mAllowAppVpnBypass=false;
            try{ProfileManager.saveProfile(this,p);}catch(RuntimeException e){p.mAllowedAppsVpn=old;p.mAllowedAppsVpnAreDisallowed=oldMode;p.mAllowAppVpnBypass=oldBypass;Toast.makeText(this,"خطا در ذخیره تنظیمات",Toast.LENGTH_LONG).show();return;}
        }
        Intent i=new Intent(this,LaunchVPN.class).setAction(Intent.ACTION_MAIN).putExtra(LaunchVPN.EXTRA_KEY,p.getUUIDString()).putExtra(LaunchVPN.EXTRA_HIDELOG,true).putExtra(de.blinkt.openvpn.core.OpenVPNService.EXTRA_START_REASON,"Javan VPN connect button");
        lastLaunch=now;startActivity(i);
    }
    @Override public void updateState(String state,String message,int localizedRes,ConnectionStatus newLevel,Intent intent) {
        runOnUiThread(()->{
            if(!listening)return;
            openLevel=newLevel;
            if(WireService.current!=null||showingWire||showingRay)return;
            level=newLevel;renderState();
        });
    }
    private void renderState(){
            if(status==null)return;ConnectionStatus newLevel=level;
            if(newLevel==ConnectionStatus.LEVEL_CONNECTED){if(observedConnectedAt==0)observedConnectedAt=android.os.SystemClock.elapsedRealtime();}else if(newLevel!=ConnectionStatus.UNKNOWN_LEVEL){observedConnectedAt=0;}refreshTimer();
            String value;
            switch(newLevel){
                case LEVEL_CONNECTED:value="متصل";break;
                case LEVEL_NOTCONNECTED:value="قطع اتصال";bytesIn=bytesOut=0;break;
                case LEVEL_AUTH_FAILED:value="خطای احراز هویت";break;
                case LEVEL_NONETWORK:value="اینترنت در دسترس نیست";break;
                case LEVEL_VPNPAUSED:value="اتصال متوقف موقت";break;
                case LEVEL_WAITING_FOR_USER_INPUT:value="منتظر اطلاعات ورود";break;
                case UNKNOWN_LEVEL:value="آماده اتصال";break;
                default:value="در حال اتصال…";
            }
            if(showingRay&&newLevel==ConnectionStatus.LEVEL_CONNECTED)value="تونل V2Ray فعال است";
            status.setText(value);status.setTextColor(newLevel==ConnectionStatus.LEVEL_CONNECTED?MINT:Color.WHITE);
            connectAction.setText(isRunning()?"قطع اتصال":queuedConnectId!=null?"لغو":"اتصال");
            statusDot.setText(newLevel==ConnectionStatus.LEVEL_CONNECTED?"●  "+Protocol.of(selectedId).label:isBusy()?"●  در حال اتصال":"●  آماده");
            statusDot.setTextColor(newLevel==ConnectionStatus.LEVEL_CONNECTED?GREEN:isBusy()?AMBER:RED);
            statusDot.setBackground(shape(newLevel==ConnectionStatus.LEVEL_CONNECTED?0xffDDF4E6:isBusy()?0xffFFF1DB:0xffF8E8E3,20));

            traffic.setText(!showingRay&&newLevel==ConnectionStatus.LEVEL_CONNECTED?String.format(Locale.US,"↓ %.2f MB     ↑ %.2f MB",bytesIn/1048576.0,bytesOut/1048576.0):"↓  —     ↑  —");
            if(splitNotice!=null)splitNotice.setVisibility(isRunning()?View.VISIBLE:View.GONE);
            updateControls();
    }
    @Override public void setConnectedVPN(String uuid) {runOnUiThread(()->{activeId=uuid;if(uuid!=null&&listening)refresh();});}
    @Override public void updateByteCount(long in,long out,long diffIn,long diffOut) {
        runOnUiThread(()->{if(listening&&!showingRay&&WireService.current==null&&level==ConnectionStatus.LEVEL_CONNECTED){bytesIn=in;bytesOut=out;if(traffic!=null)traffic.setText(String.format(Locale.US,"↓ %.2f MB     ↑ %.2f MB",in/1048576.0,out/1048576.0));}});
    }
}



