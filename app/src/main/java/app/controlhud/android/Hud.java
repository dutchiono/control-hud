package app.controlhud.android;

import android.content.Context;
import org.json.*;
import java.time.Instant;
import java.util.*;

final class Hud {
 static final int[] WINDOWS={300,10080};
 static final String[] NAMES={"5-hour","Weekly"};
 static String name(Context c,String slot,JSONObject meter,int number){
  String alias=Data.prefs(c).getString(CodexPairing.pref("codexAlias",slot),"");
  if(!alias.isEmpty())return alias;
  String provider=meter==null?"":meter.optString("label");
  return validName(provider)?provider:"Account "+number;
 }
 static boolean validEmail(String value){
  return value!=null&&value.length()<=254&&value.matches("[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]{1,64}@[A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?[.][A-Za-z]{2,30}")
   &&!value.contains("..");
 }
 static boolean validName(String value){
  return value!=null&&!value.trim().isEmpty()&&value.length()<=28&&value.indexOf('@')<0
   &&!value.codePoints().anyMatch(ch->Character.isISOControl(ch)||Character.getType(ch)==Character.FORMAT||ch==0x2028||ch==0x2029);
 }
 static JSONObject reading(JSONObject meter,int i){
  if(meter==null)return null;
  if(i==2)return meter.has("remainingPercent")?meter:null;
  JSONArray windows=Data.arr(meter,"windows");
  for(int j=0;j<windows.length();j++){
   JSONObject item=windows.optJSONObject(j);if(item!=null&&item.optInt("durationMinutes")==WINDOWS[i])return item;
  }
  return windows.length()==0&&meter.has("remainingPercent")&&legacyIndex(meter.optString("window"))==i?meter:null;
 }
 static int legacyIndex(String label){
  String n=label==null?"":label.trim().toLowerCase(Locale.ROOT);
  if(n.matches("5h|5 hr|5 hour|5 hours|5-hour|5-hour limit|300 minutes"))return 0;
  if(n.matches("weekly|week|7d|7 day|7-day|10080 minutes"))return 1;
  return -1;
 }
 static String legacyLabel(JSONObject meter){
  String label=meter.optString("window");
  return label.isEmpty()?"Reported window":label;
 }
 static int remaining(JSONObject reading){return reading.optInt("remainingPercent");}
 static boolean dotFresh(JSONObject snapshot){return snapshot!=null&&System.currentTimeMillis()-Tasks.time(snapshot)<15L*60L*1000L;}
 static String dotReadout(JSONObject snapshot){
  if(snapshot==null)return "Work feed unavailable";
  if(!dotFresh(snapshot))return "Work feed · last report stale";
  return Tasks.counts(snapshot)[0]+" reported active · "+relative(Tasks.time(snapshot));
 }
 static String topDotWork(JSONObject snapshot){
  if(snapshot==null)return "";
  JSONArray rows=Data.arr(snapshot,"tasks");
  for(int i=0;i<rows.length();i++){
   JSONObject row=rows.optJSONObject(i);
   if(row!=null&&"working".equals(row.optString("status")))return row.optString("title");
  }
  return "";
 }
 static String workTitles(JSONObject snapshot){
  if(snapshot==null)return "";
  java.util.List<String> items=new ArrayList<>();
  JSONArray tasks=Data.arr(snapshot,"tasks");
  for(String status:new String[]{"blocked","working"}){
   for(int i=0;i<tasks.length()&&items.size()<3;i++){
    JSONObject task=tasks.optJSONObject(i);
    if(task!=null&&status.equals(task.optString("status")))items.add(("blocked".equals(status)?"Needs you: ":dotFresh(snapshot)?"Reported active: ":"Last reported: ")+task.optString("title"));
   }
  }
  return String.join("\n",items);
 }
 static String relative(long at){
  if(at<=0)return "Not checked";
  long min=Math.max(0,(System.currentTimeMillis()-at)/60000L);
  if(min==0)return "Checked just now";
  if(min<60)return "Checked "+min+"m ago";
  if(min<24*60)return "Checked "+(min/60)+"h ago";
  return "Checked "+(min/(24*60))+"d ago";
 }
 static String observed(JSONObject o){
  try{return relative(Instant.parse(o.optString("observedAt")).toEpochMilli());}
  catch(Exception e){return "Not checked";}
 }
 static String resource(JSONObject host,String key){
  if(host==null||!host.has(key))return "—";
  if("load1m".equals(key))return String.format(Locale.getDefault(),"%.2f",host.optDouble(key));
  return host.optInt(key)+"%";
 }
}
