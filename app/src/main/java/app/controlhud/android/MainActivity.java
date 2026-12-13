package app.controlhud.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.*;

public final class MainActivity extends Activity {
 private static final int BG=Color.rgb(13,17,24), CARD=Color.rgb(22,29,40), LINE=Color.rgb(40,53,70);
 private static final int WHITE=Color.rgb(236,242,249), MUTED=Color.rgb(163,177,195), DIM=Color.rgb(131,151,173);
 private static final int MINT=Color.rgb(148,247,203), AMBER=Color.rgb(255,199,132), BLUE=Color.rgb(162,190,255);
 private static final int WATCHLIST=401, SNAPSHOT=402, CONNECTION=403;
 private static final String[] NAV={"HUD","Repos","Work","Settings"};
 private LinearLayout shell,page;
 private ScrollView scroll;
 private int tab;
 private String needsTask;
 private int insetTop,insetBottom;
 private boolean registered,foreground;
 private final Handler ticks=new Handler(Looper.getMainLooper());
 private final Runnable pairingRefresh=new Runnable(){
  @Override public void run(){if(!foreground)return;CodexPairing.poll(MainActivity.this,MainActivity.this::pairingChanged);ticks.postDelayed(this,5000);}
 };
 private void pairingChanged(){if(foreground)draw(true);}
 private final BroadcastReceiver listener=new BroadcastReceiver(){
  @Override public void onReceive(Context c,Intent i){draw(true);String note=i.getStringExtra("note");if(note!=null&&!note.isEmpty())message(note);}
 };
 @Override public void onCreate(Bundle state){
  super.onCreate(state);tab=state==null?route(getIntent()):state.getInt("tab",0);
  needsTask=state==null?needsFrom(getIntent()):state.getString("needsTask");draw(false);
  if(state==null)openDetails(getIntent());
 }
 @Override protected void onSaveInstanceState(Bundle state){super.onSaveInstanceState(state);state.putInt("tab",tab);state.putString("needsTask",needsTask);}
 private int route(Intent i){return (Tasks.OPEN.equals(i.getAction())||Tasks.NEEDS.equals(i.getAction()))?2:Monitor.ACCOUNTS.equals(i.getAction())?3:0;}
 private String needsFrom(Intent i){return Tasks.NEEDS.equals(i.getAction())?i.getStringExtra("detailMatch"):null;}
 @Override protected void onNewIntent(Intent i){super.onNewIntent(i);setIntent(i);tab=route(i);needsTask=needsFrom(i);draw(false);openDetails(i);}
 private void openDetails(Intent i){
  String match=i.getStringExtra("detailMatch"),name=i.getStringExtra("detailName");
  if(Monitor.ALERT.equals(i.getAction()))showMatchingAlert(match,i.getBooleanExtra(AgentHandoff.PREVIEW,false));
  if(Monitor.ACCOUNTS.equals(i.getAction())&&CodexPairing.validId(match))showAccountUsage(match);
  if(ProviderStatus.OPEN.equals(i.getAction())&&ProviderStatus.known(match))showProvider(match);
  if(Sites.OPEN.equals(i.getAction())){
   for(JSONObject result:Sites.ordered(Data.snapshot(this),Data.effectiveConfig(this))){
    if(Incident.sameSite(result,match,name)){showSite(result,i.getBooleanExtra(AgentHandoff.PREVIEW,false));return;}
   }
   message("That website is no longer in the latest watchlist.");
  }
 }
 @Override protected void onStart(){
  super.onStart();
  IntentFilter f=new IntentFilter(RefreshJob.DONE);
  if(Build.VERSION.SDK_INT>=33)registerReceiver(listener,f,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(listener,f);
  registered=true;RefreshJob.ensurePeriodic(this);RefreshJob.request(this,false);draw(true);
 }
 @Override protected void onResume(){super.onResume();foreground=true;draw(true);ticks.post(pairingRefresh);}
 @Override protected void onPause(){foreground=false;ticks.removeCallbacks(pairingRefresh);super.onPause();}
 void onUpdateChanged(){draw(true);}
 @Override protected void onStop(){if(registered){unregisterReceiver(listener);registered=false;}super.onStop();}
 @Override public void onBackPressed(){if(tab!=0)switchTab(0);else super.onBackPressed();}
 private void switchTab(int next){tab=next;needsTask=null;draw(false);}
 private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 private LinearLayout stack(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.VERTICAL);return v;}
 private LinearLayout row(){LinearLayout v=new LinearLayout(this);v.setOrientation(LinearLayout.HORIZONTAL);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
 private void gap(LinearLayout to,int height){View v=new View(this);to.addView(v,new LinearLayout.LayoutParams(1,dp(height)));}
 private GradientDrawable background(int color,int border,int radius){
  GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(border!=0)d.setStroke(dp(1),border);return d;
 }
 private void action(View target, int color,int border,int radius,Runnable handler){
  target.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2D94F7CB),background(color,border,radius),background(Color.WHITE,0,radius)));
  target.setOnClickListener(v->handler.run());target.setFocusable(true);
 }
 private TextView label(String title,int size,int color,boolean bold){
  TextView v=new TextView(this);v.setText(title);v.setTextColor(color);v.setTextSize(size);
  v.setTypeface(Typeface.create(bold?"sans-serif-medium":"sans-serif",Typeface.NORMAL));v.setIncludeFontPadding(false);return v;
 }
 private TextView text(LinearLayout to,String title,int size,int color,boolean bold){
  TextView v=label(title,size,color,bold);to.addView(v,new LinearLayout.LayoutParams(-1,-2));return v;
 }
 private void overline(LinearLayout to,String title,int color){text(to,title,11,color,true).setLetterSpacing(.11f);}
 private void heading(String kicker,String title,String detail){
  overline(page,kicker,MINT);gap(page,7);text(page,title,34,WHITE,true);gap(page,8);text(page,detail,14,MUTED,false);gap(page,22);
 }
 private LinearLayout card(LinearLayout to){
  LinearLayout c=stack();c.setPadding(dp(16),dp(16),dp(16),dp(16));c.setBackground(background(CARD,LINE,18));
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(12);to.addView(c,p);return c;
 }
 private TextView button(LinearLayout to,String title,boolean primary,Runnable handle){
  TextView v=label(title,14,primary?BG:WHITE,true);v.setGravity(Gravity.CENTER);v.setMinHeight(dp(48));v.setPadding(dp(13),dp(8),dp(13),dp(8));
  action(v,primary?MINT:0xff253244,0,12,handle);
  LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(10);to.addView(v,p);return v;
 }
 private void divider(LinearLayout to){
  View v=new View(this);v.setBackgroundColor(LINE);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(1));p.topMargin=dp(12);p.bottomMargin=dp(12);to.addView(v,p);
 }
 private void message(String message){Toast.makeText(this,message,Toast.LENGTH_LONG).show();}
 private void link(String url){
  if(url==null||!url.startsWith("https://"))return;
  try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
  catch(ActivityNotFoundException e){message("No browser is available.");}
 }
 private void draw(boolean keepScroll){
  int before=keepScroll&&scroll!=null?scroll.getScrollY():0;
  shell=stack();shell.setBackgroundColor(BG);shell.setPadding(0,insetTop,0,insetBottom);
  shell.setOnApplyWindowInsetsListener((v,insets)->{
   if(Build.VERSION.SDK_INT>=30){
    android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
    insetTop=bars.top;insetBottom=bars.bottom;v.setPadding(bars.left,insetTop,bars.right,insetBottom);
   }
   return insets;
  });
  scroll=new ScrollView(this);scroll.setClipToPadding(false);scroll.setFillViewport(true);
  page=stack();page.setPadding(dp(18),dp(tab==0?4:20),dp(18),dp(15));scroll.addView(page);shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  if(tab==1)drawRepos();else if(tab==2)drawWork();else if(tab==3)drawSettings();else drawOverview();
  LinearLayout nav=row();nav.setBackgroundColor(CARD);nav.setPadding(dp(12),dp(7),dp(12),dp(7));
  for(int i=0;i<NAV.length;i++){
   final int target=i;
   TextView slot=label(NAV[i],13,i==tab?MINT:MUTED,true);slot.setGravity(Gravity.CENTER);slot.setMinHeight(dp(48));
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);p.leftMargin=dp(3);p.rightMargin=dp(3);nav.addView(slot,p);
   action(slot,i==tab?0xff233B37:CARD,0,12,()->switchTab(target));slot.setSelected(i==tab);
  }
  shell.addView(nav,new LinearLayout.LayoutParams(-1,-2));setContentView(shell);shell.requestApplyInsets();
  if(before>0)scroll.post(()->scroll.scrollTo(0,before));
 }
 private void drawOverview(){
  JSONObject data=Data.snapshot(this),config=Data.effectiveConfig(this),tasks=Tasks.load(this);
  long checked=data.optLong("checked");
  LinearLayout toolbar=row();toolbar.setMinimumHeight(dp(52));page.addView(toolbar);
  TextView title=label("Control HUD",24,WHITE,true);toolbar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  String time=checked==0?"Not checked":java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date(checked));
  TextView checkedAt=label(time,12,MUTED,false);checkedAt.setContentDescription(checked==0?"Not checked yet":"Last check "+Data.at(checked));
  toolbar.addView(checkedAt,new LinearLayout.LayoutParams(-2,-2));
  TextView refresh=label("↻",23,MINT,true);refresh.setGravity(Gravity.CENTER);refresh.setContentDescription("Refresh status");
  action(refresh,BG,0,10,()->{RefreshJob.request(this,true);message("Refresh requested.");});toolbar.addView(refresh,new LinearLayout.LayoutParams(dp(46),dp(48)));
  hudSection("WEBSITES",Sites.covers(data,config)?"From this phone":"Waiting for checks");
  java.util.List<JSONObject> sites=Sites.ordered(data,config);
  if(!sites.isEmpty()&&Sites.rank(sites.get(0))==0){
   JSONObject top=sites.get(0);
   String age=IncidentTimeline.age(data,top,System.currentTimeMillis());
   String cause=top.optString("name")+" · "+Sites.brief(top);
   if(!age.isEmpty())cause+=" · "+age;
   else if(System.currentTimeMillis()-checked>=IncidentTimeline.STALE)cause+=" · stale check";
   hudLine(page,cause,AMBER,()->showSite(top));
  }
  for(JSONObject result:sites)paintSite(page,result);
  if(sites.isEmpty()){gap(page,8);hudLine(page,"Add your first website",MINT,()->addTarget(true));}
  gap(page,11);
  JSONObject server=Monitor.config(tasks,"server");
  if(server!=null){
   JSONArray alerts=Data.arr(server,"alerts");
   JSONObject alert=alerts.optJSONObject(0);
   String resource=resourceSummary(server);
   hudSection("PRIVATE HOST",Monitor.stale(server)?"Stale":server.optString("label"));
   hudLine(page,alert!=null?alert.optString("title"):resource.isEmpty()?"No alerts reported":resource,alert!=null?AMBER:MUTED,
    ()->{if(alert!=null)showAlert(alert);else showHost(server);});
   gap(page,7);
  }
  else {
   hudSection("SERVER","");
   hudLine(page,Feed.connected(this)?"Server readings unavailable":"Server not connected",MUTED,()->switchTab(3));
  }
  hudSection("CODEX","");
  if(Data.prefs(this).getBoolean("mostRoom",false))paintMostRoom(page);
  codexSlots(page,false);
  drawProviders(page);
 }
 private void drawProviders(LinearLayout into){
  gap(into,14);hudSection("OTHER AI PROVIDERS","");
  for(String id:ProviderStatus.IDS){
   JSONObject provider=ProviderStatus.current(this,id);
   String status=ProviderStatus.status(provider,System.currentTimeMillis());
   hudLine(into,ProviderStatus.label(id)+" · "+status,provider!=null?"Available".equals(status)?MINT:AMBER:MUTED,()->showProvider(id));
  }
 }
 private void showProvider(String id){
  JSONObject provider=ProviderStatus.current(this,id);long now=System.currentTimeMillis();
  LinearLayout body=stack();body.setPadding(dp(20),dp(9),dp(20),dp(12));
  ScrollView scroll=new ScrollView(this);scroll.addView(body);
  text(body,ProviderStatus.status(provider,now),17,WHITE,true);
  gap(body,8);
  if(provider==null){
   text(body,"Connect your own server and publish a "+ProviderStatus.label(id)+" status report. Control HUD does not sign into this provider.",14,MUTED,false);
  }else{
   String source=provider.optString("source"),note=provider.optString("note");
   text(body,"From your server"+(source.isEmpty()?"":" · "+source)+" · "+Hud.observed(provider),12,MUTED,false);
   if(!note.isEmpty()){gap(body,5);text(body,note,13,MUTED,false);}
   if(ProviderStatus.fresh(provider,now)){
    JSONArray info=Data.arr(provider,"metrics"),meters=ProviderStatus.visibleMeters(provider,now);
    for(int i=0;i<info.length();i++){
     JSONObject row=info.optJSONObject(i);if(row!=null){gap(body,6);text(body,row.optString("label")+": "+row.optString("value"),14,WHITE,false);}
    }
    for(int i=0;i<meters.length();i++){
     JSONObject row=meters.optJSONObject(i);if(row==null)continue;
     gap(body,7);text(body,row.optString("label")+" · "+row.optInt("remainingPercent")+"% left",13,BLUE,true);
     ProgressBar progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
     progress.setMax(100);progress.setProgress(row.optInt("remainingPercent"));progress.setProgressTintList(ColorStateList.valueOf(BLUE));body.addView(progress,new LinearLayout.LayoutParams(-1,dp(7)));
     long reset=WidgetPresentation.at(row,"resetAt");
     if(reset>now){gap(body,4);text(body,"Resets "+Data.at(reset),12,DIM,false);}
    }
    if(info.length()==0&&meters.length()==0){gap(body,7);text(body,"No usage or quota reported. Availability does not imply a quota reading.",12,MUTED,false);}
   }
  }
  AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(ProviderStatus.label(id)).setView(scroll).setNegativeButton("Close",null);
  if(provider==null&&!Feed.connected(this))dialog.setPositiveButton("Connect server",(d,w)->ownServer());
  dialog.show();
 }
 private void hudSection(String label,String detail){
  LinearLayout line=row();line.setMinimumHeight(dp(25));page.addView(line);
  TextView left=label(label,11,BLUE,true);left.setLetterSpacing(.12f);line.addView(left,new LinearLayout.LayoutParams(0,-2,1));
  if(!detail.isEmpty())line.addView(label(detail,11,DIM,false));
 }
 private void hairline(LinearLayout into){
  View rule=new View(this);rule.setBackgroundColor(LINE);into.addView(rule,new LinearLayout.LayoutParams(-1,dp(1)));
 }
 private void hudLine(LinearLayout into,String title,int color,Runnable tap){
  hairline(into);
  TextView content=label(title+"  ›",13,color,true);content.setMinHeight(dp(42));content.setGravity(Gravity.CENTER_VERTICAL);
  content.setMaxLines(2);action(content,BG,0,7,tap);into.addView(content,new LinearLayout.LayoutParams(-1,-2));
 }
 private void drawWork(){
  JSONObject snapshot=Tasks.load(this);
  LinearLayout header=row();header.setMinimumHeight(dp(48));page.addView(header);
  TextView title=label("Work status",22,WHITE,true);header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
  if(Feed.connected(this))compactAction(header,"Sync",()->{RefreshJob.request(this,true);message("Sync requested.");});
  int[] counts=Tasks.counts(snapshot);
  JSONArray rows=snapshot==null?new JSONArray():Data.arr(snapshot,"tasks");
  boolean verified=WorkAction.verified(this,snapshot);
  JSONObject readouts=CodexPairing.meterSnapshot(this);JSONArray roster=CodexPairing.roster(this);
  boolean dotConnected=snapshot!=null&&Feed.connected(this)&&"Synced".equals(Feed.source(this));
  hudSection("WORK FEED",dotConnected?"Feed connected · last reported":"Activity unavailable");
  text(page,Tasks.provenance(snapshot,Feed.source(this)),12,MUTED,false);
  if(counts[1]>0)drawTaskGroup(rows,1,counts[1],false);
  if(needsTask!=null&&(!verified||WorkAction.select(snapshot,needsTask)==null)){
   gap(page,6);text(page,"That action is no longer available. Sync to check for updates.",12,MUTED,false);
  }
  if(counts[0]>0)drawTaskGroup(rows,0,counts[0],false);
  if(snapshot==null){gap(page,8);text(page,"No activity shared by your feed yet.",14,MUTED,false);}
  if(counts[2]>0)drawTaskGroup(rows,2,counts[2],false);
  if(roster.length()>0){gap(page,12);hudSection("ACCOUNT-WIDE ACTIVITY","");}
  for(int i=0;i<roster.length();i++){
   JSONObject accountRow=roster.optJSONObject(i);if(accountRow==null)continue;
   String id=accountRow.optString("slot");
   hairline(page);LinearLayout account=row();account.setMinimumHeight(dp(40));page.addView(account);
   TextView label=label(Hud.name(this,id,CodexPairing.meter(this,readouts,id),i+1),14,WHITE,true);
   account.addView(label,new LinearLayout.LayoutParams(0,-2,1));account.addView(label("Activity unavailable",12,MUTED,false));
  }
 }
 private void drawTaskGroup(JSONArray rows,int k,int count,boolean verified){
  gap(page,10);hudSection(k==0?"LAST REPORTED ACTIVE":k==1?"NEEDS YOU":"RECENT",String.valueOf(count));
  int shown=0;
  java.util.List<JSONObject> group=new java.util.ArrayList<>();
  for(int i=0;i<rows.length();i++){
   JSONObject item=rows.optJSONObject(i);if(item!=null&&Tasks.STATUS[k].equals(item.optString("status")))group.add(item);
  }
  if(verified)group.sort(java.util.Comparator.comparingInt(item->item.optString("id").equals(needsTask)?0:item.has("action")?1:2));
  for(JSONObject item:group){
   if(k==2&&shown>=3)break;shown++;
   hairline(page);LinearLayout block=stack();block.setPadding(0,dp(8),0,dp(8));page.addView(block);
   boolean focused=verified&&item.has("action")&&item.optString("id").equals(needsTask);
   if(focused){block.setBackground(background(0xff253244,LINE,12));block.setPadding(dp(10),dp(10),dp(10),dp(10));}
   text(block,item.optString("title"),14,k==1?AMBER:WHITE,true);
   String note=item.optString("note");if(!note.isEmpty()){gap(block,4);text(block,note,13,MUTED,false);}

  }
 }
 private void drawRepos(){
  heading("CONTROL HUD / REPOS","Deploys & commits","A merged commit isn’t necessarily running live.");
  showDeployments();
  gap(page,12);
  listings("Watchlist","repos",Data.snapshot(this));
 }
 private void showDeployments(){
  hudSection("DEPLOY RECEIPTS","");
  JSONObject privateFeed=Tasks.load(this);
  JSONArray rows=Feed.verified(this)&&privateFeed!=null?Data.arr(privateFeed,DeploymentReceipts.KEY):new JSONArray();
  JSONArray repos=Data.arr(Data.config(this),"repos");
  int shown=0;
  for(int j=0;j<repos.length();j++){
   JSONObject pinned=repos.optJSONObject(j);if(pinned==null)continue;
   for(int i=0;i<rows.length();i++){
    JSONObject item=rows.optJSONObject(i);
    if(item==null||!pinned.optString("repo").equalsIgnoreCase(item.optString("repo")))continue;
    final String title=pinned.optString("name")+" · "+item.optString("environment");
    final String run=item.optString("workflow_run_url"),live=item.optString("live_url"),merge=item.optString("merge_url");
    final boolean stale=DeploymentReceipts.stale(item,System.currentTimeMillis());
    final boolean verified="verified".equals(item.optString("live_status"));
    String label=verified?"Live verified · "+DeploymentReceipts.shortSha(item.optString("live_sha")):"Live not verified";
    hudLine(page,title+" · "+label+(stale?" · old evidence":""),verified&&!stale?MINT:MUTED,()->{
     AlertDialog.Builder d=new AlertDialog.Builder(this).setTitle(title).setMessage(deployDetail(item,stale)).setNegativeButton("Close",null);
     if(!run.isEmpty())d.setPositiveButton("Open exact run",(dlg,w)->link(run));
     else if(!merge.isEmpty())d.setPositiveButton("Open merged PR",(dlg,w)->link(merge));
     if(!live.isEmpty())d.setNeutralButton("Open site",(dlg,w)->link(live));
     d.show();
    });
    shown++;
   }
  }
  if(shown==0)text(page,"No verified deploy receipts from the private feed yet.",13,MUTED,false);
 }
 private String stamp(JSONObject item,String key){
  long time=DeploymentReceipts.millis(item.optString(key));
  return time<=0?"":" · "+Data.at(time);
 }
 private String deployDetail(JSONObject item,boolean stale){
  String candidate=DeploymentReceipts.shortSha(item.optString("sha"));
  String merged=item.optString("merged_at").isEmpty()?"Merge not verified":"PR merged · "+candidate+stamp(item,"merged_at");
  String ci;
  switch(item.optString("workflow_status")){
   case "passed":ci="Deploy passed";break;
   case "failed":ci="Deploy failed";break;
   case "running":ci="Deploy running";break;
   default:ci="Deploy result unavailable";
  }
  if(!"unavailable".equals(item.optString("workflow_status")))ci+=" · "+candidate+stamp(item,"workflow_completed_at");
  boolean live="verified".equals(item.optString("live_status"));
  String actual=live?"Live verified · "+DeploymentReceipts.shortSha(item.optString("live_sha"))+stamp(item,"live_verified_at"):"Live not verified";
  return merged+"\n"+ci+"\n"+actual+"\n\n"+(stale?"Older evidence":"Evidence collected")+stamp(item,"observed_at");
 }
 private void showHost(JSONObject server){
  new AlertDialog.Builder(this).setTitle(server.optString("label")).setMessage(Monitor.freshness(server)+"\n\n"+resourceSummary(server))
   .setPositiveButton("Close",null).show();
 }
 private String resourceSummary(JSONObject health){
  java.util.List<String> labels=new java.util.ArrayList<>();
  if(health.has("diskPercent"))labels.add("Disk used "+health.optInt("diskPercent")+"%");
  if(health.has("memoryPercent"))labels.add("Memory used "+health.optInt("memoryPercent")+"%");
  if(health.has("load1m"))labels.add("CPU load (1 min) "+String.format(java.util.Locale.getDefault(),"%.2f",health.optDouble("load1m")));
  return android.text.TextUtils.join("  ·  ",labels);
 }
 private void paintSite(LinearLayout host,JSONObject result){
  hairline(host);
  LinearLayout container=row();container.setMinimumHeight(dp(49));container.setPadding(0,dp(5),dp(1),dp(5));
  host.addView(container,new LinearLayout.LayoutParams(-1,-2));
  boolean good=Sites.good(result);String state=Sites.state(result);int tone=good?MINT:Sites.UNKNOWN.equals(state)?MUTED:AMBER;
  View marker=new View(this);marker.setBackground(background(tone,0,3));
  LinearLayout.LayoutParams dot=new LinearLayout.LayoutParams(dp(6),dp(6));dot.rightMargin=dp(11);container.addView(marker,dot);
  LinearLayout copy=stack();container.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
  text(copy,result.optString("name"),15,WHITE,true);
  gap(copy,3);TextView reason=text(copy,Sites.detail(result),12,MUTED,false);reason.setMaxLines(2);
  String badge=good?"UP":Sites.UNKNOWN.equals(state)?"WAIT":Sites.UNREACHABLE.equals(state)?"NO REPLY":Sites.REDIRECT.equals(state)?"REDIRECT":"ERROR";
  TextView tag=label(badge,10,tone,true);tag.setPadding(dp(6),dp(4),dp(6),dp(4));tag.setBackground(background(good?0xff18332d:0xff281f23,0,5));
  container.addView(tag,new LinearLayout.LayoutParams(-2,-2));
  TextView arrow=label("›",17,DIM,true);arrow.setGravity(Gravity.END);container.addView(arrow,new LinearLayout.LayoutParams(dp(17),-2));
  container.setContentDescription(result.optString("name")+", "+state+", "+Sites.detail(result));
  action(container,BG,0,7,()->showSite(result));
 }
 private void showSite(JSONObject result){showSite(result,false);}
 private void showSite(JSONObject result,boolean preview){
  JSONObject snap=Data.snapshot(this);long checked=snap.optLong("checked");String url=result.optString("url");
  long now=System.currentTimeMillis();JSONObject history=IncidentTimeline.entry(snap,result);
  long first=history.optLong("firstFailed"),last=history.optLong("lastSuccess");
  String observation=Sites.UNKNOWN.equals(Sites.state(result))?"No usable phone check yet.":IncidentTimeline.checkedText(snap,now);
  if(first>0&&Sites.rank(result)==0)observation+="\nFirst failure seen: "+Data.at(first);
  observation+="\nLast successful phone check: "+(last<=0?"not recorded":Data.at(last));
  JSONObject server=Monitor.config(Tasks.load(this),"server");
  if(server!=null){JSONArray observations=Data.arr(server,"sites");for(int i=0;i<observations.length();i++){
   JSONObject site=observations.optJSONObject(i);
   if(site==null||!samePublicSite(url,site.optString("url")))continue;
   observation+="\n\nServer feed: "+site.optString("state")+" · "+Monitor.freshness(server);
   String note=site.optString("note");if(!note.isEmpty())observation+="\n"+note;break;
  }}
  issueDialog(result.optString("name"),Sites.state(result)+" · "+Sites.detail(result)+"\n\n"+observation,
   Incident.site(result,checked),url,()->{RefreshJob.request(this,true);message("Website check requested.");},preview);
 }
 private static boolean samePublicSite(String a,String b){
  try{
   java.net.URI x=new java.net.URI(a),y=new java.net.URI(b);
   if(!"https".equalsIgnoreCase(x.getScheme())||!"https".equalsIgnoreCase(y.getScheme())||x.getHost()==null||!x.getHost().equalsIgnoreCase(y.getHost())||x.getPort()!=y.getPort())return false;
   String left=x.normalize().getPath().replaceAll("/+$",""),right=y.normalize().getPath().replaceAll("/+$","");
   return left.equals(right);
  }catch(Exception e){return false;}
 }
 private void issueDialog(String title,String detail,String report,String url,Runnable retry,boolean preview){
  if(preview){reviewAgentPrompt(report);return;}
  LinearLayout body=stack();body.setPadding(dp(20),dp(9),dp(20),dp(10));
  text(body,detail,14,WHITE,false);gap(body,12);
  text(body,"Review a short incident prompt, then choose an app to open it.",12,MUTED,false);
  AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(body).setNegativeButton("Close",null).create();
  if(!AgentHandoff.prompt(report).isEmpty())button(body,"Send to agent",true,()->{dialog.dismiss();reviewAgentPrompt(report);});
  button(body,"Copy details",false,()->{
   getSystemService(android.content.ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Control HUD incident",report));
   message("Incident details copied.");
  });
  if(url!=null&&!url.isEmpty())button(body,"Open site",false,()->link(url));
  if(retry!=null)button(body,"Retry check",false,retry);
  dialog.show();
 }
 private void reviewAgentPrompt(String report){
  String prompt=AgentHandoff.prompt(report);
  if(prompt.isEmpty()){message("No safe incident prompt is available.");return;}
  ScrollView scrollView=new ScrollView(this);LinearLayout body=stack();body.setPadding(dp(20),dp(12),dp(20),dp(10));
  scrollView.addView(body);
  text(body,prompt,14,WHITE,false);gap(body,13);
  text(body,"Choose an app that accepts shared text. It decides where the draft opens; review it there before sending.",12,MUTED,false);
  new AlertDialog.Builder(this).setTitle("Review agent prompt").setView(scrollView)
   .setNegativeButton("Cancel",null).setPositiveButton("Choose app",(dialog,which)->{
    try{startActivity(Intent.createChooser(AgentHandoff.send(prompt),"Send to agent"));}
    catch(ActivityNotFoundException ignored){message("No app accepts this prompt. You can copy the details instead.");}
   }).show();
 }
 private void codexSlots(LinearLayout into,boolean settings){
  boolean configured=CodexPairing.configured(this);
  JSONObject codex=CodexPairing.meterSnapshot(this);
  JSONArray registered=CodexPairing.roster(this);
  for(int i=0;i<registered.length();i++){
   JSONObject row=registered.optJSONObject(i);if(row==null)continue;
   final String index=row.optString("slot");if(!CodexPairing.validId(index))continue;
   String state=CodexPairing.state(index);
   JSONObject meter=("connected".equals(state)||"unknown".equals(state)&&CodexPairing.lastConnected(this,index))?CodexPairing.meter(this,codex,index):null;
   String title=Hud.name(this,index,meter,i+1);
   hairline(into);
   LinearLayout block=stack();block.setPadding(0,dp(8),0,dp(8));into.addView(block);
   LinearLayout line=row();line.setMinimumHeight(dp(38));block.addView(line);
   LinearLayout copy=stack();line.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
   text(copy,title,14,WHITE,true);gap(copy,3);
   String knownEmail=meter==null?CodexPairing.knownEmail(this,index):meter.optString("accountEmail",CodexPairing.knownEmail(this,index));
   if(settings&&Hud.validEmail(knownEmail)&&!title.equals(knownEmail)){text(copy,knownEmail,12,MUTED,false);gap(copy,3);}
   text(copy,meter==null&&"connected".equals(state)?"Connected · waiting for a usage reading":CodexPairing.describe(state),12,MUTED,false);
   if(CodexPairing.busy(index)){
    TextView wait=label("Working…",12,MUTED,false);line.addView(wait);
   }else if("connected".equals(state)){
    if(settings) compactAction(line,"Manage",()->accountMenu(index));
   }else if("awaiting_approval".equals(state)&&CodexPairing.approval(index)!=null){
    compactAction(line,"Open sign-in",()->showPairing(index));
   }else{
    compactAction(line,"Connect",()->connectSlot(index));
   }
   if(settings&&!"connected".equals(state))compactAction(line,"Manage",()->accountMenu(index));
   if(meter!=null&&!settings){
    JSONObject a=Hud.reading(meter,0),b=Hud.reading(meter,1);
    if(a!=null||b!=null){
     usageLine(block,title,Hud.NAMES[0],codex,a);
     usageLine(block,title,Hud.NAMES[1],codex,b);
    }else if(Hud.reading(meter,2)!=null)usageLine(block,title,Hud.legacyLabel(meter),codex,meter);
    else text(block,"5-hour and weekly readings unavailable.",12,MUTED,false);
   }
  }
  if(CodexPairing.rosterBusy())text(into,"Updating account list…",12,DIM,false);
  else compactAction(rowFor(into),"Add account",this::addAccount);
  String rosterNote=CodexPairing.rosterNotice();
  if(!rosterNote.isEmpty())text(into,rosterNote,12,AMBER,false);
 }
 private LinearLayout rowFor(LinearLayout page){LinearLayout line=row();page.addView(line);return line;}
 private void addAccount(){
  if(!CodexPairing.configured(this)){pick(CONNECTION);return;}
  new AlertDialog.Builder(this).setTitle("Add a Codex account")
   .setMessage("Create another account slot, then use Connect to sign in to it.")
   .setNegativeButton("Cancel",null).setPositiveButton("Add account",(d,w)->CodexPairing.rosterRequest(this,"POST",null,this::pairingChanged)).show();
 }
 private void usageLine(LinearLayout into,String account,String label,JSONObject codex,JSONObject reading){
  gap(into,6);
  if(reading==null){text(into,label+" · unavailable",12,MUTED,false);return;}
  int left=Hud.remaining(reading);boolean stale=CodexPairing.stale(codex,reading);
  text(into,label+" · "+left+"% left"+(stale?" · stale":""),12,stale?MUTED:BLUE,true);
  ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
  bar.setMax(100);bar.setProgress(left);bar.setProgressTintList(ColorStateList.valueOf(stale?DIM:BLUE));
  bar.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));bar.setContentDescription(account+", "+label+", "+left+" percent left");
  gap(into,4);into.addView(bar,new LinearLayout.LayoutParams(-1,dp(5)));
  String reset=reading.optString("resetsAt");
  String countdown=WidgetPresentation.reset(reading,System.currentTimeMillis());
  if(!stale&&!reset.isEmpty()&&!countdown.isEmpty()){gap(into,3);text(into,countdown,11,DIM,false);}
 }
 private void showAccountUsage(String id){
  JSONArray roster=CodexPairing.roster(this);
  for(int i=0;i<roster.length();i++){
   JSONObject row=roster.optJSONObject(i);if(row==null||!id.equals(row.optString("slot")))continue;
   JSONObject snapshot=CodexPairing.meterSnapshot(this),meter=CodexPairing.meter(this,snapshot,id);
   String title=Hud.name(this,id,meter,i+1);LinearLayout box=stack();box.setPadding(dp(22),dp(8),dp(22),dp(14));
   if(meter==null)text(box,"No usage reading for this account.",13,MUTED,false);
   else for(int k=0;k<2;k++)usageLine(box,title,Hud.NAMES[k],snapshot,Hud.reading(meter,k));
   new AlertDialog.Builder(this).setTitle(title).setView(box).setPositiveButton("Close",null).show();return;
  }
  message("That account is no longer connected.");
 }
 private void paintMostRoom(LinearLayout into){
  JSONObject snapshot=CodexPairing.meterSnapshot(this);JSONArray roster=CodexPairing.roster(this);
  if(snapshot==null)return;
  long now=System.currentTimeMillis();
  for(int k=0;k<2;k++){
   int max=-1,count=0,joint=0;String bestId="",bestName="";
   for(int j=0;j<roster.length();j++){
    JSONObject row=roster.optJSONObject(j);if(row==null)continue;
    String id=row.optString("slot"),status=CodexPairing.state(id);
    if(!"connected".equals(status)&&!("unknown".equals(status)&&CodexPairing.lastConnected(this,id)))continue;
    JSONObject meter=CodexPairing.meter(this,snapshot,id),reading=Hud.reading(meter,k);
    if(reading==null||CodexPairing.stale(snapshot,reading)||WidgetPresentation.reset(reading,now).isEmpty())continue;
    int pct=Hud.remaining(reading);count++;
    if(pct>max){max=pct;joint=1;bestId=id;bestName=Hud.name(this,id,meter,j+1);}else if(pct==max)joint++;
   }
   if(count<2)continue;
   String id=bestId;
   if(joint>1)text(into,"Most room · "+Hud.NAMES[k]+" · "+max+"% left ("+joint+" tied)",12,BLUE,true);
   else hudLine(into,"Most room · "+Hud.NAMES[k]+" · "+bestName+" · "+max+"% left",BLUE,()->showAccountUsage(id));
  }
 }
 private void accountMenu(String index){
  String[] choices=CodexPairing.legacy(index)?new String[]{"Rename","Disconnect account"}:new String[]{"Rename","Disconnect account","Remove slot"};
  new AlertDialog.Builder(this).setTitle("Codex account").setItems(choices,(d,w)->{
   if(w==0)renameSlot(index);else if(w==1)disconnectSlot(index);else removeSlot(index);
  }).setNegativeButton("Cancel",null).show();
 }
 private void removeSlot(String id){
  new AlertDialog.Builder(this).setTitle("Remove account slot?")
   .setMessage("Control HUD will disconnect it and remove this slot. This does not delete your ChatGPT account.")
   .setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->CodexPairing.rosterRequest(this,"DELETE",id,this::pairingChanged)).show();
 }
 private void renameSlot(String index){
  EditText input=new EditText(this);input.setSingleLine(true);input.setHint("Optional display name");
  input.setText(Data.prefs(this).getString(CodexPairing.pref("codexAlias",index),""));
  AlertDialog d=new AlertDialog.Builder(this).setTitle("Name account").setView(input).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
  d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   String name=input.getText().toString().trim();if(!name.isEmpty()&&!Hud.validName(name)){input.setError("Use up to 28 characters, not an email address.");return;}
   Data.prefs(this).edit().putString(CodexPairing.pref("codexAlias",index),name).apply();ControlWidget.render(this);d.dismiss();draw(true);
  }));d.show();
 }
 private void compactAction(LinearLayout row,String text,Runnable handler){
  TextView button=label(text,12,MINT,true);button.setMinHeight(dp(44));button.setGravity(Gravity.CENTER);
  button.setPadding(dp(11),0,dp(11),0);row.addView(button,new LinearLayout.LayoutParams(-2,-2));action(button,0xff233B37,0,10,handler);
 }
 private void connectSlot(String index){
  if(!CodexPairing.configured(this)){
   new AlertDialog.Builder(this).setTitle("Connect Codex account")
    .setMessage("Set up Control HUD first. Then you can sign in through OpenAI.")
    .setNegativeButton("Cancel",null).setPositiveButton("Set up Control HUD",(d,w)->pick(CONNECTION)).show();return;
  }
  new AlertDialog.Builder(this).setTitle("Connect Codex account")
   .setMessage("Control HUD will request a one-time code. Choose the intended account on the official OpenAI page. Do not share the code.")
   .setNegativeButton("Cancel",null).setPositiveButton("Get sign-in code",(d,w)->CodexPairing.request(this,index,"POST",this::pairingChanged)).show();
 }
 private void showPairing(String index){
  JSONObject approval=CodexPairing.approval(index);
  if(approval==null){message("The code expired. Start a new sign-in.");pairingChanged();return;}
  String code=approval.optString("userCode");
  new AlertDialog.Builder(this).setTitle("Codex account approval")
   .setMessage("Enter this code only on auth.openai.com after choosing the account you want to link. Never share it.\n\n"+code)
   .setNegativeButton("Close",null).setPositiveButton("Open OpenAI sign-in",(d,w)->link(CodexPairing.VERIFY)).show();
 }
 private void disconnectSlot(String index){
  new AlertDialog.Builder(this).setTitle("Disconnect Codex account?")
   .setMessage("Control HUD will stop collecting usage for this slot. Your ChatGPT account is not deleted or signed out elsewhere.")
   .setNegativeButton("Cancel",null).setPositiveButton("Disconnect",(d,w)->CodexPairing.request(this,index,"DELETE",this::pairingChanged)).show();
 }
 private void showMatchingAlert(String match,boolean preview){
  JSONObject server=Monitor.config(Tasks.load(this),"server");
  JSONArray alerts=server==null?new JSONArray():Data.arr(server,"alerts");
  for(int i=0;i<alerts.length();i++){
   JSONObject alert=alerts.optJSONObject(i);
   if(match!=null&&match.equals(Incident.key(alert))){showAlert(alert,preview);return;}
  }
  message("That server alert is no longer in the latest health check.");
 }
 private void showAlert(JSONObject alert){showAlert(alert,false);}
 private void showAlert(JSONObject alert,boolean preview){
  String title=alert.optString("title"),summary=alert.optString("summary"),url=alert.optString("url");
  String at=alert.optString("observedAt");
  String detail=at.isEmpty()?summary:summary+"\n\nObserved "+Data.at(java.time.Instant.parse(at).toEpochMilli());
  issueDialog(title,detail,Incident.host(alert),url,()->{RefreshJob.request(this,true);message("Server refresh requested.");},preview);
 }
 private void listings(String title,String key,JSONObject data){
  LinearLayout c=card(page);text(c,title,18,WHITE,true);
  JSONArray values=Data.arr(data,key);
  if(values.length()==0){gap(c,9);text(c,data.optLong("checked")==0?"Waiting for first check.":"No targets on this watchlist.",13,MUTED,false);return;}
  for(int i=0;i<values.length();i++){
   JSONObject item=values.optJSONObject(i);if(item==null)continue;
   divider(c);String status=item.optString("status");
   String tintTitle=item.optString("name");String url=item.optString("url");
   TextView name=text(c,tintTitle+"  ↗",15,WHITE,true);if(!url.isEmpty()){name.setMinHeight(dp(40));name.setGravity(Gravity.CENTER_VERTICAL);action(name,CARD,0,8,()->link(url));}
   JSONArray commits=Data.arr(item,"commits");
   if(commits.length()==0){text(c,status,13,"Up".equals(status)?MINT:AMBER,true);continue;}
   for(int j=0;j<commits.length();j++){
    JSONObject commit=commits.optJSONObject(j);if(commit==null)continue;
    String when=commit.optString("date");if(when.length()>=10)when=when.substring(0,10);
    if(j>0)gap(c,9);text(c,commit.optString("sha")+"  "+when,11,DIM,true);gap(c,4);
    text(c,commit.optString("message"),13,MUTED,false).setMaxLines(2);
   }
  }
 }
 private EditText input(LinearLayout box,String hint,boolean secret){
  EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);
  if(secret)e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
  box.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;
 }
 private void ownServer(){
  new AlertDialog.Builder(this).setTitle("Connect your server")
   .setItems(new String[]{"Import setup file (fastest)","Enter address and token","See hosting options"},
    (d,which)->{if(which==0)pick(CONNECTION);else if(which==1)manualServer();else showSetupOptions();})
   .setNegativeButton("Not now",null).show();
 }
 private void showSetupOptions(){
  new AlertDialog.Builder(this).setTitle("No server required")
   .setMessage("Add public websites or GitHub repositories to your watchlist without a server. For private readings, use your own HTTPS feed. Gateway is optional.")
   .setNegativeButton("Close",null).setPositiveButton("Self-hosting guide",(d,w)->link("https://github.com/dutchiono/control-hud/blob/main/server/README.md")).show();
 }
 private void manualServer(){
  LinearLayout box=stack();box.setPadding(dp(18),0,dp(18),0);
  EditText host=input(box,"https://hud.example.org",false),secret=input(box,"Private feed token",true);
  host.setText(Feed.endpoint(this));
  AlertDialog d=new AlertDialog.Builder(this).setTitle("Connect your server").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Connect",null).create();
  d.setOnShowListener(x->{
   if(d.getWindow()!=null)d.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
   d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
    host.setError(null);secret.setError(null);
    String origin;
    try{origin=Endpoint.origin(host.getText().toString());}
    catch(JSONException e){host.requestFocus();host.setError(e.getMessage());return;}
    try{ConnectionSetup config=ConnectionSetup.manual(origin,secret.getText().toString().trim());secret.setText("");d.dismiss();trySetup(config);}
    catch(JSONException e){secret.requestFocus();secret.setError(e.getMessage());}
   });
  });d.show();
 }
 private void reviewSetup(ConnectionSetup setup){
  new AlertDialog.Builder(this).setTitle("Review connection")
   .setMessage(setup.description()).setNegativeButton("Cancel",null)
   .setPositiveButton("Connect",(d,w)->trySetup(setup)).show();
 }
 private void trySetup(ConnectionSetup setup){
  if(!setup.hasFeed()){saveSetup(setup);return;}
  message("Checking your server…");
  Data.NET.submit(()->{
   String issue="";
   try{Feed.probe(setup.feedOrigin,setup.feedToken);}
   catch(java.net.UnknownHostException e){issue="Could not find that server. Check the hostname.";}
   catch(java.net.SocketTimeoutException e){issue="The server did not reply in time.";}
   catch(javax.net.ssl.SSLException e){issue="Android could not verify the server’s HTTPS certificate.";}
   catch(java.net.ConnectException e){issue="Could not reach the server.";}
   catch(JSONException e){issue="The server did not return a valid Control HUD feed.";}
   catch(java.io.IOException e){String m=e.getMessage();issue=m!=null&&(m.startsWith("The feed")||m.startsWith("That server"))?m:"Could not read the server’s feed.";}
   catch(Exception ignored){issue="Could not check the server’s feed.";}
   final String failure=issue;
   runOnUiThread(()->{if(isFinishing()||isDestroyed())return;
    if(failure.isEmpty())saveSetup(setup);else{
     boolean connected=Feed.connected(this);
     new AlertDialog.Builder(this).setTitle(connected?"Server connection unchanged":"Server not connected")
      .setMessage(connected?failure+" Your existing setup hasn’t changed.":failure)
      .setPositiveButton("OK",null).show();
    }
   });
  });
 }
 private void saveSetup(ConnectionSetup setup){
  try{
   if(setup.hasCodex())CodexPairing.configure(this,setup.codex());
   if(setup.hasFeed())Feed.configure(this,setup.feedOrigin,setup.feedToken);
   switchTab(3);
   if(setup.hasCodex())CodexPairing.poll(this,this::pairingChanged);
   if(setup.hasFeed())message(setup.hasCodex()?"Server verified. Connect your Codex accounts when ready.":"Server verified. Your widget will sync.");
   else message("Codex pairing ready. Choose an account to connect.");
  }catch(Exception e){message("Android couldn’t save all of the connection settings.");}
 }
 private void addTarget(boolean website){
  LinearLayout box=stack();box.setPadding(dp(18),0,dp(18),0);
  EditText name=input(box,"Display name",false),address=input(box,website?"https://example.org/":"owner/repository",false);
  AlertDialog d=new AlertDialog.Builder(this).setTitle(website?"Add website":"Add GitHub repository").setView(box).setNegativeButton("Cancel",null).setPositiveButton("Add",null).create();
  d.setOnShowListener(x->d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
   try{
    JSONObject cfg=new JSONObject(Data.config(this).toString());String section=website?"sites":"repos";
    JSONArray list=Data.arr(cfg,section);String field=website?"url":"repo",target=address.getText().toString().trim();
    for(int i=0;i<list.length();i++)if(target.equals(list.getJSONObject(i).optString(field)))throw new JSONException("That target is already watched.");
    list.put(new JSONObject().put("name",name.getText().toString().trim()).put(field,target));cfg.put(section,list);Data.validate(cfg);
    Data.prefs(this).edit().putString("config",cfg.toString()).apply();RefreshJob.request(this,true);d.dismiss();draw(true);
   }catch(Exception e){address.setError(e.getMessage());}
  }));d.show();
 }
 private void disconnectServer(){
  new AlertDialog.Builder(this).setTitle("Disconnect your server?")
   .setMessage("This removes the saved server token and cached feed from this phone. Your local watchlist stays.")
   .setNegativeButton("Cancel",null).setPositiveButton("Disconnect",(d,w)->{
    try{Feed.configure(this,"","");draw(true);}catch(JSONException e){message("Could not disconnect.");}
   }).show();
 }
 private void drawSettings(){
  gap(page,8);text(page,"Settings",24,WHITE,true);gap(page,13);
  hudSection("SERVER","");
  hairline(page);LinearLayout serverLine=row();serverLine.setMinimumHeight(dp(56));page.addView(serverLine);
  LinearLayout copy=stack();serverLine.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
  boolean connected=Feed.connected(this);JSONObject host=Monitor.config(Tasks.load(this),"server");
  text(copy,connected?(Feed.verified(this)?"Server · Connected":"Server · Set up"):"Server not connected",14,WHITE,true);
  if(connected){gap(copy,4);text(copy,host==null?"Waiting for a server check":Hud.observed(host)+(Monitor.stale(host)?" · stale":""),12,MUTED,false);}
  if(connected)compactAction(serverLine,"Refresh",()->{RefreshJob.request(this,true);message("Refresh requested.");});
  else compactAction(serverLine,"Connect",this::ownServer);
  if(connected){hudLine(page,"Change server connection",MUTED,this::ownServer);hudLine(page,"Disconnect server",MUTED,this::disconnectServer);}
  else text(page,"Optional. Public sites and repos work without a server.",12,MUTED,false);
  hudSection("WATCHLIST","");
  hudLine(page,"Add a website",MINT,()->addTarget(true));
  hudLine(page,"Add a GitHub repository",MINT,()->addTarget(false));
  hudLine(page,"Import watchlist file",MUTED,()->pick(WATCHLIST));
  gap(page,12);
  hudSection("CODEX ACCOUNTS","");
  Switch room=new Switch(this);room.setText("Show which account has most quota left");room.setTextColor(WHITE);room.setChecked(Data.prefs(this).getBoolean("mostRoom",false));
  room.setMinHeight(dp(48));page.addView(room);
  room.setOnCheckedChangeListener((v,on)->{Data.prefs(this).edit().putBoolean("mostRoom",on).apply();ControlWidget.render(this);});
  codexSlots(page,true);
  if(!CodexPairing.configured(this))hudLine(page,"Set up your own Codex bridge",MUTED,()->pick(CONNECTION));
  gap(page,12);hudSection("CLAUDE / GROK / HERMES","");
  text(page,"Optional status from your own server. This is separate from Codex sign-in.",12,MUTED,false);
  if(!connected)hudLine(page,"Connect server for other AI status",MINT,this::ownServer);
  gap(page,12);hudSection("APP","");
  LinearLayout appLine=row();appLine.setMinimumHeight(dp(42));page.addView(appLine);
  String version="Control HUD";
  try{version+=" "+getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception ignored){}
  appLine.addView(label(version,14,WHITE,true),new LinearLayout.LayoutParams(0,-2,1));
 }
 private void pick(int which){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),which);}
 private void confirmClear(){
  new AlertDialog.Builder(this).setMessage("Clear work status from this device?").setNegativeButton("Cancel",null)
   .setPositiveButton("Clear",(dialog,which)->{Data.prefs(this).edit().remove(Tasks.KEY).remove(Feed.SOURCE).apply();ControlWidget.render(this);draw(true);message("Task snapshot cleared.");}).show();
 }
 @Override protected void onActivityResult(int request,int result,Intent value){
  super.onActivityResult(request,result,value);
  if((request!=WATCHLIST&&request!=SNAPSHOT&&request!=CONNECTION)||result!=RESULT_OK||value==null||value.getData()==null)return;
  try{
   String text=Data.read(getContentResolver().openInputStream(value.getData()),32768);
   if(request==CONNECTION){
    reviewSetup(ConnectionSetup.parse(text));return;
   }
   if(request==SNAPSHOT){
    JSONObject next=Tasks.parse(text);
    synchronized(Feed.LOCK){
     JSONObject previous=Tasks.load(this);
     if(previous!=null&&Tasks.time(next)<Tasks.time(previous))throw new JSONException("This file is older than your saved snapshot.");
     Data.prefs(this).edit().putString(Tasks.KEY,Feed.merge(previous,next).toString()).putString(Feed.SOURCE,"Manual").apply();
    }
    ControlWidget.render(this);switchTab(3);message("Snapshot imported.");
   }else{
    JSONObject cfg=new JSONObject(text);Data.validate(cfg);
    Data.prefs(this).edit().putString("config",cfg.toString()).remove("snapshot").apply();
    ControlWidget.render(this);switchTab(0);message("Watchlist imported. Refresh to run it.");
   }
  }catch(Exception e){message(request==CONNECTION?"Invalid feed connection file. No settings were changed.":"Import failed: "+e.getMessage()+" Saved data was not changed.");}
 }
}
