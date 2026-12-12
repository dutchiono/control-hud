package app.controlhud.android;

import android.app.PendingIntent;
import android.appwidget.*;
import android.content.*;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import org.json.*;

public final class ControlWidget extends AppWidgetProvider {
 static final String REFRESH="app.controlhud.android.REFRESH";
 private static final String TAB="app.controlhud.android.WIDGET_TAB";
 private static final int[] TABS={R.id.tab_0,R.id.tab_1,R.id.tab_2};
 private static final String PAGE="app.controlhud.android.CODEX_WIDGET_PAGE";
 private static final int[] BLOCKS={R.id.codex_slot_0,R.id.codex_slot_1};
 private static final int[] NAMES={R.id.account_0,R.id.account_1};
 private static final int[] RESET={R.id.reset_0,R.id.reset_1};
 private static final int[] COMPACT={R.id.compact_0,R.id.compact_1};
 private static final int[] WINDOWS={R.id.windows_0,R.id.windows_1};
 private static final int[][] LABELS={{R.id.label_0_0,R.id.label_0_1},{R.id.label_1_0,R.id.label_1_1}};
 private static final int[][] BARS={{R.id.bar_0_0,R.id.bar_0_1},{R.id.bar_1_0,R.id.bar_1_1}};
 @Override public void onUpdate(Context c,AppWidgetManager m,int[] ids){render(c);RefreshJob.ensurePeriodic(c);RefreshJob.request(c,false);}
 @Override public void onAppWidgetOptionsChanged(Context c,AppWidgetManager m,int id,Bundle options){render(c);}
 @Override public void onReceive(Context c,Intent i){
  super.onReceive(c,i);
  if(REFRESH.equals(i.getAction()))RefreshJob.request(c,true);
  if(TAB.equals(i.getAction())||PAGE.equals(i.getAction())){
   int id=i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,-1),tab=i.getIntExtra("tab",-1);
   int[] known=AppWidgetManager.getInstance(c).getAppWidgetIds(new ComponentName(c,ControlWidget.class));
   if(tab<0||TAB.equals(i.getAction())&&tab>=TABS.length||PAGE.equals(i.getAction())&&tab>=CodexPairing.MAX_SLOTS)return;
   for(int candidate:known)if(candidate==id){Data.prefs(c).edit().putInt((TAB.equals(i.getAction())?"widgetTab":"widgetCodexPage")+id,tab).apply();render(c);return;}
  }
 }
 @Override public void onDeleted(Context c,int[] ids){
  SharedPreferences.Editor e=Data.prefs(c).edit();
  for(int id:ids)e.remove("widgetTab"+id).remove("widgetCodexPage"+id).remove(WidgetSetupActivity.pref(id,"Mode")).remove(WidgetSetupActivity.pref(id,"Key"));
  e.apply();super.onDeleted(c,ids);
 }
 private static PendingIntent tab(Context c,int widget,int page,String action){
  Intent i=new Intent(c,ControlWidget.class).setAction(action).setData(android.net.Uri.parse("controlhud://widget/"+action+"/"+widget+"/"+page))
   .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget).putExtra("tab",page);
  return PendingIntent.getBroadcast(c,0,i,PendingIntent.FLAG_IMMUTABLE);
 }
 private static PendingIntent open(Context c,int request,String action){
  Intent i=new Intent(c,MainActivity.class).setAction(action).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  return PendingIntent.getActivity(c,request,i,PendingIntent.FLAG_IMMUTABLE);
 }
 private static PendingIntent configure(Context c,int widget){
  Intent i=new Intent(c,WidgetSetupActivity.class).setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
   .setData(android.net.Uri.parse("controlhud://widget/config/"+widget)).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widget);
  return PendingIntent.getActivity(c,widget,i,PendingIntent.FLAG_IMMUTABLE);
 }
 private static PendingIntent siteDetail(Context c,JSONObject row,PendingIntent fallback){
  return row==null?fallback:detail(c,5,Sites.OPEN,row.optString("url"),row.optString("name"));
 }
 private static String quotaCountdown(JSONObject reading,String caption,long now){
  String reset=WidgetPresentation.reset(reading,now);return reset.isEmpty()?"":caption+" "+reset;
 }
 private static PendingIntent agent(Context c,String action,String match,String name){
  String id=java.util.UUID.nameUUIDFromBytes((action+"\n"+match+"\n"+name).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
  Intent i=new Intent(c,MainActivity.class).setAction(action).putExtra("detailMatch",match).putExtra("detailName",name)
   .putExtra(AgentHandoff.PREVIEW,true).setData(android.net.Uri.parse("controlhud://agent-review/"+id))
   .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  return PendingIntent.getActivity(c,10,i,PendingIntent.FLAG_IMMUTABLE);
 }
 private static PendingIntent detail(Context c,int request,String action,String match,String name){
  String fingerprint=java.util.UUID.nameUUIDFromBytes((action+"\n"+match+"\n"+name).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
  Intent i=new Intent(c,MainActivity.class).setAction(action).putExtra("detailMatch",match).putExtra("detailName",name)
   .setData(android.net.Uri.parse("controlhud://widget/"+fingerprint))
   .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
  return PendingIntent.getActivity(c,request,i,PendingIntent.FLAG_IMMUTABLE);
 }
 static void render(Context c){
  AppWidgetManager manager=AppWidgetManager.getInstance(c);
  int[] ids=manager.getAppWidgetIds(new ComponentName(c,ControlWidget.class));
  if(ids.length==0)return;
  JSONObject watch=Data.snapshot(c),tasks=Tasks.load(c);
  java.util.List<JSONObject> observed=Sites.ordered(watch,Data.effectiveConfig(c));
  long now=System.currentTimeMillis();
  int up=0;StringBuilder siteRows=new StringBuilder();JSONObject failed=WidgetPresentation.topIncident(observed);
  for(int j=0;j<observed.size();j++){
   JSONObject site=observed.get(j);if(Sites.good(site))up++;
   if(j<5){if(siteRows.length()>0)siteRows.append('\n');siteRows.append(site.optString("name")).append(" · ").append(Sites.brief(site));}
  }
  String glance=observed.isEmpty()?"No sites":failed!=null?failed.optString("name")+" · "+Sites.brief(failed):up+"/"+observed.size()+" sites up";
  JSONObject server=Feed.connected(c)?Monitor.config(tasks,"server"):null,codex=CodexPairing.meterSnapshot(c);
  JSONObject alert=server==null?null:Data.arr(server,"alerts").optJSONObject(0);
  if(failed==null&&alert!=null)glance="Host alert · "+alert.optString("title");
  String serverState=server==null?(Feed.connected(c)?"Server readings unavailable":"Server not connected"):"Server · "+Hud.observed(server)+(Monitor.stale(server)?" · stale":"");
  String serverText=server==null?"":"Disk used "+Hud.resource(server,"diskPercent")+"  ·  Memory used "+Hud.resource(server,"memoryPercent")+"\nCPU load (1 min) "+Hud.resource(server,"load1m");
  PendingIntent app=open(c,0,Intent.ACTION_MAIN),siteView=siteDetail(c,failed,app),
   card=open(c,3,Monitor.ACCOUNTS),alertView=detail(c,4,Monitor.ALERT,Incident.key(alert),null),
   work=open(c,6,Tasks.OPEN);
  JSONObject dotSnapshot=Feed.connected(c)&&"Synced".equals(Feed.source(c))?tasks:null;
  JSONObject actionable=WorkAction.verified(c,dotSnapshot)?WorkAction.select(dotSnapshot,null):null;
  PendingIntent needs=actionable==null?null:detail(c,7,Tasks.NEEDS,actionable.optString("id"),null);
  PendingIntent refresh=PendingIntent.getBroadcast(c,1,new Intent(c,ControlWidget.class).setAction(REFRESH),PendingIntent.FLAG_IMMUTABLE);
  JSONArray roster=CodexPairing.roster(c);
  int pages=Math.max(1,(roster.length()+1)/2);
  java.util.List<JSONObject> eligible=new java.util.ArrayList<>();
  java.util.Map<String,String> roomNames=new java.util.HashMap<>();
  for(int i=0;i<roster.length();i++){
   JSONObject account=roster.optJSONObject(i);if(account==null)continue;
   String slot=account.optString("slot");if(!CodexPairing.validId(slot)||!CodexPairing.lastConnected(c,slot))continue;
   JSONObject meter=CodexPairing.meter(c,codex,slot);
   if(meter!=null){eligible.add(meter);roomNames.put(slot,Hud.name(c,slot,meter,i+1));}
  }
  StringBuilder room=new StringBuilder();
  for(int j=0;j<2;j++){
   JSONObject best=WidgetPresentation.bestRoom(codex,eligible,j,now);
   if(best==null)continue;
   if(room.length()>0)room.append('\n');
   String slot=best.optString("slot");
   room.append("Most room · ").append(Hud.NAMES[j]).append(": ").append(roomNames.get(slot)).append(" ")
    .append(Hud.remaining(Hud.reading(best,j))).append("% left");
  }
  String incidentAge=failed==null?"":IncidentTimeline.age(watch,failed,now);
  if(failed!=null&&incidentAge.isEmpty()&&watch.optLong("checked")>0&&now-watch.optLong("checked")>=IncidentTimeline.STALE)incidentAge="stale check";
  for(int id:ids){
   Bundle opt=manager.getAppWidgetOptions(id);
   boolean landscape=c.getResources().getConfiguration().orientation==android.content.res.Configuration.ORIENTATION_LANDSCAPE;
   int height=opt.getInt(landscape?AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT:AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT,opt.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,245));
   int tab=Data.prefs(c).getInt("widgetTab"+id,0),page=Math.max(0,Math.min(pages-1,Data.prefs(c).getInt("widgetCodexPage"+id,0)));
   String preset=Data.prefs(c).getString(WidgetSetupActivity.pref(id,"Mode"),"all");
   String target=Data.prefs(c).getString(WidgetSetupActivity.pref(id,"Key"),"");
   if(!WidgetPresentation.mode(preset))preset="all";
   boolean singleSite="site".equals(preset),singleAccount="account".equals(preset),singleProvider="provider".equals(preset),singleNeeds="needs".equals(preset);
   boolean all="all".equals(preset);
   if(!all)tab=singleAccount||singleProvider||"codex".equals(preset)?1:singleNeeds||"work".equals(preset)?2:0;
   JSONObject pinnedSite=null;
   if(singleSite)for(JSONObject site:observed)if(target.equals(site.optString("url"))){pinnedSite=site;break;}
   int pinnedPosition=-1;
   if(singleAccount)for(int position=0;position<roster.length();position++){
    JSONObject row=roster.optJSONObject(position);
    if(row!=null&&target.equals(row.optString("slot"))){pinnedPosition=position;break;}
   }
   boolean showBars=height>=(singleAccount?159:pages>1?224:206);
   RemoteViews v=new RemoteViews(c.getPackageName(),R.layout.widget);
   for(int p=0;p<TABS.length;p++){
    v.setOnClickPendingIntent(TABS[p],tab(c,id,p,TAB));
    v.setTextColor(TABS[p],p==tab?0xff94F7CB:0xffA3B1C3);
    v.setInt(TABS[p],"setBackgroundColor",p==tab?0xff233B37:0xff161D28);
   }
   v.setViewVisibility(R.id.widget_tabs,all?View.VISIBLE:View.GONE);
   v.setOnClickPendingIntent(R.id.configure,configure(c,id));
   String heading=singleSite?pinnedSite==null?"Pinned site unavailable":pinnedSite.optString("name"):
    singleAccount?"Pinned Codex account":singleProvider?ProviderStatus.label(target):singleNeeds?"Needs You":tab==0&&(failed!=null||alert!=null)?"Website and host status":glance;
   v.setTextViewText(R.id.quick_check,heading);
   JSONObject issue=singleSite?pinnedSite:failed;
   boolean hasIssue=issue!=null&&!Sites.good(issue)&&!Sites.UNKNOWN.equals(Sites.state(issue));
   boolean hostIssue=!singleSite&&!hasIssue&&alert!=null;
   v.setViewVisibility(R.id.incident_banner,tab==0&&(hasIssue||hostIssue)?View.VISIBLE:View.GONE);
   v.setViewVisibility(R.id.incident_agent,tab==0&&height>=190&&(hasIssue||hostIssue)?View.VISIBLE:View.GONE);
   if(hasIssue){
    v.setOnClickPendingIntent(R.id.incident_agent,agent(c,Sites.OPEN,issue.optString("url"),issue.optString("name")));
    String age=singleSite?IncidentTimeline.age(watch,issue,now):incidentAge;
    v.setTextViewText(R.id.incident_banner,issue.optString("name")+" · "+Sites.brief(issue)+(age.isEmpty()?"":" · "+age));
    v.setOnClickPendingIntent(R.id.incident_banner,siteDetail(c,issue,app));
   }else if(hostIssue){
    v.setOnClickPendingIntent(R.id.incident_agent,agent(c,Monitor.ALERT,Incident.key(alert),null));
    v.setTextViewText(R.id.incident_banner,"Host · "+alert.optString("title"));
    v.setOnClickPendingIntent(R.id.incident_banner,alertView);
   }
   v.setViewVisibility(R.id.server_card,tab==0&&!singleSite?View.VISIBLE:View.GONE);
   v.setViewVisibility(R.id.codex_card,tab==1&&!singleProvider?View.VISIBLE:View.GONE);
   boolean feedOk=Feed.verified(c);
   StringBuilder aiSummary=new StringBuilder();
   PendingIntent aiTap=app;
   if(singleProvider){
    JSONObject provider=feedOk?ProviderStatus.find(tasks,target):null;
    aiSummary.append(ProviderStatus.status(provider,now));
    JSONArray meters=ProviderStatus.visibleMeters(provider,now);
    if(meters.length()>0&&height>=170){
     JSONObject first=meters.optJSONObject(0);
     aiSummary.append(" · ").append(first.optString("label")).append(' ').append(first.optInt("remainingPercent")).append("% left");
    }
    aiTap=detail(c,8,ProviderStatus.OPEN,target,null);
   }else if(feedOk){
    for(String providerId:ProviderStatus.IDS){
     JSONObject provider=ProviderStatus.find(tasks,providerId);if(provider==null)continue;
     if(aiSummary.length()!=0)aiSummary.append(" · ");
     aiSummary.append(ProviderStatus.label(providerId)).append(' ').append(ProviderStatus.status(provider,now));
    }
   }
   v.setViewVisibility(R.id.provider_status,tab==1&&aiSummary.length()>0&&(singleProvider||!singleAccount&&height>=218)?View.VISIBLE:View.GONE);
   v.setTextViewText(R.id.provider_status,aiSummary.toString());
   v.setOnClickPendingIntent(R.id.provider_status,aiTap);
   v.setViewVisibility(R.id.codex_pages,!singleAccount&&pages>1?View.VISIBLE:View.GONE);
   v.setViewVisibility(R.id.codex_none,(singleAccount?pinnedPosition<0:roster.length()==0)?View.VISIBLE:View.GONE);
   v.setTextViewText(R.id.codex_none,singleAccount?"Pinned account unavailable":"No accounts set up");
   v.setViewVisibility(R.id.codex_room,!singleAccount&&height>=236&&room.length()>0&&Data.prefs(c).getBoolean("mostRoom",false)?View.VISIBLE:View.GONE);
   v.setTextViewText(R.id.codex_room,room.toString());
   v.setTextViewText(R.id.codex_page,"Accounts "+(page+1)+"/"+pages);
   v.setOnClickPendingIntent(R.id.codex_prev,tab(c,id,(page+pages-1)%pages,PAGE));
   v.setOnClickPendingIntent(R.id.codex_next,tab(c,id,(page+1)%pages,PAGE));
   v.setViewVisibility(R.id.work_detail,tab==2&&(height>=158||actionable!=null)?View.VISIBLE:View.GONE);
   v.setTextViewText(R.id.server_state,serverState);
   v.setTextViewText(R.id.server_metrics,serverText);
   v.setViewVisibility(R.id.server_metrics,server!=null&&height>=192?View.VISIBLE:View.GONE);
   v.setViewVisibility(R.id.codex_checked,tab==1&&!singleProvider&&showBars&&codex!=null?View.VISIBLE:View.GONE);
   boolean anyStale=false;
   for(int i=0;i<2;i++){
    int position=singleAccount?(i==0?pinnedPosition:-1):page*2+i;
    JSONObject registered=roster.optJSONObject(position);
    String slot=registered==null?"":registered.optString("slot");
    boolean present=CodexPairing.validId(slot);
    v.setViewVisibility(BLOCKS[i],present?View.VISIBLE:View.GONE);
    if(!present)continue;
    JSONObject meter=CodexPairing.lastConnected(c,slot)?CodexPairing.meter(c,codex,slot):null;
    v.setTextViewText(NAMES[i],Hud.name(c,slot,meter,position+1));
    v.setOnClickPendingIntent(BLOCKS[i],detail(c,3,Monitor.ACCOUNTS,slot,null));
    JSONObject a=Hud.reading(meter,0),b=Hud.reading(meter,1);
    boolean bothGrouped=showBars&&(a!=null||b!=null);
    v.setViewVisibility(WINDOWS[i],bothGrouped?View.VISIBLE:View.GONE);
    v.setViewVisibility(COMPACT[i],bothGrouped||height<166?View.GONE:View.VISIBLE);
    String compact=CodexPairing.lastConnected(c,slot)?"Usage unavailable":"Codex not connected";
    if(a!=null||b!=null){
     boolean old=(a!=null&&CodexPairing.stale(codex,a))||(b!=null&&CodexPairing.stale(codex,b));anyStale|=old;
     compact=(old?"Stale · ":"")+(a==null?"":compactUsage(a,0))+((a!=null&&b!=null)?" / ":"")+(b==null?"":compactUsage(b,1))+" left";
    }
    else if(meter!=null&&Hud.reading(meter,2)!=null)compact=Hud.legacyLabel(meter)+" "+Hud.remaining(meter)+"% left"+(CodexPairing.stale(codex,meter)?" · stale":"");
    v.setTextViewText(COMPACT[i],compact);
    String reset5=a==null||CodexPairing.stale(codex,a)?"":quotaCountdown(a,"5h",now);
    String resetW=b==null||CodexPairing.stale(codex,b)?"":quotaCountdown(b,"Week",now);
    String countdown=reset5+(reset5.isEmpty()||resetW.isEmpty()?"":" · ")+resetW;
    v.setTextViewText(RESET[i],countdown);
    v.setViewVisibility(RESET[i],!countdown.isEmpty()&&(singleAccount||height>=248)?View.VISIBLE:View.GONE);
    for(int j=0;j<2;j++){
     JSONObject reading=j==0?a:b;
     boolean staleReading=CodexPairing.stale(codex,reading);
     String label=Hud.NAMES[j]+" · "+(reading==null?"—":Hud.remaining(reading)+"% left");
     v.setTextViewText(LABELS[i][j],label);
     v.setViewVisibility(BARS[i][j],reading!=null?View.VISIBLE:View.INVISIBLE);
     v.setProgressBar(BARS[i][j],100,reading==null?0:Hud.remaining(reading),false);
     v.setContentDescription(BARS[i][j],label+(reading!=null&&staleReading?", stale":""));
    }
   }
   v.setTextViewText(R.id.codex_checked,codex==null?"":"Codex · "+Hud.observed(codex)+(anyStale?" · stale":""));
   String focusSite=pinnedSite==null?"Pinned site no longer on this watchlist":Sites.state(pinnedSite)+" · "+Sites.detail(pinnedSite);
   v.setTextViewText(R.id.site_rows,singleSite?focusSite:siteRows.length()==0?"No site results":siteRows.toString());
   String top=Hud.dotFresh(dotSnapshot)?Hud.topDotWork(dotSnapshot):"";
   v.setTextViewText(R.id.dot_glance,Hud.dotReadout(dotSnapshot));
   v.setTextViewText(R.id.dot_active,top);
   v.setViewVisibility(R.id.dot_card,(!singleNeeds&&!singleSite&&(tab==2&&(height>=168||actionable==null)||tab==0&&height>=158))?View.VISIBLE:View.GONE);
   v.setViewVisibility(R.id.dot_active,!top.isEmpty()&&height>=(tab==2?165:219)?View.VISIBLE:View.GONE);
   v.setViewVisibility(R.id.details,tab==0&&(singleSite||height>=273)?View.VISIBLE:View.GONE);
   int blocked=dotSnapshot==null?0:Tasks.counts(dotSnapshot)[1];
   String workInfo=(dotSnapshot!=null?blocked+" reported items need attention\n":"")+"Account-wide activity unavailable";
   v.setViewVisibility(R.id.needs_action,tab==2&&needs!=null?View.VISIBLE:View.GONE);
   if(needs!=null)v.setOnClickPendingIntent(R.id.needs_action,needs);
   v.setViewVisibility(R.id.work_status,height>=171?View.VISIBLE:View.GONE);
   v.setTextViewText(R.id.work_status,singleNeeds?(dotSnapshot==null?"Work feed unavailable":blocked==0?"Nothing needs you in the latest report":blocked+" reported items need attention"):workInfo);
   v.setTextViewText(R.id.work_titles,singleNeeds?(actionable==null?"":actionable.optString("title")):Hud.workTitles(dotSnapshot));
   v.setViewVisibility(R.id.work_titles,height>=220&&dotSnapshot!=null?View.VISIBLE:View.GONE);
   v.setOnClickPendingIntent(R.id.work_detail,work);
   v.setOnClickPendingIntent(R.id.dot_card,work);
   PendingIntent headingAction=tab==0?(singleSite?siteDetail(c,pinnedSite,app):failed!=null?siteView:hostIssue?alertView:app):
    tab==1?(singleProvider?detail(c,8,ProviderStatus.OPEN,target,null):singleAccount&&pinnedPosition>=0?detail(c,3,Monitor.ACCOUNTS,target,null):card):singleNeeds&&needs!=null?needs:work;
   v.setOnClickPendingIntent(R.id.refresh,refresh);v.setOnClickPendingIntent(R.id.title,headingAction);
   v.setOnClickPendingIntent(R.id.server_card,alert!=null?alertView:app);
   v.setOnClickPendingIntent(R.id.codex_card,singleAccount&&pinnedPosition>=0?detail(c,3,Monitor.ACCOUNTS,target,null):card);v.setOnClickPendingIntent(R.id.details,singleSite?siteDetail(c,pinnedSite,app):failed!=null?siteView:app);
   manager.updateAppWidget(id,v);
  }
 }
 private static String compactUsage(JSONObject reading,int window){
  return (window==0?"5h ":"Wk ")+Hud.remaining(reading)+"%";
 }
}
