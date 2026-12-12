package app.controlhud.android;

import java.net.URI;
import java.time.Instant;
import org.json.*;

final class Monitor {
 static final String ALERT="app.controlhud.android.OPEN_ALERT";
 static final String ACCOUNTS="app.controlhud.android.OPEN_ACCOUNTS";
 static JSONObject config(JSONObject snapshot,String key){return snapshot==null?null:snapshot.optJSONObject(key);}
 static void copy(JSONObject source,JSONObject target)throws JSONException {
  if(source.has("server")){
   JSONObject s=source.optJSONObject("server");if(s==null)throw new JSONException("Invalid server status.");
   JSONObject out=new JSONObject().put("label",Tasks.field(s,"label",64,true)).put("observedAt",time(s,"observedAt",true));
   for(String key:new String[]{"diskPercent","memoryPercent"}){
    if(!s.has(key)||s.isNull(key))continue;
    Object percent=s.opt(key);
    if(!(percent instanceof Integer)||((Integer)percent)<0||((Integer)percent)>100)throw new JSONException("Invalid "+key+".");
    out.put(key,percent);
   }
   if(s.has("load1m")&&!s.isNull("load1m")){
    Object load=s.opt("load1m");
    if(!(load instanceof Number)||!Double.isFinite(((Number)load).doubleValue())||((Number)load).doubleValue()<0)throw new JSONException("Invalid server load.");
    out.put("load1m",load);
   }
   JSONArray input=rows(s,"sites",16),output=new JSONArray(),alerts=rows(s,"alerts",10),saved=new JSONArray();
   for(int i=0;i<input.length();i++){
    JSONObject row=input.getJSONObject(i);
    output.put(new JSONObject().put("label",Tasks.field(row,"label",70,true)).put("state",Tasks.field(row,"state",32,true))
     .put("url",url(row,"url",false)).put("note",Tasks.field(row,"note",160,false)));
   }
   for(int i=0;i<alerts.length();i++){
    JSONObject row=alerts.getJSONObject(i);
    saved.put(new JSONObject().put("title",Tasks.field(row,"title",96,true)).put("summary",Tasks.field(row,"summary",220,true))
     .put("url",url(row,"url",false)).put("observedAt",time(row,"observedAt",true,false)));
   }
   target.put("server",out.put("sites",output).put("alerts",saved));
  }
  if(source.has("codex")){
   JSONObject s=source.optJSONObject("codex");if(s==null)throw new JSONException("Invalid Codex status.");
   JSONArray input=rows(s,"accounts",CodexPairing.MAX_SLOTS),output=new JSONArray();
   for(int i=0;i<input.length();i++){
    JSONObject row=input.getJSONObject(i);Object remaining=row.opt("remainingPercent");
    String slot=Tasks.field(row,"slot",69,false);
    if(!slot.isEmpty()&&!CodexPairing.validId(slot))throw new JSONException("Invalid Codex slot.");
    JSONObject account=new JSONObject().put("label",Tasks.field(row,"label",64,false))
     .put("slot",slot).put("dotSlot",Boolean.TRUE.equals(row.opt("dotSlot"))).put("resetsAt",time(row,"resetsAt",false)).put("window",Tasks.field(row,"window",32,false)).put("openUrl",url(row,"openUrl",true));
    String accountEmail=Tasks.field(row,"accountEmail",254,false);
    if(Hud.validEmail(accountEmail))account.put("accountEmail",accountEmail);
    if(remaining!=null&&!JSONObject.NULL.equals(remaining))account.put("remainingPercent",percent(remaining));
    if(row.has("windows")){
     JSONArray list=rows(row,"windows",6),clean=new JSONArray();
     java.util.Set<Integer> seen=new java.util.HashSet<>();
     for(int j=0;j<list.length();j++){
      JSONObject w=list.getJSONObject(j);Object duration=w.opt("durationMinutes");
      if(!(duration instanceof Integer)||((Integer)duration)<1||!seen.add((Integer)duration))throw new JSONException("Invalid or duplicate window duration.");
      clean.put(new JSONObject().put("durationMinutes",duration).put("remainingPercent",percent(w.opt("remainingPercent")))
       .put("resetsAt",time(w,"resetsAt",false)));
     }
     account.put("windows",clean);
    }
    if(!account.has("remainingPercent")&&Data.arr(account,"windows").length()==0)throw new JSONException("No usage reading.");
    output.put(account);
   }
   target.put("codex",new JSONObject().put("observedAt",time(s,"observedAt",true)).put("accounts",output));
  }
 }
 private static int percent(Object value)throws JSONException{
  if(!(value instanceof Integer)||((Integer)value)<0||((Integer)value)>100)throw new JSONException("Invalid Codex remaining percent.");
  return (Integer)value;
 }
 private static JSONArray rows(JSONObject o,String key,int max)throws JSONException{
  JSONArray a=o.optJSONArray(key);if(a==null||a.length()>max)throw new JSONException("Invalid "+key+" rows.");return a;
 }
 private static String time(JSONObject o,String key,boolean observed)throws JSONException{
  return time(o,key,observed,observed);
 }
 private static String time(JSONObject o,String key,boolean observed,boolean required)throws JSONException{
  String value=Tasks.field(o,key,48,required);if(value.isEmpty())return value;
  try{
   long at=Instant.parse(value).toEpochMilli();
   if(at<0||(observed&&at>System.currentTimeMillis()+5*60*1000L))throw new IllegalArgumentException();
   return value;
  }catch(Exception e){throw new JSONException("Invalid "+key+".");}
 }
 private static String url(JSONObject o,String key,boolean codex)throws JSONException {
  String value=Tasks.field(o,key,512,false);if(value.isEmpty())return value;
  try{
   URI u=new URI(value);
   boolean codexPath="/codex".equals(u.getRawPath())||(u.getRawPath()!=null&&u.getRawPath().matches("/codex/[A-Za-z0-9/_-]+"));
   if(!"https".equals(u.getScheme())||u.getHost()==null||u.getPort()!=-1||u.getUserInfo()!=null||u.getRawFragment()!=null||
    (codex&&(!"chatgpt.com".equals(u.getHost())||!codexPath||u.getRawQuery()!=null)))throw new IllegalArgumentException();
   return value;
  }catch(Exception e){throw new JSONException("Invalid link in "+key+".");}
 }
 static String freshness(JSONObject s){
  long checked=Instant.parse(s.optString("observedAt")).toEpochMilli();
  return (System.currentTimeMillis()-checked>=Tasks.STALE_MS?"Stale · ":"Observed ")+Data.at(checked);
 }
 static boolean stale(JSONObject s){return s==null||System.currentTimeMillis()-Instant.parse(s.optString("observedAt")).toEpochMilli()>=Tasks.STALE_MS;}
}
