package com.unscroll;
import android.app.*;import android.content.*;import android.os.*;import android.provider.Settings;import android.widget.*;import java.util.*;
public class MainActivity extends Activity {
 private java.util.List<AppCatalog.App> apps=new java.util.ArrayList<>(); private LinearLayout appList; private String search=""; private boolean enabledOnly; private Store store;private LinearLayout page;private final Handler handler=new Handler(Looper.getMainLooper());private String tab="today";
 private int statsDays=1; private ScrollView contentScroll; private Ui ui; private TextView appCount;
 private final java.util.List<Runnable> liveUpdates=new ArrayList<>();
 private boolean renderedConnected, renderedAuthorized; private String renderedDate;
 private String installedVersion, updateMessage="";
 private boolean checkingUpdate;
 private ReleaseUpdate availableUpdate;
 private Runnable refreshUpdateCard;
 private final Runnable refresh=new Runnable(){public void run(){
  boolean serviceChanged=renderedConnected!=GuardService.connected;
  boolean setupChanged=tab.equals("setup")&&renderedAuthorized!=accessibilityEnabled();
  boolean dayChanged=!today().equals(renderedDate);
  if(serviceChanged||setupChanged||dayChanged){int y=contentScroll==null?0:contentScroll.getScrollY();render();contentScroll.post(()->contentScroll.scrollTo(0,y));}
  else for(Runnable update:liveUpdates)update.run();
  handler.postDelayed(this,2000);
 }};
 @Override public void onCreate(Bundle state){super.onCreate(state);ui=new Ui(this);store=new Store(this);if(state!=null){tab=state.getString("tab","today");statsDays=state.getInt("statsDays",1);search=state.getString("search","");enabledOnly=state.getBoolean("enabledOnly",false);}else if(!store.prefs.getBoolean("setupFinished",false))tab="setup";}
 @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putString("tab",tab);state.putInt("statsDays",statsDays);state.putString("search",search);state.putBoolean("enabledOnly",enabledOnly);}
 private AlertDialog protectionPrompt;
 private boolean promptedOnEntry;
 @Override protected void onNewIntent(Intent intent){
  super.onNewIntent(intent);
  setIntent(intent);
 }
 @Override protected void onResume(){
  super.onResume();
  if(getIntent().getBooleanExtra("openSetup",false)){
   getIntent().removeExtra("openSetup");
   if(protectionPrompt!=null)protectionPrompt.dismiss();
   tab="setup";
  }
  apps=AppCatalog.load(this);render();handler.postDelayed(refresh,2000);
  if(!promptedOnEntry&&!tab.equals("setup"))promptForProtection();
  promptedOnEntry=true;
 }
 private void promptForProtection(){
  if(protectionPrompt!=null&&protectionPrompt.isShowing())return;
  boolean needsService=!GuardService.connected&&!accessibilityEnabled();
  if(!needsService&&!enabledApps().isEmpty())return;
  LinearLayout panel=ui.column();
  panel.setPadding(dp(24),dp(20),dp(24),dp(20));
  panel.setBackground(ui.shape(ui.surface,24));
  TextView status=ui.text(panel,"●  保护尚未运行",16);
  status.setTextColor(ui.accent);
  ui.text(panel,needsService?"请开启无障碍服务":"选择要管控的应用",25);
  ui.text(panel,needsService?"服务关闭时，Unscroll 无法计时、提醒或执行休息规则。":"还没有应用开启管控。选择一个应用，打开管控开关，即可开始计时。",16);
  ui.text(panel,needsService?"在系统设置中找到 Unscroll，打开开关并确认，然后返回。":"你可以为每个应用分别设置提醒和休息时间。",14);
  ScrollView scroll=new ScrollView(this);
  scroll.addView(panel);
  AlertDialog dialog=new AlertDialog.Builder(this).setView(scroll).create();
  protectionPrompt=dialog;
  ui.button(panel,needsService?"查看说明并开启":"选择应用",true,()->{
   dialog.dismiss();
   if(needsService)explainAccessibility();
   else{enabledOnly=false;search="";go("rules");}
  });
  ui.button(panel,"稍后再说",false,dialog::dismiss);
  dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
  dialog.show();
 }
 private void notificationOption(){
  boolean allowed=GuardAlert.enabled(this);
  button(allowed?"断开提醒已开启 · 管理通知":"开启服务断开通知",()->{
   if(Build.VERSION.SDK_INT>=33&&!allowed&&
      checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED&&
      (!store.prefs.getBoolean("askedNotifications",false)||shouldShowRequestPermissionRationale(android.Manifest.permission.POST_NOTIFICATIONS))){
    store.prefs.edit().putBoolean("askedNotifications",true).apply();
    requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},101);
   }else openSettings(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName()));
  });
 }
 @Override protected void onPause(){handler.removeCallbacks(refresh);super.onPause();}
 private TextView text(String s,int size){return ui.text(page,s,size);}
 private void button(String label,Runnable action){ui.button(page,label,false,action);}
 private void liveText(java.util.function.Supplier<String> value,int size){TextView view=text(value.get(),size);liveUpdates.add(()->{String next=value.get();if(!next.contentEquals(view.getText()))view.setText(next);});}
 private String today(){return Store.recentDays(1,new Date()).get(0);}
 private long todayTime(String p){return store.monitoredTime(p,Collections.singletonList(today()));}
 private void go(String destination){((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(page.getWindowToken(),0);tab=destination;render();}
 private void appHeading(AppCatalog.App app,LinearLayout parent){
  LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
  ImageView icon=new ImageView(this);icon.setImageDrawable(app.icon);icon.setImportantForAccessibility(android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));
  TextView name=ui.text(row,app.name,20);name.setPadding(dp(12),dp(4),0,dp(4));name.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1));parent.addView(row);
 }
 private void liveProgress(String p,boolean daily){
  ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);ui.tint(bar);page.addView(bar);
  Runnable update=()->{long used=daily?todayTime(p):store.prefs.getLong(p+"used",0);long limit=daily?store.limit(p,today()):store.value(p,"stop",20)*UsagePolicy.MINUTE;bar.setProgress((int)Math.min(1000,used*1000.0/Math.max(1,limit)));};update.run();liveUpdates.add(update);
 }
 private void render(){
  liveUpdates.clear();refreshUpdateCard=null;renderedConnected=GuardService.connected;renderedAuthorized=accessibilityEnabled();renderedDate=today();
  LinearLayout shell=ui.column();shell.setBackgroundColor(ui.background);
  ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);contentScroll=scroll;page=ui.column();page.setPadding(dp(20),dp(16),dp(20),dp(20));scroll.addView(page);shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  LinearLayout nav=new LinearLayout(this);nav.setBackgroundColor(ui.surface);nav.setPadding(dp(8),dp(8),dp(8),dp(8));
  for(String t:new String[]{"today","rules","stats","settings"}){Button b=new Button(this);String label=t.equals("today")?"今日":t.equals("rules")?"应用":t.equals("stats")?"统计":"设置";boolean selected=tab.equals(t);b.setText(selected?"• "+label:label);b.setTextSize(14);b.setAllCaps(false);b.setTextColor(selected?ui.accent:ui.muted);b.setBackground(ui.shape(selected?ui.soft:ui.surface,14));b.setSelected(selected);b.setContentDescription(label+(selected?"，当前页面":""));b.setMinHeight(dp(48));nav.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->go(t));}
  shell.addView(nav);setContentView(shell);shell.setOnApplyWindowInsetsListener((view,insets)->{view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());return insets;});shell.requestApplyInsets();
  if(tab.equals("today")){renderToday();
  }else if(tab.equals("rules")){
   text("应用边界",28);text("为常用应用，留出适合自己的节奏。",15);
   if(!GuardService.connected)button("服务未连接 · 去开启",()->go("setup"));
   appCount=text("",14);
   EditText searchBox=new EditText(this);
   searchBox.setSingleLine(true);searchBox.setHint("搜索应用名称或包名");searchBox.setContentDescription("搜索应用名称或包名");searchBox.setText(search);searchBox.setTextColor(ui.ink);searchBox.setHintTextColor(ui.muted);searchBox.setMinHeight(dp(52));searchBox.setPadding(dp(16),dp(8),dp(16),dp(8));searchBox.setBackground(ui.shape(ui.surface,14));page.addView(searchBox);
   Switch filter=new Switch(this);filter.setText("只看已开启管控");filter.setTextColor(ui.ink);filter.setMinHeight(dp(56));filter.setChecked(enabledOnly);page.addView(filter);
   button("刷新应用列表",()->{apps=AppCatalog.load(this);render();});
   appList=new LinearLayout(this);appList.setOrientation(LinearLayout.VERTICAL);page.addView(appList);
   searchBox.addTextChangedListener(new android.text.TextWatcher(){
    public void beforeTextChanged(CharSequence s,int start,int count,int after){}
    public void onTextChanged(CharSequence s,int start,int before,int count){search=s.toString();renderApps();}
    public void afterTextChanged(android.text.Editable s){}
   });
   filter.setOnCheckedChangeListener((view,checked)->{enabledOnly=checked;renderApps();});
   renderApps();
  }else if(tab.equals("setup")){renderSetup();
  }else if(tab.equals("stats")){renderStats();
  }  else{ text("设置",28);text("让保护按你的方式运行。",15);LinearLayout root=page;page=ui.card(root);text("服务与权限",20);text(GuardService.connected?"实时服务已连接":"实时服务未连接",16);
   button("全局应用时长",this::editGlobal);
   button("快速开启引导",()->{tab="setup";render();});
   text("当前提醒、中断与统计不依赖使用情况访问，无需额外授权。",14);
   button("开启实时提醒与中断",this::explainAccessibility);
   notificationOption();
   button("应用系统设置 / 后台与电池",this::openAppSettings);
   page=root;page=ui.card(root);text("设备与运行检查",20);text(Build.MANUFACTURER+" "+Build.MODEL+" / Android "+Build.VERSION.RELEASE,14);
   text("ColorOS：请在应用系统设置检查后台活动和电池限制；具体菜单依实际版本。先用 1 分钟提醒 / 2 分钟中断测试，确认后再配置正式阈值。",15);text(store.prefs.getString("lockResult","系统锁屏：尚未测试"),14);String error=store.prefs.getString("error","");if(!error.isEmpty())text(error,14);page=root;
   renderUpdateCard(root);
   text("隐私与数据",20);text("规则与监测记录保存在本机；仅识别当前应用包名，不读取聊天、页面文字或截图。",14);
  }
 }
 private void renderUpdateCard(LinearLayout root) {
  if (installedVersion == null) {
   try {
    installedVersion = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
   } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {
    installedVersion = "";
   }
  }
  LinearLayout card = ui.card(root);
  ui.text(card, "应用版本", 20);
  ui.text(card, installedVersion.isEmpty() ? "无法读取当前版本" : "当前版本 " + installedVersion, 15);
  Button check = ui.button(card, "检查更新", false, this::checkForUpdate);
  TextView status = ui.text(card, "", 14);
  status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
  Button download = ui.button(card, "下载新版 APK", true, this::openUpdate);
  refreshUpdateCard = () -> {
   check.setEnabled(!installedVersion.isEmpty() && !checkingUpdate);
   check.setText(checkingUpdate ? "正在检查…" : "检查更新");
   status.setText(updateMessage);
   status.setVisibility(updateMessage.isEmpty() ? android.view.View.GONE : android.view.View.VISIBLE);
   download.setVisibility(availableUpdate == null ? android.view.View.GONE : android.view.View.VISIBLE);
   download.setText(availableUpdate != null && availableUpdate.apkUrl == null ? "查看版本发布页" : "下载新版 APK");
  };
  refreshUpdateCard.run();
 }

 private void checkForUpdate() {
  if (checkingUpdate) return;
  checkingUpdate = true;
  availableUpdate = null;
  updateMessage = "";
  refreshUpdateCard.run();
  String currentVersion = installedVersion;
  new Thread(() -> {
   ReleaseUpdate update = null;
   String message;
   try {
    ReleaseUpdate latest = ReleaseUpdate.latest();
    if (latest == null) {
     message = "暂未找到可访问的正式发布。";
    } else if (ReleaseUpdate.compareVersions(latest.version, currentVersion) > 0) {
     update = latest;
     message = "发现新版本 " + latest.version;
     if (latest.apkUrl == null) message += "，请在发布页查看安装包。";
    } else {
     message = "当前已是最新版本。";
    }
   } catch (java.io.IOException | org.json.JSONException | IllegalArgumentException e) {
    message = "检查更新失败，请稍后重试。";
   }
   ReleaseUpdate result = update;
   String resultMessage = message;
   handler.post(() -> {
    if (isDestroyed() || isFinishing()) return;
    checkingUpdate = false;
    availableUpdate = result;
    updateMessage = resultMessage;
    if (refreshUpdateCard != null) refreshUpdateCard.run();
   });
  }, "release-update").start();
 }

 private void openUpdate() {
  ReleaseUpdate update = availableUpdate;
  if (update == null) return;
  String url = update.apkUrl == null ? update.releasePage : update.apkUrl;
  try {
   startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
  } catch (ActivityNotFoundException e) {
   Toast.makeText(this, "未找到可打开下载链接的应用。", Toast.LENGTH_SHORT).show();
  }
 }
 private void editGlobal(){
  LinearLayout box=ui.column();
  box.setPadding(dp(20),dp(12),dp(20),dp(16));
  Switch enabled=ruleSwitch(box,"启用全局每日限额",store.daily(Store.GLOBAL));
  ui.text(box,"每个可从桌面启动的普通应用独立计时，无需单独开启管控。系统保护应用和豁免应用不计入。",14);
  ui.text(box,"每个应用每日上限（1–1440 分钟）",15);
  EditText minutes=new EditText(this);
  minutes.setContentDescription("全局每日上限（分钟）");
  minutes.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
  minutes.setText(String.valueOf(store.value(Store.GLOBAL,"dailyStop",120)));
  box.addView(minutes);
  ui.text(box,"剩余 5 分钟时提醒，上限不足 10 分钟时用到一半提醒。常见聊天应用默认豁免。豁免仅影响全局计时，单应用规则仍生效。每天零点重置，延长时间仅当天有效。",14);
  List<AppCatalog.App> choices=new ArrayList<>();
  for(AppCatalog.App app:apps)if(app.controllable)choices.add(app);
  String[] labels=new String[choices.size()];
  boolean[] excluded=new boolean[choices.size()];
  for(int i=0;i<choices.size();i++){
   AppCatalog.App app=choices.get(i);
   labels[i]=app.name+"\n"+app.packageName;
   excluded[i]=store.excluded(app.packageName);
  }
  ui.button(box,"管理豁免应用",false,()->{
   boolean[] draft=excluded.clone();
   new AlertDialog.Builder(this).setTitle("勾选不计时的应用")
    .setMultiChoiceItems(labels,draft,(d,i,checked)->draft[i]=checked)
    .setPositiveButton("确定",(d,i)->System.arraycopy(draft,0,excluded,0,draft.length))
    .setNegativeButton("取消",null).show();
  });
  ScrollView scroll=new ScrollView(this);scroll.addView(box);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle("全局应用时长").setView(scroll)
   .setPositiveButton("保存",null).setNegativeButton("取消",null).create();
  dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   int limit=0;
   try{limit=Integer.parseInt(minutes.getText().toString());}catch(NumberFormatException ignored){}
   if(limit<1||limit>1440){minutes.setError("请输入 1–1440 的整数");return;}
   SharedPreferences.Editor editor=store.prefs.edit().putBoolean(Store.GLOBAL+"dailyRule",enabled.isChecked())
     .putInt(Store.GLOBAL+"dailyStop",limit);
   for(int i=0;i<choices.size();i++){
    String p=choices.get(i).packageName;
    if(excluded[i]!=store.excluded(p))editor.putBoolean("exclude:"+p,excluded[i]);
   }
   editor.apply();dialog.dismiss();render();
  }));
  dialog.show();
 }
 private void renderToday(){
  text("UNSCROLL  /  "+new java.text.SimpleDateFormat("M月d日 EEEE",Locale.CHINA).format(new Date()),13);
  text("今天，留一点空白。",28);
  LinearLayout root=page;page=ui.card(root);page.setBackground(ui.shape(ui.soft,22));
  text(GuardService.connected?"● 实时服务已连接":"○ 保护尚未运行",18);
  text(GuardService.connected?"已为 "+enabledApps().size()+" 个应用开启规则，开机解锁后自动恢复。":"开启无障碍服务后，提醒与休息规则才会生效。",14);
  if(!GuardService.connected)ui.button(page,"快速开启保护",true,()->go("setup"));
  else if(!GuardAlert.enabled(this))notificationOption();
  page=ui.card(root);text("全局应用时长",18);
  if(store.daily(Store.GLOBAL)){
   text("每个应用每天 "+store.value(Store.GLOBAL,"dailyStop",120)+" 分钟",22);
   text("各自计时，延长仅对当前应用生效。",14);
   button("查看各应用剩余时间",()->{
    String day=today();
    List<String> rows=new ArrayList<>();
    for(AppCatalog.App app:apps){
     if(!app.controllable||store.excluded(app.packageName))continue;
     String key=Store.globalKey(app.packageName);
     long used=store.prefs.getLong(key+"today"+day,0);
     rows.add(app.name+"\n已用 "+duration(used)+" · 剩余 "+duration(store.limit(key,day)-used));
    }
    new AlertDialog.Builder(this).setTitle("今日全局规则 · 各应用独立计时")
      .setItems(rows.toArray(new String[0]),null).setPositiveButton("关闭",null).show();
   });
  }else text("尚未开启 · 微信、QQ 等默认不计时",14);
  button("设置全局时长与豁免",this::editGlobal);
  page=ui.card(root);text("单独管控应用总时长",14);
  liveText(()->{long total=0;for(AppCatalog.App app:enabledApps())total+=todayTime(app.packageName);return duration(total);},32);
  text("仅包含已开启规则应用的本地监测记录",13);page=root;
  text("我的应用",22);
  if(enabledApps().isEmpty()){
   page=ui.card(root);text("从一个应用开始",22);text("选一个你想少刷一会儿的应用，设定提醒和休息时间。",15);ui.button(page,"选择应用",true,()->go("rules"));page=root;
  }
  for(AppCatalog.App app:enabledApps()){
   String p=app.packageName;page=ui.card(root);appHeading(app,page);
   liveText(()->"今日累计  "+duration(todayTime(p)),22);
   if(store.daily(p)){liveProgress(p,true);liveText(()->{long left=store.limit(p,today())-todayTime(p);return left<=0?"今日已达上限 · 次日恢复":"距离每日上限还有 "+duration(left);},14);}
   if(store.continuous(p)){liveText(()->"本轮连续  "+duration(store.prefs.getLong(p+"used",0)),16);liveProgress(p,false);
    liveText(()->{long blocked=store.prefs.getLong(p+"blocked",0)-SystemClock.elapsedRealtime();return blocked>0?"休息中 · 剩余 "+duration(blocked):store.continuous(p)?"连续使用上限 "+store.value(p,"stop",20)+" 分钟 · 休息 "+store.value(p,"rest",5)+" 分钟":"连续使用提醒 · 30 分钟 / 1 小时 / 3 小时";},14);}
   liveText(()->"最近一轮  "+duration(store.prefs.getLong(p+"lastSession",0)),13);
   button("调整使用边界",()->edit(app));page=root;
  }
  text("数据仅覆盖服务运行期间。分屏、小窗及后台恢复的准确性仍需真机验证。",13);
 }
 private java.util.List<AppCatalog.App> enabledApps(){
  java.util.List<AppCatalog.App> result=new java.util.ArrayList<>();
  for(AppCatalog.App app:apps)if(app.controllable&&store.enabled(app.packageName))result.add(app);
  return result;
 }
 private boolean accessibilityEnabled(){
  android.view.accessibility.AccessibilityManager manager=(android.view.accessibility.AccessibilityManager)getSystemService(ACCESSIBILITY_SERVICE);
  if(manager==null)return false;
  for(android.accessibilityservice.AccessibilityServiceInfo info:manager.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)){
   android.content.pm.ServiceInfo service=info.getResolveInfo().serviceInfo;
   if(getPackageName().equals(service.packageName)&&GuardService.class.getName().equals(service.name))return true;
  }
  return false;
 }
 private void renderSetup(){
  boolean connected=GuardService.connected, authorized=accessibilityEnabled();
  int count=enabledApps().size();
  text("快速开启",28);text("已完成 "+((connected?1:0)+(count>0?1:0))+" / 2 步 · 返回后自动检查",16);
  LinearLayout root=page;page=ui.card(root);
  text("1 · 开启实时服务"+(connected?" ✓":authorized?" · 等待连接":""),22);
  text(connected?"服务已连接，可以识别受管控应用并执行提醒与休息规则。":authorized?"系统开关已开启，正在等待服务连接。若长时间未连接，可在系统设置中重新开启服务。":"点击下方按钮，在系统页面开启 Unscroll，然后返回。最后的开关需要你亲自确认。",15);
  if(!connected)button(authorized?"查看服务设置":"前往开启",this::explainAccessibility);
  if(connected)notificationOption();
  page=root;page=ui.card(root);text("2 · 选择应用并开启规则"+(count>0?" ✓":""),22);
  text(count>0?"已为 "+count+" 个应用开启规则。":"选择需要管理的 App，设置连续使用或每日总时长规则。",15);
  button(count>0?"调整应用规则":"选择要管理的应用",()->{tab="rules";render();});
  page=root;text("后台运行设置 · 可选",20);
  text("若服务经常断开，可检查应用系统设置中的后台活动和电池限制。不同手机的菜单名称可能不同。",14);
  button("查看后台与电池设置",this::openAppSettings);
  if(connected&&count>0){
   text("准备好了，保护已运行。",20);
   button("完成，查看今日",()->{store.prefs.edit().putBoolean("setupFinished",true).apply();tab="today";render();});
  }else text("尚未完成："+(!connected?"服务未连接":"应用规则未开启"),15);
  button("稍后设置",()->{store.prefs.edit().putBoolean("setupFinished",true).apply();tab="today";render();});
 }
 private void explainAccessibility(){
  new AlertDialog.Builder(this).setTitle("开启实时保护").setMessage("Unscroll 使用窗口包名识别当前应用，并展示提醒与休息页；不读取页面文字、聊天或截图。系统锁屏仅在你开启规则开关后尝试一次。你可以随时撤销权限。\n\n接下来：开启 Unscroll 开关 → 确认系统提示 → 返回应用，状态会自动更新。")
   .setPositiveButton("了解，前往开启",(d,w)->openAccessibilitySettings()).setNegativeButton("取消",null).show();
 }
 private void openAccessibilitySettings(){
  Intent details=new Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS");
  details.putExtra("android.intent.extra.COMPONENT_NAME",new ComponentName(this,GuardService.class).flattenToString());
  try{startActivity(details);}catch(ActivityNotFoundException|SecurityException e){openSettings(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}
 }
 private void openAppSettings(){openSettings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,android.net.Uri.parse("package:"+getPackageName())));}
 private void openSettings(Intent intent){
  try{startActivity(intent);}catch(ActivityNotFoundException|SecurityException e){Toast.makeText(this,"无法打开此设置，请在系统设置中查找 Unscroll",Toast.LENGTH_LONG).show();}
 }
 private void renderStats(){
  text("时间去向",28);text("看看时间花在哪里，慢慢找到自己的节奏。",15);
  LinearLayout range=new LinearLayout(this);
  for(int days:new int[]{1,7}){Button b=new Button(this);String label=getString(days==1?R.string.stats_today:R.string.stats_week);b.setText(statsDays==days?getString(R.string.stats_selected,label):label);b.setSelected(statsDays==days);b.setTextColor(statsDays==days?ui.accent:ui.muted);b.setBackground(ui.shape(statsDays==days?ui.soft:ui.surface,14));b.setMinHeight(dp(48));range.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->{statsDays=days;render();});}page.addView(range);
  java.util.List<String> dates=Store.recentDays(statsDays,new Date());
  text(dates.get(0)+(statsDays==1?"":" 至 "+dates.get(dates.size()-1)),14);
  java.util.List<AppCatalog.App> selected=enabledApps();
  java.util.Map<String,Long> totals=new java.util.HashMap<>();
  long total=0;int usedApps=0;
  for(AppCatalog.App app:selected){long value=store.monitoredTime(app.packageName,dates);totals.put(app.packageName,value);total+=value;if(value>0)usedApps++;}
  LinearLayout root=page;page=ui.card(root);text("监测总时长",14);text(duration(total),32);
  text("规则开启 "+selected.size()+" 个 · 有使用记录 "+usedApps+" 个",16);
  text(GuardService.connected?"● 服务已连接":"○ 服务未连接，当前不会新增监测数据",14);
  if(!GuardService.connected)button("快速开启保护",()->{tab="setup";render();});
  page=root;button("刷新统计 · 更新于 "+new java.text.SimpleDateFormat("HH:mm:ss",Locale.ROOT).format(new Date()),this::render);
  if(selected.isEmpty()){text("还没有开启规则的 App",20);button("去开启应用规则",()->{tab="rules";render();});}
  else{
   if(statsDays>1){
    text("每日监测时长",20);page=ui.card(root);
    Map<String,Long> dailyTotals=new LinkedHashMap<>();long peak=1;
    for(String date:dates){long dayTotal=0;for(AppCatalog.App app:selected)dayTotal+=store.monitoredTime(app.packageName,Collections.singletonList(date));dailyTotals.put(date,dayTotal);peak=Math.max(peak,dayTotal);}
    for(String date:dates){long value=dailyTotals.get(date);text(date.substring(5).replace('-','/')+(date.equals(today())?" · 今日":"")+"   "+duration(value),14);ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(1000);bar.setProgress((int)(value*1000.0/peak));ui.tint(bar);page.addView(bar);}
    page=root;
   }
   selected.sort((a,b)->{int comparison=Long.compare(totals.get(b.packageName),totals.get(a.packageName));return comparison==0?a.name.compareTo(b.name):comparison;});
   text("App 用量排行",22);
   int rank=0;
   String today=dates.get(dates.size()-1);
   for(AppCatalog.App app:selected){
    String p=app.packageName;long value=totals.get(p);
    page=ui.card(root);text("# "+(++rank),13);appHeading(app,page);
    text(duration(value)+" · 占比 "+(total==0?"0":String.format(Locale.ROOT,"%.1f",value*100.0/total))+"%",16);
    ProgressBar share=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);share.setMax(1000);share.setProgress(total==0?0:(int)(value*1000.0/total));share.setContentDescription(app.name+" 用量占比");ui.tint(share);page.addView(share);
    long todayTime=store.monitoredTime(p,java.util.Collections.singletonList(today));
    if(store.daily(p)){
     long limit=store.limit(p,today());
     text("今日每日上限："+duration(todayTime)+" / "+store.value(p,"dailyStop",60)+" 分钟"+(todayTime>=limit?" · 已达上限":" · 剩余 "+duration(limit-todayTime)),14);
     ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(1000);progress.setProgress(limit<=0?0:(int)Math.min(1000,todayTime*1000.0/limit));progress.setContentDescription(app.name+" 今日上限进度");ui.tint(progress);page.addView(progress);
    }else text("每日总时长规则未开启",14);
    text("本轮连续："+duration(store.prefs.getLong(p+"used",0))+" · 最近一轮："+duration(store.prefs.getLong(p+"lastSession",0)),14);
    button("调整使用边界",()->edit(app));page=root;
   }
  }
  text("数据仅来自规则开启且服务运行期间的前台监测，不代表系统完整用量。无记录显示 0；关闭规则后会从此页隐藏，历史数据仍保留。",13);
 }
 private String duration(long ms){ms=Math.max(0,ms);long minutes=ms/60000;return minutes>=60?minutes/60+" 小时 "+minutes%60+" 分钟":minutes+" 分 "+ms/1000%60+" 秒";}
 private String ruleSummary(String p){
  return "连续规则："+(store.continuous(p)?store.value(p,"warn",15)+" 分钟提醒 / "+store.value(p,"stop",20)+" 分钟中断 / 休息 "+store.value(p,"rest",5)+" 分钟":"关闭")
   +"\n每日规则："+(store.daily(p)?store.value(p,"dailyWarn",45)+" 分钟提醒 / "+store.value(p,"dailyStop",60)+" 分钟限制至次日":"关闭")
   +"\n"+(store.prefs.getBoolean(p+"lock",false)?"中断时尝试一次锁屏":"显示休息页");
 } private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
 private void renderApps(){
  if(appList==null)return;
  appList.removeAllViews();
  String query=search.trim().toLowerCase(Locale.ROOT);
  java.util.List<AppCatalog.App> sorted=new java.util.ArrayList<>(apps);
  sorted.sort((a,b)->Boolean.compare(store.enabled(b.packageName),store.enabled(a.packageName)));
  int shown=0;
  for(AppCatalog.App app:sorted){
   String p=app.packageName;
   if(enabledOnly&&!store.enabled(p))continue;
   if(!app.name.toLowerCase(Locale.ROOT).contains(query)&&!p.toLowerCase(Locale.ROOT).contains(query))continue;
   shown++;
   LinearLayout card=ui.column();card.setPadding(dp(16),dp(16),dp(16),dp(16));card.setBackground(ui.shape(ui.surface,20));
   LinearLayout row=new LinearLayout(this);row.setGravity(android.view.Gravity.CENTER_VERTICAL);
   ImageView icon=new ImageView(this);icon.setImageDrawable(app.icon);icon.setContentDescription(app.name+" 图标");row.addView(icon,new LinearLayout.LayoutParams(dp(40),dp(40)));
   TextView name=new TextView(this);name.setText(app.name);name.setTextSize(18);name.setTextColor(ui.ink);name.setPadding(dp(12),0,dp(8),0);row.addView(name,new LinearLayout.LayoutParams(0,-2,1));
   Switch toggle=new Switch(this);toggle.setContentDescription(app.name+" 管控开关");toggle.setMinHeight(dp(48));toggle.setMinWidth(dp(48));toggle.setChecked(store.enabled(p)&&app.controllable);toggle.setEnabled(app.controllable);row.addView(toggle);card.addView(row);
   ui.text(card,p,12);
   ui.text(card,app.controllable?ruleSummary(p):"必要系统功能，保持可用",14);
   if(app.controllable){
    ui.button(card,"配置提醒与休息",false,()->edit(app));
    toggle.setOnCheckedChangeListener((view,checked)->{
     if(checked){try{getPackageManager().getPackageInfo(p,0);}catch(android.content.pm.PackageManager.NameNotFoundException e){toggle.setChecked(false);Toast.makeText(this,"应用已卸载，请刷新列表",Toast.LENGTH_SHORT).show();return;}}
     store.setEnabled(p,checked);
     if(checked)promptForProtection();
     if(appCount!=null)appCount.setText(getString(R.string.app_counts,apps.size(),enabledApps().size()));
     if(enabledOnly&&!checked)renderApps();
    });
   }
   LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);params.bottomMargin=dp(12);appList.addView(card,params);
  }
  if(appCount!=null)appCount.setText(getString(R.string.app_counts,apps.size(),enabledApps().size()));
  if(shown==0){ui.text(appList,enabledOnly?"没有符合条件的已开启应用。试试关闭筛选或更换搜索词。":"未找到应用，试试更换搜索词或刷新列表。",15);}
 } private void edit(AppCatalog.App app){
  String p=app.packageName;
  LinearLayout box=ui.column();box.setPadding(dp(20),dp(12),dp(20),dp(16));box.setBackgroundColor(ui.background);
  Switch enabled=ruleSwitch(box,"启用此应用管控",store.enabled(p));enabled.setEnabled(app.controllable);
  ui.text(box,"连续使用 30 分钟、1 小时和 3 小时会收到提醒。切换应用或锁屏后重新计时。",14);
  LinearLayout continuousCard=ui.card(box);
  Switch continuous=ruleSwitch(continuousCard,"自定义连续上限",store.continuous(p));
  ui.text(continuousCard,"到达自定义上限时进入休息时段。",14);
  LinearLayout dailyCard=ui.card(box);
  Switch daily=ruleSwitch(dailyCard,"每日总时长",store.daily(p));
  ui.text(dailyCard,"累计当天的使用时间；到达上限后，限制至次日。切换应用不会清零。",14);
  EditText[] inputs=new EditText[5];
  String[] labels={"提前提醒 · 分钟（1–1439）","连续上限 · 分钟（2–1440）","休息时长 · 分钟（1–60）","提前提醒 · 分钟（1–1439）","每日上限 · 分钟（2–1440）"};
  String[] keys={"warn","stop","rest","dailyWarn","dailyStop"};int[] defaults={15,20,5,45,60};
  for(int i=0;i<5;i++){
   LinearLayout section=i<3?continuousCard:dailyCard;
   TextView label=ui.text(section,labels[i],14);
   inputs[i]=new EditText(this);inputs[i].setId(android.view.View.generateViewId());label.setLabelFor(inputs[i].getId());inputs[i].setContentDescription(labels[i]);inputs[i].setTextColor(ui.ink);inputs[i].setMinHeight(dp(48));inputs[i].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);inputs[i].setSingleLine(true);inputs[i].setText(String.format(Locale.ROOT,"%d",store.value(p,keys[i],defaults[i])));section.addView(inputs[i]);
  }
  LinearLayout options=ui.card(box);Switch lock=ruleSwitch(options,"到达上限时尝试锁屏",store.prefs.getBoolean(p+"lock",false));
  ui.text(options,"可选。仅尝试一次；失败时仍显示休息页。",13);
  TextView preview=ui.text(box,"",14);
  Runnable sync=()->{
   for(int i=0;i<5;i++){boolean active=i<3?continuous.isChecked():daily.isChecked();inputs[i].setEnabled(active);inputs[i].setAlpha(active?1f:0.45f);if(!active)inputs[i].setError(null);}
   preview.setText(!enabled.isChecked()?"保存后管控保持关闭，规则会保留。":!GuardService.connected?"实时服务连接后，规则才会生效。":"保存后规则立即生效；降低上限可能在下次打开目标应用时触发休息或每日限制。");
  };
  enabled.setOnCheckedChangeListener((v,c)->sync.run());continuous.setOnCheckedChangeListener((v,c)->sync.run());daily.setOnCheckedChangeListener((v,c)->sync.run());sync.run();
  ScrollView scroll=new ScrollView(this);scroll.addView(box);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(app.name+" · 使用边界").setView(scroll).setPositiveButton("保存规则",null).setNegativeButton("取消",null).create();
  dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
    int[] values=new int[5];EditText firstInvalid=null;
    for(int i=0;i<5;i++){
     inputs[i].setError(null);values[i]=store.value(p,keys[i],defaults[i]);if(!inputs[i].isEnabled())continue;
     int min=(i==1||i==4)?2:1,max=i==2?60:(i==0||i==3)?1439:1440;
     try{values[i]=Integer.parseInt(inputs[i].getText().toString().trim());if(values[i]<min||values[i]>max)throw new NumberFormatException();}
     catch(NumberFormatException e){inputs[i].setError("请输入 "+min+"–"+max+" 之间的整数");if(firstInvalid==null)firstInvalid=inputs[i];}
    }
    if(firstInvalid==null)for(int index:new int[]{0,3})if(inputs[index].isEnabled()&&values[index]>=values[index+1]){inputs[index].setError("提醒时间必须小于上限");if(firstInvalid==null)firstInvalid=inputs[index];}
    if(firstInvalid!=null){firstInvalid.requestFocus();return;}
    if(enabled.isChecked()){try{getPackageManager().getPackageInfo(p,0);}catch(android.content.pm.PackageManager.NameNotFoundException e){Toast.makeText(this,"应用已卸载，请刷新列表",Toast.LENGTH_SHORT).show();return;}}
    int y=contentScroll.getScrollY();store.saveRules(p,values[0],values[1],values[2],lock.isChecked(),enabled.isChecked(),continuous.isChecked(),daily.isChecked(),values[3],values[4]);dialog.dismiss();render();contentScroll.post(()->contentScroll.scrollTo(0,y));
    Toast.makeText(this,enabled.isChecked()?"使用边界已保存":"规则已保存，请开启此应用管控后使用",Toast.LENGTH_SHORT).show();
    if(enabled.isChecked())promptForProtection();
  }));dialog.show();
 }
 private Switch ruleSwitch(LinearLayout parent,String label,boolean checked){Switch toggle=new Switch(this);toggle.setText(label);toggle.setTextSize(16);toggle.setTextColor(ui.ink);toggle.setMinHeight(dp(56));toggle.setChecked(checked);parent.addView(toggle);return toggle;}
}
