package app.controlhud.android;
import java.time.Instant;
import java.util.*;
import org.json.*;

final class WidgetPresentation {
 private WidgetPresentation(){}
 static String reset(JSONObject reading,long now){
  long at=at(reading,"resetsAt");
  if(at<=now)return "";
  long mins=(at-now+59999)/60000;
  if(mins>=24*60)return "resets in "+(mins/(24*60))+"d "+(mins/60%24)+"h";
  if(mins>=60)return "resets in "+(mins/60)+"h "+(mins%60)+"m";
  return "resets in "+mins+"m";
 }
 static long at(JSONObject value,String key){
  try{return Instant.parse(value.optString(key)).toEpochMilli();}catch(Exception e){return -1;}
 }
 static JSONObject bestRoom(JSONObject snapshot,Collection<JSONObject> eligible,int window,long now){
  long seen=at(snapshot,"observedAt");
  if(window<0||window>1||seen<=0||now-seen>=30*60*1000L||seen-now>5*60*1000L)return null;
  JSONObject winner=null;int best=-1,compared=0,winners=0;
  for(JSONObject account:eligible){
   JSONObject reading=Hud.reading(account,window);
   if(reading==null||at(reading,"resetsAt")<=now)continue;
   int left=Hud.remaining(reading);
   compared++;if(left>best){best=left;winner=account;winners=1;}else if(left==best)winners++;
  }
  return compared>=2&&winners==1?winner:null;
 }
 static JSONObject topIncident(List<JSONObject> ordered){
  for(JSONObject site:ordered)if(!Sites.good(site)&&!Sites.UNKNOWN.equals(Sites.state(site)))return site;
  return null;
 }
 static boolean mode(String key){
  return Arrays.asList("all","overview","codex","work","site","account","provider","needs").contains(key);
 }
}
