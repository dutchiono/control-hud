package app.controlhud.android;
import android.content.Context;
import org.json.*;

final class WorkAction {
 static final String VERIFIED="verifiedActionSnapshot";
 static JSONObject safe(JSONObject task){return null;}
 static boolean fresh(JSONObject snapshot,long verifiedTime,long now){
  return snapshot!=null&&verifiedTime>0&&Tasks.time(snapshot)==verifiedTime&&now-verifiedTime<Tasks.STALE_MS
   &&verifiedTime-now<=5*60*1000L;
 }
 static boolean verified(Context c,JSONObject snapshot){
  return Feed.connected(c)&&"Synced".equals(Feed.source(c))&&fresh(snapshot,Data.prefs(c).getLong(VERIFIED,0),System.currentTimeMillis());
 }
 static JSONObject select(JSONObject snapshot,String id){
  if(snapshot==null)return null;
  JSONArray tasks=Data.arr(snapshot,"tasks");
  for(int i=0;i<tasks.length();i++){
   JSONObject item=tasks.optJSONObject(i);
   if(item==null||(id!=null&&!id.equals(item.optString("id"))))continue;
   if(safe(item)!=null)return item;
  }
  return null;
 }
}
