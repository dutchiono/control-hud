package app.controlhud.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import org.json.*;
import java.net.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

final class CodexPairing {
 static final String VERIFY="https://auth.openai.com/codex/device";
 private static final String ORIGIN="codexPairingOrigin", KEY="codexPairingToken", READ="codexStatusToken", METER="codexMeterCache", LAST_METER="codexMeterChecked";
 private static final ExecutorService NET=Executors.newFixedThreadPool(2);
 private static final Map<String,Slot> slots=new HashMap<>();
 static final int MAX_SLOTS=32;
 private static final String ROSTER="codexRosterV1";
 private static long rosterChecked,stableChecked;
 private static int scanCursor;
 private static boolean rosterBusy;
 private static String rosterNotice="";
 private static Slot slot(String id){return slots.computeIfAbsent(id,k->new Slot());}
 static boolean validId(String id){return id!=null&&id.matches("slot[12]|slot-[a-f0-9]{24}");}
 static String pref(String prefix,String id){return prefix+("slot1".equals(id)?"0":"slot2".equals(id)?"1":":"+id);}
 static boolean legacy(String id){return "slot1".equals(id)||"slot2".equals(id);}
 static String id(int i){return i==0?"slot1":"slot2";}

 private CodexPairing(){}
 private static final class Slot {
  JSONObject state=new JSONObject();
  JSONObject approval;
  boolean busy;
  long checked;
 }
 static boolean configured(Context c){return !Vault.get(c,KEY).isEmpty();}
 static String origin(String raw)throws JSONException{return Endpoint.origin(raw);}
 static synchronized void configure(Context c,JSONObject cfg)throws JSONException{
  if(!cfg.has(ORIGIN)&&!cfg.has(KEY)&&!cfg.has(READ))return;
  String host=origin(Tasks.field(cfg,ORIGIN,128,true));String secret=Feed.validateToken(cfg.opt(KEY));
  String status=Feed.validateToken(cfg.opt(READ));
  if(secret.equals(status))throw new JSONException("Pairing and status tokens must differ.");
  Data.prefs(c).edit().putString(ORIGIN,host).putString(KEY,Vault.protect(KEY,secret)).putString(READ,Vault.protect(READ,status)).remove(METER).remove(LAST_METER).remove("codexConnected0").remove("codexConnected1").remove("codexEmail0").remove("codexEmail1").putLong("codexAfter0",System.currentTimeMillis()).putLong("codexAfter1",System.currentTimeMillis()).apply();
  slots.clear();rosterBusy=false;rosterChecked=0;stableChecked=0;scanCursor=0;rosterNotice="";SharedPreferences p=Data.prefs(c);SharedPreferences.Editor reset=p.edit().remove(ROSTER);
  for(String k:p.getAll().keySet())if(k.startsWith("codexDotSlot"))reset.remove(k);
  reset.apply();
 }
 static JSONObject approval(String id){
  Slot slot=slot(id);JSONObject value=slot.approval;
  if(value!=null&&Instant.parse(value.optString("expiresAt")).isBefore(Instant.now())){slot.approval=null;return null;}
  return value;
 }
 static boolean busy(String id){return slot(id).busy;}
 static String state(String id){return slot(id).state.optString("state","unknown");}
 static String knownEmail(Context c,String id){
  if(!lastConnected(c,id))return "";
  String email=Data.prefs(c).getString(pref("codexEmail",id),"");
  return Hud.validEmail(email)?email:"";
 }
 static boolean lastConnected(Context c,String id){
  if(!configured(c))return false;
  if(Data.prefs(c).getBoolean(pref("codexConnected",id),false))return true;
  JSONObject cached=meterSnapshot(c);
  try{
   return cached!=null&&Instant.parse(cached.optString("observedAt")).isAfter(Instant.now().minusSeconds(300))&&meter(c,cached,id)!=null;
  }catch(Exception e){return false;}
 }
 static boolean rosterBusy(){return rosterBusy;}
 static String rosterNotice(){return rosterNotice;}
 static JSONArray roster(Context c){
  try{return new JSONArray(Data.prefs(c).getString(ROSTER,""));}
  catch(JSONException e){
   JSONArray fallback=new JSONArray();
   if(configured(c))for(String id:new String[]{"slot1","slot2"})try{fallback.put(new JSONObject().put("slot",id));}catch(JSONException ignored){}
   return fallback;
  }
 }
 static JSONObject registration(JSONObject row)throws JSONException{
  String id=Tasks.field(row,"slot",69,true);
  if(!validId(id))throw new JSONException("Invalid Codex slot.");
  return new JSONObject().put("slot",id).put("label",Tasks.field(row,"label",48,false)).put("dotSlot",Boolean.TRUE.equals(row.opt("dotSlot")));
 }
 static JSONArray parseRoster(String raw)throws Exception {
  JSONTokener parser=new JSONTokener(raw);Object object=parser.nextValue();
  if(!(object instanceof JSONObject)||parser.nextClean()!=0)throw new JSONException("Invalid account list.");
  JSONArray source=((JSONObject)object).optJSONArray("slots"),copy=new JSONArray();
  if(source==null||source.length()>MAX_SLOTS)throw new JSONException("Invalid account list.");
  Set<String> ids=new HashSet<>();int linked=0;
  for(int i=0;i<source.length();i++){
   JSONObject row=registration(source.getJSONObject(i));
   if(!ids.add(row.getString("slot")))throw new JSONException("Duplicate account slot.");
   if(row.optBoolean("dotSlot"))linked++;
   copy.put(row);
  }
  if(linked>1)for(int i=0;i<copy.length();i++)copy.getJSONObject(i).put("dotSlot",false);
  return copy;
 }
 static String dotSlot(JSONArray roster,JSONObject meters){
  String chosen=null;
  for(JSONArray rows:new JSONArray[]{roster,meters==null?new JSONArray():Data.arr(meters,"accounts")}){
   for(int i=0;i<rows.length();i++){
    JSONObject row=rows.optJSONObject(i);if(row==null||!row.optBoolean("dotSlot"))continue;
    String id=row.optString("slot");if(!validId(id))continue;
    if(chosen!=null&&!chosen.equals(id))return null;
    chosen=id;
   }
  }
  return chosen;
 }
 static String dotSlot(Context c,JSONArray roster,JSONObject meters){
  JSONArray verified=new JSONArray();
  for(int i=0;i<roster.length();i++){
   JSONObject account=roster.optJSONObject(i);if(account==null)continue;
   String id=account.optString("slot");
   long at=Data.prefs(c).getLong(pref("codexDotSlot",id),0);
   if(lastConnected(c,id)&&at>0&&System.currentTimeMillis()-at<5*60*1000L)try{
    verified.put(new JSONObject().put("slot",id).put("dotSlot",true));
   }catch(JSONException ignored){}
  }
  JSONObject usable=null;
  if(meters!=null)try{
   if(Instant.parse(meters.optString("observedAt")).isAfter(Instant.now().minusSeconds(300)))usable=meters;
  }catch(Exception ignored){}
  return dotSlot(verified,usable);
 }
 static void rosterRequest(Context context,String method,String id,Runnable changed){
  if(!configured(context)||rosterBusy||(!"GET".equals(method)&&!"POST".equals(method)&&!("DELETE".equals(method)&&validId(id)&&!legacy(id))))return;
  Context c=context.getApplicationContext();SharedPreferences prefs=Data.prefs(c);
  String key=Vault.get(c,KEY),host=prefs.getString(ORIGIN,"");
  rosterBusy=true;if(!"GET".equals(method)){rosterNotice="";changed.run();}
  NET.submit(()->{
   JSONArray refreshed=null;String failure="";
   try{
    if(!"GET".equals(method)){
     String route="/v1/codex/slots"+("DELETE".equals(method)?"/"+id+"/registration":"");
     int status=controlRequest(host,key,route,method);
     if("POST".equals(method)&&status!=201||"DELETE".equals(method)&&status!=200&&status!=204){
      if(status==429)failure="Too many requests. Try again shortly.";
      else if(status==409&&"POST".equals(method))failure="Could not add an account; the account limit may have been reached.";
      throw new java.io.IOException();
     }
    }
    HttpURLConnection http=Data.connection(origin(host)+"/v1/codex/slots");
    try{
     http.setRequestProperty("Accept","application/json");http.setRequestProperty("Authorization","Bearer "+Feed.validateToken(key));http.setUseCaches(false);
     if(http.getResponseCode()==200)refreshed=parseRoster(Data.read(http.getInputStream(),12288));
     else if(!"GET".equals(method))failure="Could not refresh the account list.";
    }finally{http.disconnect();}
   }catch(Exception ignored){if(!"GET".equals(method)&&failure.isEmpty())failure="Could not update accounts. Try again.";}
   final JSONArray latest=refreshed;final String note=failure;
   new Handler(Looper.getMainLooper()).post(()->{
    rosterBusy=false;
    if(!key.equals(Vault.get(c,KEY))||!host.equals(prefs.getString(ORIGIN,"")))return;
    rosterChecked=System.currentTimeMillis();
    if(latest!=null){
     prefs.edit().putString(ROSTER,latest.toString()).apply();
     if("DELETE".equals(method))prefs.edit().remove(pref("codexConnected",id)).remove(pref("codexEmail",id)).remove(pref("codexAfter",id)).remove(pref("codexDotSlot",id)).apply();
    }
    if(!"GET".equals(method))rosterNotice=note;
    ControlWidget.render(c);changed.run();
   });
  });
 }
 private static int controlRequest(String host,String key,String route,String method)throws Exception{
  HttpURLConnection http=Data.connection(origin(host)+route);
  try{http.setRequestMethod(method);http.setRequestProperty("Accept","application/json");http.setRequestProperty("Authorization","Bearer "+Feed.validateToken(key));return http.getResponseCode();}
  finally{http.disconnect();}
 }
 static String describe(String state){
  switch(state){
   case "rate_limited":return "Try again in a minute";
   case "capacity":return "Account limit reached";
   case "not_found":return "Account no longer registered";
   case "disconnected":return "Not connected";
   case "awaiting_approval":return "Waiting for OpenAI approval";
   case "connected":return "Connected";
   case "expired":return "Code expired";
   case "duplicate_account":return "Already linked in the other slot";
   case "unavailable":return "Pairing service unavailable";
   case "blocked":return "Pairing setup needs attention";
   case "busy":return "Finish the other sign-in first";
   default:return "Checking connection";
  }
 }
 static JSONObject parse(String raw,boolean start)throws Exception {
  JSONTokener parser=new JSONTokener(raw);Object value=parser.nextValue();
  if(!(value instanceof JSONObject)||parser.nextClean()!=0)throw new JSONException("Invalid pairing response.");
  JSONObject response=(JSONObject)value;
  String state=Tasks.field(response,"state",40,true);
  if(!state.matches("disconnected|awaiting_approval|connected|duplicate_account|expired|unavailable|busy|capacity|rate_limited|not_found"))throw new JSONException("Unknown pairing state.");
  JSONObject safe=new JSONObject().put("state",state);
  if("connected".equals(state)&&Boolean.TRUE.equals(response.opt("dotSlot")))safe.put("dotSlot",true);
  if("connected".equals(state)&&Hud.validEmail(response.optString("accountEmail")))safe.put("accountEmail",response.optString("accountEmail"));
  if(state.equals("awaiting_approval")&&(start||response.has("verificationUrl"))){
   if(!VERIFY.equals(response.opt("verificationUrl")))throw new JSONException("Untrusted sign-in address.");
   String code=Tasks.field(response,"userCode",24,true),expires=Tasks.field(response,"expiresAt",48,true);
   if(!code.matches("[A-Z0-9]+(?:-[A-Z0-9]+)?")||code.length()<5)throw new JSONException("Invalid one-time code.");
   Instant exp=Instant.parse(expires);
   if(exp.isBefore(Instant.now())||exp.isAfter(Instant.now().plusSeconds(1800)))throw new JSONException("Invalid code expiry.");
   safe.put("verificationUrl",VERIFY).put("userCode",code).put("expiresAt",expires);
  }
  return safe;
 }
 static void poll(Context c,Runnable completed){
  if(!configured(c))return;
  long now=System.currentTimeMillis();
  if(now-rosterChecked>=60000)rosterRequest(c,"GET",null,completed);
  JSONArray registered=roster(c);int n=registered.length();
  if(n==0)return;
  for(int i=0;i<n;i++){
   JSONObject row=registered.optJSONObject(i);if(row==null)continue;
   String id=row.optString("slot");if(!validId(id)||!"awaiting_approval".equals(state(id)))continue;
   Slot slot=slot(id);
   if(!slot.busy&&now-slot.checked>=5000)request(c,id,"GET",completed);
   break;
  }
  if(now-stableChecked<8000)return;
  for(int j=0;j<n;j++){
   int pos=(scanCursor+j)%n;JSONObject row=registered.optJSONObject(pos);if(row==null)continue;
   String id=row.optString("slot");if(!validId(id)||"awaiting_approval".equals(state(id)))continue;
   Slot slot=slot(id);
   if(slot.busy||now-slot.checked<60000)continue;
   stableChecked=now;scanCursor=(pos+1)%n;request(c,id,"GET",completed);return;
  }
 }
 static void request(Context activity,String id,String method,Runnable changed){
  if(!validId(id)||!method.matches("GET|POST|DELETE")||!configured(activity))return;
  Slot slot=slot(id);if(slot.busy)return;
  Context c=activity.getApplicationContext();SharedPreferences prefs=Data.prefs(c);
  String key=Vault.get(c,KEY),host=prefs.getString(ORIGIN,"");
  if("POST".equals(method)||"DELETE".equals(method))prefs.edit().putLong(pref("codexAfter",id),System.currentTimeMillis()).remove(pref("codexConnected",id)).remove(pref("codexEmail",id)).apply();
  slot.busy=true;changed.run();
  NET.submit(()->{
   JSONObject result=null;boolean denied=false;
   try{
    String endpoint=origin(host)+"/v1/codex/slots/"+id+("POST".equals(method)?"/login":"");
    HttpURLConnection http=Data.connection(endpoint);
    try{
     http.setRequestMethod(method);http.setRequestProperty("Accept","application/json");
     http.setRequestProperty("Authorization","Bearer "+Feed.validateToken(key));
     http.setUseCaches(false);
     int code=http.getResponseCode();
     if(code==401||code==403)denied=true;
     if(code==204&&"DELETE".equals(method))result=new JSONObject().put("state","disconnected");
     else if(code==200||code==201||code==202||code==409||code==429||code==404||code==503){
      java.io.InputStream stream=code>=400?http.getErrorStream():http.getInputStream();
      if(stream!=null)result=parse(Data.read(stream,4096),"POST".equals(method));
     }
    }finally{http.disconnect();}
   }catch(Exception ignored){}
   JSONObject reply=result;boolean rejected=denied;
   new Handler(Looper.getMainLooper()).post(()->{
    slot.busy=false;
    if(!key.equals(Vault.get(c,KEY))||!host.equals(prefs.getString(ORIGIN,"")))return;
    String before=state(id);
    slot.checked=System.currentTimeMillis();
    if(reply==null){
     if(!"GET".equals(method)||"unknown".equals(before)||rejected){
      slot.state=new JSONObject();
      try{slot.state.put("state",rejected?"blocked":"unavailable");}catch(JSONException ignored){}
      slot.approval=null;
      if(rejected)prefs.edit().remove(pref("codexConnected",id)).remove(pref("codexEmail",id)).remove(pref("codexDotSlot",id)).putLong(pref("codexAfter",id),System.currentTimeMillis()).apply();
     }
    }else{
     slot.state=new JSONObject();
     try{slot.state.put("state",reply.optString("state"));}catch(JSONException ignored){}
     String after=state(id);
     SharedPreferences.Editor identity=prefs.edit().putBoolean(pref("codexConnected",id),"connected".equals(after));
     if("connected".equals(after)&&reply.optBoolean("dotSlot"))identity.putLong(pref("codexDotSlot",id),System.currentTimeMillis());
     else identity.remove(pref("codexDotSlot",id));
     if("disconnected".equals(after)||"not_found".equals(after))identity.putLong(pref("codexAfter",id),System.currentTimeMillis());
     if("connected".equals(after)&&reply.has("accountEmail"))identity.putString(pref("codexEmail",id),reply.optString("accountEmail"));
     else if(!"connected".equals(after))identity.remove(pref("codexEmail",id));
     identity.apply();
     if(reply.has("userCode"))slot.approval=reply;
     else if(!"awaiting_approval".equals(after))slot.approval=null;
     if(!before.equals(after)&&("connected".equals(after)||"disconnected".equals(after))){
      prefs.edit().remove(LAST_METER).apply();RefreshJob.request(c,true);
     }
    }
    ControlWidget.render(c);changed.run();
   });
  });
 }
 static JSONObject parseMeters(String raw)throws Exception{
  JSONTokener parser=new JSONTokener(raw);Object value=parser.nextValue();
  if(!(value instanceof JSONObject)||parser.nextClean()!=0)throw new JSONException("Bad usage response.");
  JSONObject clean=new JSONObject();Monitor.copy((JSONObject)value,clean);
  JSONObject codex=clean.optJSONObject("codex");if(codex==null)throw new JSONException("No Codex meter status.");
  JSONArray rows=Data.arr(codex,"accounts");
  java.util.Set<String> seen=new java.util.HashSet<>();
  for(int j=0;j<rows.length();j++){
   String id=rows.getJSONObject(j).getString("slot");
   if(!validId(id)||!seen.add(id))throw new JSONException("Invalid or repeated usage slot.");
  }
  return codex;
 }
 static void refreshMeters(Context c){
  SharedPreferences p=Data.prefs(c);String key=Vault.get(c,READ),base=p.getString(ORIGIN,"");
  if(key.isEmpty()||!configured(c)||System.currentTimeMillis()-p.getLong(LAST_METER,0)<30000L)return;
  HttpURLConnection http=null;
  try{
   http=Data.connection(origin(base)+"/v1/codex/meters");http.setRequestProperty("Authorization","Bearer "+Feed.validateToken(key));
   http.setRequestProperty("Accept","application/json");http.setUseCaches(false);
   int response=http.getResponseCode();JSONObject meter=response==200?parseMeters(Data.read(http.getInputStream(),32768)):null;
   synchronized(CodexPairing.class){
    if(!key.equals(Vault.get(c,READ))||!base.equals(p.getString(ORIGIN,"")))return;
    SharedPreferences.Editor edit=p.edit().putLong(LAST_METER,System.currentTimeMillis());
    if(meter!=null)edit.putString(METER,meter.toString());
    else if(response==401||response==403)edit.remove(METER);
    edit.apply();
   }
  }catch(Exception ignored){}
  finally{if(http!=null)http.disconnect();}
 }
 static JSONObject meterSnapshot(Context c){
  try{return new JSONObject(Data.prefs(c).getString(METER,""));}
  catch(JSONException ignored){return null;}
 }
 static boolean stale(JSONObject codex,JSONObject reading){
  if(codex==null||reading==null)return true;
  Instant now=Instant.now(),observed=Instant.parse(codex.optString("observedAt"));
  String reset=reading.optString("resetsAt");
  return observed.plusSeconds(1800).isBefore(now)||(!reset.isEmpty()&&!Instant.parse(reset).isAfter(now));
 }
 static JSONObject meter(Context c,JSONObject data,String slot){
  if(data==null||Instant.parse(data.optString("observedAt")).toEpochMilli()<Data.prefs(c).getLong(pref("codexAfter",slot),0L))return null;
  JSONArray accounts=Data.arr(data,"accounts");
  for(int i=0;i<accounts.length();i++){
   JSONObject item=accounts.optJSONObject(i);
   if(item!=null&&slot.equals(item.optString("slot")))return item;
  }
  return null;
 }
}
