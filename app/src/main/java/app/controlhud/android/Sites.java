package app.controlhud.android;

import java.io.IOException;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLException;
import org.json.*;

final class Sites {
 static final String OPEN="app.controlhud.android.OPEN_SITES";
 static final int MAX_REDIRECTS=4;
 static final String UP="Up", HTTP="HTTP error", UNREACHABLE="Unreachable", REDIRECT="Redirect issue", UNKNOWN="Not checked";
 interface Connector {HttpURLConnection open(String target)throws IOException;}
 static JSONObject check(JSONObject target,Connector connections){
  JSONObject result=new JSONObject();
  String name=target.optString("name"),original=target.optString("url");
  record(result,"name",name);record(result,"url",original);
  try{
   URI uri=new URI(original);HashSet<URI> visited=new HashSet<>();
   long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(9);
   for(int count=0;count<=MAX_REDIRECTS;count++){
    if(!safe(uri))return outcome(result,REDIRECT,"Unsafe HTTPS destination",0,count);
    if(!visited.add(uri.normalize()))return outcome(result,REDIRECT,"Redirect loop",0,count);
    long remaining=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
    if(remaining<=0)return outcome(result,UNREACHABLE,"Request timed out",0,count);
    HttpURLConnection http=null;
    try{
     http=connections.open(uri.toASCIIString());
     http.setInstanceFollowRedirects(false);http.setConnectTimeout((int)Math.min(3500,remaining));http.setReadTimeout((int)Math.min(3500,remaining));
     int code=http.getResponseCode();
     if(code>=200&&code<300)return outcome(result,UP,count==0?"HTTP "+code:"HTTP "+code+" after redirect",code,count);
     if(redirect(code)){
      String location=http.getHeaderField("Location");
      if(location==null||location.trim().isEmpty())return outcome(result,REDIRECT,"HTTP "+code+" missing redirect destination",code,count);
      if(count==MAX_REDIRECTS)return outcome(result,REDIRECT,"Too many redirects",code,count);
      URI next;
      try{next=uri.resolve(location.trim());}catch(IllegalArgumentException e){return outcome(result,REDIRECT,"Invalid redirect destination",code,count);}
      if(!safe(next))return outcome(result,REDIRECT,"Redirect not using safe HTTPS",code,count);
      if(next.getRawFragment()!=null)next=URI.create(next.toASCIIString().split("#",2)[0]);
      uri=next;continue;
     }
     if(code>=300&&code<400)return outcome(result,REDIRECT,"Unexpected HTTP "+code,code,count);
     if(code>=400&&code<=599)return outcome(result,HTTP,httpReason(code),code,count);
     return outcome(result,UNREACHABLE,"No valid HTTP response",0,count);
    }catch(IOException e){return outcome(result,UNREACHABLE,reason(e),0,count);}
    finally{if(http!=null)http.disconnect();}
   }
  }catch(Exception e){return outcome(result,UNREACHABLE,reason(e),0,0);}
  return outcome(result,UNKNOWN,"No result yet",0,0);
 }
 static boolean redirect(int status){return status==301||status==302||status==303||status==307||status==308;}
 static boolean safe(URI uri){return "https".equalsIgnoreCase(uri.getScheme())&&uri.getHost()!=null&&uri.getUserInfo()==null;}
 static String reason(Exception e){
  for(Throwable current=e;current!=null;current=current.getCause()){
   if(current instanceof UnknownHostException)return "DNS could not resolve";
   if(current instanceof SocketTimeoutException)return "Request timed out";
   if(current instanceof SSLException)return "TLS connection failed";
   if(current instanceof java.net.ConnectException)return "Connection failed";
   if(current instanceof NoRouteToHostException)return "No route to host";
  }
  return "Could not get a response";
 }
 static String httpReason(int code){
  String text;
  switch(code){
   case 401:text="sign-in required";break;case 403:text="access denied";break;case 404:text="page not found";break;
   case 429:text="too many requests";break;case 500:text="server error";break;case 502:text="bad gateway";break;
   case 503:text="service unavailable";break;case 504:text="gateway timeout";break;default:text="";
  }
  return "HTTP "+code+(text.isEmpty()?"":" · "+text);
 }
 private static void record(JSONObject o,String key,Object value){
  try{o.put(key,value);}catch(JSONException ignored){}
 }
 static JSONObject outcome(JSONObject o,String state,String note,int code,int count){
  record(o,"state",state);record(o,"reason",note);record(o,"redirects",count);
  record(o,"status",UP.equals(state)?UP:note);
  if(code>0)record(o,"http",code);
  return o;
 }
 static boolean covers(JSONObject watch,JSONObject config){
  JSONArray known=Data.arr(watch,"sites"),wanted=Data.arr(config,"sites");
  if(known.length()!=wanted.length())return false;
  for(int i=0;i<wanted.length();i++){
   JSONObject target=wanted.optJSONObject(i);
   if(target==null)return false;
   boolean found=false;
   for(int j=0;j<known.length();j++){
    JSONObject row=known.optJSONObject(j);
    if(row!=null&&target.optString("name").equals(row.optString("name"))&&target.optString("url").equals(row.optString("url"))){found=true;break;}
   }
   if(!found)return false;
  }
  return true;
 }
 static List<JSONObject> ordered(JSONObject watch,JSONObject config){
  List<JSONObject> rows=new ArrayList<>();JSONArray known=Data.arr(watch,"sites"),wanted=Data.arr(config,"sites");
  for(int i=0;i<wanted.length();i++){
   JSONObject site=wanted.optJSONObject(i);if(site==null)continue;
   JSONObject item=null;String url=site.optString("url"),name=site.optString("name");
   for(int j=0;j<known.length();j++){
    JSONObject candidate=known.optJSONObject(j);
    if(candidate!=null&&url.equals(candidate.optString("url"))&&name.equals(candidate.optString("name"))){item=candidate;break;}
   }
   if(item==null){item=new JSONObject();record(item,"name",name);record(item,"url",url);outcome(item,UNKNOWN,"No check yet",0,0);}
   rows.add(item);
  }
  Collections.sort(rows,Comparator.comparingInt(Sites::rank));
  return rows;
 }
 static String state(JSONObject o){
  String state=o.optString("state"),old=o.optString("status");
  if(!state.isEmpty())return state;
  if(UP.equals(old))return UP;
  if(old.startsWith("HTTP"))return HTTP;
  if("Redirect".equals(old))return REDIRECT;
  return UNKNOWN;
 }
 static boolean good(JSONObject o){return UP.equals(state(o));}
 static int rank(JSONObject o){String s=state(o);return UP.equals(s)?2:UNKNOWN.equals(s)?1:0;}
 static String detail(JSONObject o){
  String note=o.optString("reason");int http=o.optInt("http");
  if(!note.isEmpty())return note;
  if(HTTP.equals(state(o)))return http>0?httpReason(http):o.optString("status","HTTP error");
  if(REDIRECT.equals(state(o)))return "Old check stopped at redirect · retry";
  if(UP.equals(state(o)))return http>0?"HTTP "+http:"Responded successfully";
  return "Reason unavailable · retry";
 }
 static String brief(JSONObject o){
  String state=state(o);int code=o.optInt("http");
  if(HTTP.equals(state))return code>0?"HTTP "+code:o.optString("status","HTTP error");
  if(UNKNOWN.equals(state))return "Not checked";
  if(REDIRECT.equals(state))return "Redirect issue";
  return detail(o);
 }
}
