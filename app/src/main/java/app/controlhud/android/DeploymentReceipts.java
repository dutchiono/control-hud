package app.controlhud.android;

import java.net.URI;
import java.time.Instant;
import java.util.*;
import org.json.*;

final class DeploymentReceipts {
 static final String KEY="deployment_receipts";
 private static final Set<String> WORKFLOW=new HashSet<>(Arrays.asList("passed","failed","running","unavailable"));
 private static final Set<String> LIVE=new HashSet<>(Arrays.asList("verified","unverified","unavailable"));
 static JSONArray clean(JSONObject source) {
  JSONArray items=source.optJSONArray(KEY), out=new JSONArray();
  Set<String> seen=new HashSet<>();
  if(items==null)return out;
  for(int i=0;i<Math.min(16,items.length());i++){
   try{
    JSONObject row=items.getJSONObject(i);String repo=Tasks.field(row,"repo",140,true),env=Tasks.field(row,"environment",40,true);
    if(!repo.matches("[A-Za-z0-9-]{1,39}/[A-Za-z0-9_.-]{1,100}")||!env.matches("[A-Za-z0-9][A-Za-z0-9 _.()-]{0,39}"))continue;
    String observed=time(row,"observed_at"),merged=time(row,"merged_at"),completed=time(row,"workflow_completed_at"),verified=time(row,"live_verified_at");
    if(observed.isEmpty()||!seen.add((repo+"/"+env).toLowerCase(Locale.ROOT)))continue;
    String candidate=sha(row,"sha"),live=sha(row,"live_sha");
    String work=row.optString("workflow_status"),state=row.optString("live_status");
    if(!WORKFLOW.contains(work))work="unavailable";
    if(!LIVE.contains(state))state="unavailable";
    if("verified".equals(state)&&(live.isEmpty()||verified.isEmpty()))state="unverified";
    String label=Tasks.field(row,"label",48,false);
    out.put(new JSONObject().put("repo",repo).put("environment",env).put("label",label).put("sha",candidate).put("live_sha",live)
     .put("observed_at",observed).put("merged_at",merged).put("workflow_completed_at",completed).put("live_verified_at",verified)
     .put("workflow_status",work).put("live_status",state).put("workflow_run_url",github(row.optString("workflow_run_url"),repo,"actions/runs"))
     .put("merge_url",github(row.optString("merge_url"),repo,"pull")).put("live_url",site(row.optString("live_url"))));
   }catch(Exception ignored){}
  }
  return out;
 }
 static String sha(JSONObject row,String key){
  String s=row.optString(key);return s.matches("[a-fA-F0-9]{7,64}")?s.toLowerCase(Locale.ROOT):"";
 }
 static String shortSha(String sha){return sha.length()<7?"unknown commit":sha.substring(0,7);}
 static long millis(String time){try{return Instant.parse(time).toEpochMilli();}catch(Exception e){return 0L;}}
 static String time(JSONObject row,String key){
  String s=row.optString(key);long at=millis(s);
  return at>0&&at<=System.currentTimeMillis()+5*60_000L?s:"";
 }
 private static URI cleanUrl(String s){
  try{URI u=new URI(s);
   return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getUserInfo()==null&&u.getPort()==-1&&u.getRawFragment()==null&&u.getRawQuery()==null?u:null;
  }catch(Exception e){return null;}
 }
 private static String github(String s,String repo,String route){
  URI u=cleanUrl(s);if(u==null||!"github.com".equals(u.getHost()))return "";
  return u.getRawPath().matches("(?i)/"+java.util.regex.Pattern.quote(repo)+"/"+route+"/[0-9]+")?s:"";
 }
 private static String site(String s){URI u=cleanUrl(s);return u!=null?s:"";}
 static boolean stale(JSONObject row,long now){return now-millis(row.optString("observed_at"))>=Tasks.STALE_MS;}
}
