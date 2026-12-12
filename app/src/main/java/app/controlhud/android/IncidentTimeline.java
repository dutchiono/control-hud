package app.controlhud.android;

import java.util.HashMap;
import java.util.Map;
import org.json.*;

final class IncidentTimeline {
 static final long STALE=45*60_000L;
 static final String KEY="siteTimeline";
 static JSONObject entry(JSONObject snapshot,JSONObject site){
  JSONObject map=snapshot.optJSONObject(KEY);
  JSONObject out=map==null?null:map.optJSONObject(site.optString("url"));
  return out==null?new JSONObject():out;
 }
 static void track(JSONObject previous,JSONObject next)throws JSONException{
  long now=next.optLong("checked"), before=previous.optLong("checked");
  if(now<=0||now<before)return;
  Map<String,JSONObject> old=new HashMap<>();
  JSONArray previousRows=Data.arr(previous,"sites");
  for(int i=0;i<previousRows.length();i++){
   JSONObject row=previousRows.optJSONObject(i);
   if(row!=null)old.put(row.optString("url"),row);
  }
  JSONArray sites=Data.arr(next,"sites"); JSONObject timeline=new JSONObject();
  for(int i=0;i<sites.length();i++){
   JSONObject row=sites.optJSONObject(i); if(row==null)continue;
   String url=row.optString("url"); if(url.isEmpty())continue;
   JSONObject prior=entry(previous,row),nextEntry=new JSONObject();
   JSONObject oldRow=old.get(url);long success=prior.optLong("lastSuccess");
   if(success<=0&&oldRow!=null&&Sites.good(oldRow))success=before;
   if(Sites.good(row))success=now;
   if(success>0&&success<=now)nextEntry.put("lastSuccess",success);
   if(Sites.rank(row)==0){
    long first=prior.optLong("firstFailed");
    if(first<=0||first>before||oldRow==null||Sites.rank(oldRow)!=0||now-before>STALE)first=now;
    nextEntry.put("firstFailed",first);
   }
   timeline.put(url,nextEntry);
  }
  next.put(KEY,timeline);
 }
 static String age(JSONObject snap,JSONObject site,long now){
  long at=snap.optLong("checked"),first=entry(snap,site).optLong("firstFailed");
  if(at<=0||at>now||now-at>=STALE||first<=0||first>at||Sites.rank(site)!=0)return "";
  long minutes=(now-first)/60_000L;
  if(minutes==0)return "just failed";
  if(minutes<60)return "failing for "+minutes+" min";
  if(minutes<1440)return "failing for "+minutes/60+"h "+minutes%60+"m";
  return "failing for "+minutes/1440+"d "+minutes%1440/60+"h";
 }
 static String checkedText(JSONObject snap,long now){
  long t=snap.optLong("checked");
  return t==0?"Not checked":(now-t>=STALE?"Stale phone check · ":"Phone check · ")+Data.at(t);
 }
}
