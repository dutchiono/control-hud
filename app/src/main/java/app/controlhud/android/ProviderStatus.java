package app.controlhud.android;

import android.content.Context;
import java.util.*;
import org.json.*;

final class ProviderStatus {
 static final String KEY="providers",OPEN="app.controlhud.android.OPEN_PROVIDER";
 static final String[] IDS={"claude","grok","hermes"};
 static final long MAX_AGE=30*60_000L;
 static boolean known(String id){return "claude".equals(id)||"grok".equals(id)||"hermes".equals(id);}
 static String label(String id){
  switch(id){case "claude":return "Claude";case "grok":return "Grok";case "hermes":return "Hermes";default:return "AI provider";}
 }
 private static String time(JSONObject row,String key,boolean required)throws JSONException{
  String value=Tasks.field(row,key,48,required);
  if(value.isEmpty())return "";
  long time=WidgetPresentation.at(row,key);
  if(time<=0||"observedAt".equals(key)&&time>System.currentTimeMillis()+300000L)throw new JSONException("Invalid provider timestamp.");
  return value;
 }
 private static JSONArray meters(JSONObject row){
  JSONArray src=Data.arr(row,"meters"),out=new JSONArray();Set<String> labels=new HashSet<>();
  for(int i=0;i<Math.min(src.length(),4);i++)try{
   JSONObject meter=src.getJSONObject(i);String label=Tasks.field(meter,"label",44,true);Object percent=meter.opt("remainingPercent");
   if(!(percent instanceof Integer)||((Integer)percent)<0||((Integer)percent)>100||!labels.add(label.toLowerCase(Locale.ROOT)))continue;
   out.put(new JSONObject().put("label",label).put("remainingPercent",percent).put("resetAt",time(meter,"resetAt",false)));
  }catch(JSONException ignored){}
  return out;
 }
 private static JSONArray metrics(JSONObject row){
  JSONArray src=Data.arr(row,"metrics"),out=new JSONArray();
  for(int i=0;i<Math.min(src.length(),5);i++)try{
   JSONObject item=src.getJSONObject(i);
   out.put(new JSONObject().put("label",Tasks.field(item,"label",44,true)).put("value",Tasks.field(item,"value",72,true)));
  }catch(JSONException ignored){}
  return out;
 }
 static JSONArray clean(JSONObject source){
  JSONArray src=Data.arr(source,KEY),out=new JSONArray();Set<String> seen=new HashSet<>();
  for(int i=0;i<Math.min(src.length(),12);i++)try{
   JSONObject row=src.getJSONObject(i);String id=Tasks.field(row,"id",12,true),state=Tasks.field(row,"state",16,true);
   if(!known(id)||!state.matches("available|degraded|unavailable")||seen.contains(id))continue;
   JSONObject item=new JSONObject().put("id",id).put("label",Tasks.field(row,"label",40,false)).put("state",state)
    .put("observedAt",time(row,"observedAt",true)).put("note",Tasks.field(row,"note",170,false))
    .put("source",Tasks.field(row,"source",50,false)).put("meters",meters(row)).put("metrics",metrics(row));
   seen.add(id);out.put(item);
  }catch(JSONException ignored){}
  return out;
 }
 static JSONObject find(JSONObject source,String id){
  if(source==null||!known(id))return null;
  JSONArray rows=Data.arr(source,KEY);
  for(int i=0;i<rows.length();i++){JSONObject row=rows.optJSONObject(i);if(row!=null&&id.equals(row.optString("id")))return row;}
  return null;
 }
 static JSONObject current(Context c,String id){
  return Feed.verified(c)?find(Tasks.load(c),id):null;
 }
 static boolean fresh(JSONObject item,long now){
  long at=WidgetPresentation.at(item,"observedAt");
  return at>0&&now-at<MAX_AGE&&at-now<=300000L;
 }
 static String status(JSONObject item,long now){
  if(item==null)return "Not connected";
  if(!fresh(item,now))return "Last report stale";
  switch(item.optString("state")){
   case "available":return "Available";
   case "degraded":return "Degraded";
   default:return "Unavailable";
  }
 }
 static JSONArray visibleMeters(JSONObject item,long now){
  JSONArray valid=new JSONArray();
  if(!fresh(item,now)||"unavailable".equals(item.optString("state")))return valid;
  JSONArray meters=Data.arr(item,"meters");
  for(int i=0;i<meters.length();i++){
   JSONObject meter=meters.optJSONObject(i);if(meter==null)continue;
   long reset=WidgetPresentation.at(meter,"resetAt");
   if(reset<0||reset>now)valid.put(meter);
  }
  return valid;
 }
}
