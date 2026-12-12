package app.controlhud.android;

import android.content.Context;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import org.json.*;

final class Tasks {
 static final String OPEN="app.controlhud.android.OPEN_TASKS", NEEDS="app.controlhud.android.NEEDS_YOU";
 static final String KEY="taskSnapshotV1";
 static final long STALE_MS=24L*60*60*1000;
 static final String[] STATUS={"working","blocked","done"};
 static final String[] LABEL={"Working","Blocked","Done"};
 static JSONObject load(Context context) {
  String stored=Data.prefs(context).getString(KEY,null);
  if(stored==null)return null;
  try{return parse(stored,true);}catch(JSONException e){return null;}
 }
 static long time(JSONObject snapshot){
  return Instant.parse(snapshot.optString("generatedAt")).toEpochMilli();
 }
 static JSONObject parse(String raw)throws JSONException{return parse(raw,false);}
 static JSONObject parse(String raw,boolean trusted) throws JSONException {
  JSONTokener tokener=new JSONTokener(raw);
  Object root=tokener.nextValue();
  if(!(root instanceof JSONObject)||tokener.nextClean()!=0)throw new JSONException("Expected one JSON object.");
  JSONObject source=(JSONObject)root;
  Object version=source.opt("version");
  if(!(version instanceof Integer)||!version.equals(1))throw new JSONException("Expected snapshot version 1.");
  String generatedAt=field(source,"generatedAt",48,true);
  try{
   long t=Instant.parse(generatedAt).toEpochMilli();
   if(t<0||t>System.currentTimeMillis()+5*60*1000)throw new DateTimeParseException("Time range",generatedAt,0);
  }catch(DateTimeParseException | ArithmeticException e){throw new JSONException("Use a valid generatedAt timestamp, not in the future.");}
  JSONArray rows=source.optJSONArray("tasks"), clean=new JSONArray();
  if(rows==null||rows.length()>100)throw new JSONException("Expected a tasks array with at most 100 rows.");
  HashSet<String> ids=new HashSet<>();
  for(int i=0;i<rows.length();i++){
   JSONObject row=rows.optJSONObject(i);
   if(row==null)throw new JSONException("Task "+(i+1)+" must be an object.");
   String id=field(row,"id",64,true), state=field(row,"status",7,true);
   if(!id.matches("[A-Za-z0-9][A-Za-z0-9._-]*")||!ids.add(id))throw new JSONException("Task IDs must be unique and use letters, numbers, dot, underscore, or hyphen.");
   if(!"working".equals(state)&&!"blocked".equals(state)&&!"done".equals(state))throw new JSONException("Task status must be working, blocked, or done.");
   String note=field(row,"note",220,false);
   JSONObject item=new JSONObject().put("id",id).put("status",state).put("title",field(row,"title",96,true));
   if(!note.isEmpty())item.put("note",note);
   if(trusted){JSONObject action=WorkAction.safe(row);if(action!=null)item.put("action",action);}
   clean.put(item);
  }
  JSONObject out=new JSONObject().put("version",1).put("generatedAt",generatedAt).put("tasks",clean);
  if(trusted&&source.has(ProviderStatus.KEY))out.put(ProviderStatus.KEY,ProviderStatus.clean(source));
  Monitor.copy(source,out);
  if(trusted&&source.has(DeploymentReceipts.KEY))out.put(DeploymentReceipts.KEY,DeploymentReceipts.clean(source));
  return out;
 }
 static String field(JSONObject row,String key,int max,boolean required)throws JSONException {
  if(!required&&!row.has(key))return "";
  Object value=row.opt(key);
  if(!(value instanceof String))throw new JSONException("Expected text for "+key+".");
  String s=((String)value).trim();
  if((required&&s.isEmpty())||s.length()>max||s.codePoints().anyMatch(ch->Character.isISOControl(ch)||Character.getType(ch)==Character.FORMAT||Character.getType(ch)==Character.SURROGATE||ch==0x2028||ch==0x2029))
   throw new JSONException("Invalid length or characters for "+key+".");
  return s;
 }
 static String provenance(JSONObject s,String source){
  if(s==null)return "No task snapshot yet";
  long at=time(s);
  return (System.currentTimeMillis()-at>=STALE_MS?"Stale":source)+" · "+Data.at(at);
 }
 static String summary(JSONObject s){
  if(s==null)return "Work status · tap to open";
  int[] count=counts(s);
  return count[0]+" working · "+count[1]+" blocked · "+count[2]+" done";
 }
 static int[] counts(JSONObject s){
  int[] count=new int[3];
  if(s==null)return count;
  JSONArray rows=Data.arr(s,"tasks");
  for(int i=0;i<rows.length();i++)for(int j=0;j<STATUS.length;j++)
   if(STATUS[j].equals(rows.optJSONObject(i).optString("status")))count[j]++;
  return count;
 }
}
