package app.controlhud.android;

import android.content.Context;
import android.content.SharedPreferences;
import java.net.HttpURLConnection;
import java.net.URI;
import java.time.Instant;
import org.json.*;

final class Feed {
 private static final String TOKEN="feedTokenV1", LAST="feedAttemptV1", RESULT="feedResultV1";
 private static final String ORIGIN="feedOrigin";
 private static final String TASK_PATH="/control-feed/tasks.json";
 private static final String INVENTORY="authenticatedInventoryV1";
 static final String SOURCE="taskSourceV1";
 static final Object LOCK=new Object();
 static String token(Context c){return Vault.get(c,TOKEN);}
 static boolean connected(Context c){return !token(c).isEmpty();}
 static String parseConfig(String raw)throws JSONException {
  JSONTokener parser=new JSONTokener(raw);Object value=parser.nextValue();
  if(!(value instanceof JSONObject)||parser.nextClean()!=0)throw new JSONException("Expected one connection object.");
  JSONObject config=(JSONObject)value;
  if(!Integer.valueOf(1).equals(config.opt("version")))throw new JSONException("Expected a v1 connection file.");
  return validateToken(config.opt("feedToken"));
 }
 static String validateToken(Object value)throws JSONException{return Endpoint.credential(value);}
 static void configure(Context c,String rawOrigin,String token)throws JSONException{
  String origin=token.isEmpty()?"":Endpoint.origin(rawOrigin);
  synchronized(LOCK){Data.prefs(c).edit().putString(ORIGIN,origin).putString(TOKEN,Vault.protect(TOKEN,token))
   .remove(Tasks.KEY).remove(SOURCE).remove(LAST).remove(RESULT).remove(INVENTORY).remove(WorkAction.VERIFIED).apply();}
  RefreshJob.configure(c);
 }
 static String endpoint(Context c){return Data.prefs(c).getString(ORIGIN,"");}
 static String connectionState(Context c){
  if(!connected(c))return "Not connected";
  SharedPreferences p=Data.prefs(c);
  long at=p.getLong(LAST,0);
  return at==0?"Connected · waiting for first sync":p.getString(RESULT,"Sync attempted")+" · "+Data.at(at);
 }
 static boolean verified(Context c){return connected(c)&&Data.prefs(c).getLong(WorkAction.VERIFIED,0L)>0;}
 static String source(Context c){return Data.prefs(c).getString(SOURCE,"Manual");}
 static JSONObject authenticatedSites(Context c){
  if(!connected(c))return null;
  try{
   JSONObject o=new JSONObject(Data.prefs(c).getString(INVENTORY,""));
   long observed=Instant.parse(o.getString("observedAt")).toEpochMilli();
   return Math.abs(System.currentTimeMillis()-observed)<=Tasks.STALE_MS?o:null;
  }catch(Exception e){return null;}
 }
 static void probe(String origin,String token)throws Exception {
  HttpURLConnection http=Data.connection(Endpoint.origin(origin)+TASK_PATH);
  http.setRequestProperty("Accept","application/json");
  http.setRequestProperty("Authorization","Bearer "+Endpoint.credential(token));
  try{
   int status=http.getResponseCode();
   if(status==401||status==403)throw new java.io.IOException("That server did not accept the feed token.");
   if(status>=300&&status<400)throw new java.io.IOException("The feed redirected. Enter its final HTTPS address.");
   if(status!=200)throw new java.io.IOException("The feed returned HTTP "+status+".");
   Tasks.parse(Data.read(http.getInputStream(),32768),true);
  }finally{http.disconnect();}
 }
 static void fetchTasks(Context c){
  String key=token(c),host=endpoint(c);if(key.isEmpty()||host.isEmpty())return;
  HttpURLConnection http=null;String state="Offline or unavailable";
  try{
   http=Data.connection(Endpoint.origin(host)+TASK_PATH);http.setRequestProperty("Accept","application/json");http.setRequestProperty("Authorization","Bearer "+key);
   int status=http.getResponseCode();
   if(status==401||status==403){
    state="Connection needs attention";
    synchronized(LOCK){if(key.equals(token(c))&&host.equals(endpoint(c)))Data.prefs(c).edit().remove(INVENTORY).remove(WorkAction.VERIFIED).apply();}
   }
   else if(status==200){
    JSONObject next=Tasks.parse(Data.read(http.getInputStream(),32768),true);
    synchronized(LOCK){
     if(!key.equals(token(c))||!host.equals(endpoint(c)))return;
     JSONObject prior=Tasks.load(c);SharedPreferences.Editor edit=Data.prefs(c).edit();
     boolean carryTasks=prior!=null&&Tasks.time(next)<Tasks.time(prior);
     JSONObject server=Monitor.config(next,"server"),published=authenticatedSites(c);
     if(server!=null&&(published==null||!Instant.parse(server.getString("observedAt")).isBefore(Instant.parse(published.getString("observedAt")))))
      edit.putString(INVENTORY,server.toString());
     JSONObject merged=merge(prior,next);
     edit.putString(Tasks.KEY,merged.toString());
     if(carryTasks)state="Sync checked · kept newer local tasks";
     else{edit.putString(SOURCE,"Synced").putLong(WorkAction.VERIFIED,Tasks.time(next));state="Sync checked";}
     edit.putLong(LAST,System.currentTimeMillis()).putString(RESULT,state).apply();return;
    }
   }
  }catch(JSONException e){state="Feed format not accepted";}
  catch(Exception ignored){}
  finally{if(http!=null)http.disconnect();}
  synchronized(LOCK){if(key.equals(token(c))&&host.equals(endpoint(c)))Data.prefs(c).edit().putLong(LAST,System.currentTimeMillis()).putString(RESULT,state).apply();}
 }
 static JSONObject merge(JSONObject prior,JSONObject next)throws JSONException{
  JSONObject chosen=prior!=null&&Tasks.time(next)<Tasks.time(prior)?prior:next;
  JSONObject result=new JSONObject().put("version",1).put("generatedAt",chosen.getString("generatedAt")).put("tasks",chosen.getJSONArray("tasks"));
  for(String key:new String[]{"server","codex"}){
   JSONObject old=Monitor.config(prior,key),fresh=Monitor.config(next,key);
   if(old==null||(fresh!=null&&!Instant.parse(fresh.getString("observedAt")).isBefore(Instant.parse(old.getString("observedAt"))))){
    if(fresh!=null)result.put(key,fresh);
   }else result.put(key,old);
  }
  if(next.has(ProviderStatus.KEY))result.put(ProviderStatus.KEY,next.getJSONArray(ProviderStatus.KEY));
  if(next.has(DeploymentReceipts.KEY))result.put(DeploymentReceipts.KEY,next.getJSONArray(DeploymentReceipts.KEY));
  return result;
 }
}
