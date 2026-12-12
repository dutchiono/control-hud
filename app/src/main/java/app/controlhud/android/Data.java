package app.controlhud.android;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import java.util.*;

final class Data {
 static final int LIMIT = 8;
 static final ExecutorService NET = Executors.newFixedThreadPool(6);
 static SharedPreferences prefs(Context c) { return c.getSharedPreferences("control",0); }
 static String read(InputStream in,int limit) throws IOException {
  try(InputStream src=in; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
   byte[] b=new byte[4096]; int n;
   while((n=src.read(b))!=-1) { if(out.size()+n>limit) throw new IOException("File too large"); out.write(b,0,n); }
   return new String(out.toByteArray(),StandardCharsets.UTF_8);
  }
 }
 static JSONObject config(Context c) {
  String custom=prefs(c).getString("config",null);
  try { return new JSONObject(custom==null?read(c.getAssets().open("watchlist.json"),32768):custom); }
  catch(Exception e) { return new JSONObject(); }
 }
 static JSONObject effectiveConfig(Context c){
  JSONObject base=config(c);
  return withHostedSites(base,Feed.authenticatedSites(c));
 }
 static JSONObject withHostedSites(JSONObject base,JSONObject inventory){
  if(inventory==null)return base;
  JSONArray extra=arr(inventory,"sites"),existing=arr(base,"sites"),combined=new JSONArray();
  Set<String> known=new HashSet<>();
  for(int i=0;i<existing.length();i++){
   JSONObject item=existing.optJSONObject(i);if(item==null)continue;
   combined.put(item);known.add(item.optString("url"));
  }
  for(int i=0;i<extra.length();i++){
   JSONObject item=extra.optJSONObject(i);if(item==null)continue;
   String url=item.optString("url"),name=item.optString("label");
   if(name.isEmpty()||!publicTarget(url)||!known.add(url))continue;
   try{combined.put(new JSONObject().put("name",name).put("url",url));}catch(JSONException ignored){}
  }
  try{return new JSONObject(base.toString()).put("sites",combined);}catch(JSONException e){return base;}
 }
 private static boolean publicTarget(String url){
  try{
   URI u=new URI(url);String host=u.getHost();if(host!=null)host=host.toLowerCase(Locale.ROOT);
   return "https".equals(u.getScheme())&&host!=null&&host.matches("(?i)[a-z0-9.-]+\\.[a-z][a-z0-9-]+")
    &&!host.endsWith(".local")&&!host.endsWith(".localhost")&&!host.endsWith(".internal")&&!host.endsWith(".home")
    &&u.getUserInfo()==null&&u.getPort()==-1&&u.getRawQuery()==null&&u.getRawFragment()==null;
  }catch(Exception e){return false;}
 }
 static JSONObject snapshot(Context c) {
  try { return new JSONObject(prefs(c).getString("snapshot","{}")); } catch(JSONException e) { return new JSONObject(); }
 }
 static JSONArray arr(JSONObject o,String key) { JSONArray a=o.optJSONArray(key); return a==null?new JSONArray():a; }
 static void validate(JSONObject o) throws Exception {
  for(String bucket:new String[]{"repos","sites"}) {
   JSONArray a=o.getJSONArray(bucket);
   if(a.length()>LIMIT) throw new IOException("Use at most eight targets per list.");
   for(int i=0;i<a.length();i++) {
    JSONObject t=a.getJSONObject(i); label(t.getString("name"));
    if(bucket.equals("repos")&&!t.getString("repo").matches("[A-Za-z0-9-]{1,39}/[A-Za-z0-9_.-]{1,100}")) throw new IOException("Repository must use owner/name.");
    if(bucket.equals("sites")) {
     URI u=new URI(t.getString("url"));
     if(!"https".equals(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getRawFragment()!=null||u.getRawQuery()!=null) throw new IOException("Use HTTPS URLs without credentials, query strings or fragments.");
    }
   }
  }
 }
 static void label(String s) throws IOException { if(s.trim().isEmpty()||s.length()>40||s.matches("(?s).*\\p{Cntrl}.*")) throw new IOException("Use short, plain labels."); }
 static HttpURLConnection connection(String url) throws IOException {
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
  c.setConnectTimeout(3500); c.setReadTimeout(3500); c.setInstanceFollowRedirects(false); c.setRequestProperty("User-Agent","Control-HUD-Android"); return c;
 }
 static JSONObject check(JSONObject target, boolean repo) {
  if(!repo)return Sites.check(target,Data::connection);
  JSONObject row=new JSONObject(); HttpURLConnection c=null;
  try {
   row.put("name",target.getString("name"));
   String path=target.getString("repo");
   row.put("url","https://github.com/"+path+"/commits");
   c=connection("https://api.github.com/repos/"+path+"/commits?per_page=4");
   c.setRequestProperty("Accept","application/vnd.github+json");
   int code=c.getResponseCode(); row.put("http",code);
   if(code==200) {
    JSONArray commits=new JSONArray(read(c.getInputStream(),131072));JSONArray list=new JSONArray();
    for(int i=0;i<commits.length();i++){
     JSONObject item=commits.getJSONObject(i), commit=item.getJSONObject("commit");
     String sha=item.optString("sha"); String msg=commit.optString("message").split("\\r?\\n",2)[0];
     list.put(new JSONObject().put("sha",sha.substring(0,Math.min(7,sha.length()))).put("message",msg.substring(0,Math.min(msg.length(),160))).put("date",commit.optJSONObject("committer")==null?"":commit.optJSONObject("committer").optString("date")));
    }
    row.put("commits",list);
    row.put("status",list.length()>0?list.getJSONObject(0).getString("sha")+"  "+list.getJSONObject(0).getString("message"):"No commits");
   } else row.put("status",code==403||code==429?"GitHub limit or access denied":"GitHub HTTP "+code);
  } catch(Exception e) { try { row.put("status","Check failed"); } catch(JSONException ignored){} }
  finally { if(c!=null)c.disconnect(); }
  return row;
 }
 static JSONObject refresh(JSONObject cfg) throws Exception {
  JSONObject result=new JSONObject();
  LinkedHashMap<String, List<Future<JSONObject>>> pending=new LinkedHashMap<>();
  for(String key:new String[]{"repos","sites"}) {
   List<Future<JSONObject>> group=new ArrayList<>();pending.put(key,group);
   JSONArray a=arr(cfg,key);
   for(int i=0;i<a.length();i++){ JSONObject t=a.getJSONObject(i);group.add(NET.submit(()->check(t,key.equals("repos")))); }
  }
  try {
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(30);
   for(String key:pending.keySet()) {
    JSONArray a=new JSONArray();result.put(key,a);
    List<Future<JSONObject>> futures=pending.get(key);
    for(int i=0;i<futures.size();i++){
     Future<JSONObject> f=futures.get(i);
     try{a.put(f.get(Math.max(1,deadline-System.nanoTime()),TimeUnit.NANOSECONDS));}
     catch(TimeoutException ex){f.cancel(true);a.put(incomplete(arr(cfg,key).getJSONObject(i),key,"Check timed out"));}
     catch(ExecutionException ex){a.put(incomplete(arr(cfg,key).getJSONObject(i),key,"Check did not complete"));}
    }
   }
   return result.put("checked",System.currentTimeMillis());
  } finally { for(List<Future<JSONObject>> g:pending.values())for(Future<JSONObject> f:g)if(!f.isDone())f.cancel(true); }
 }
 private static JSONObject incomplete(JSONObject target,String key,String reason)throws JSONException {
  JSONObject row=new JSONObject().put("name",target.getString("name"));
  if("sites".equals(key)){
   row.put("url",target.getString("url"));
   return Sites.outcome(row,Sites.UNREACHABLE,reason,0,0);
  }
  return row.put("url","https://github.com/"+target.getString("repo")+"/commits").put("status",reason);
 }
 static String at(long t){return t<=0?"Never":java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT,java.text.DateFormat.SHORT).format(new Date(t));}
}
