package app.controlhud.android;
import org.json.*;
import java.net.URI;
import java.time.Instant;
import java.util.regex.*;

final class Incident {
 private static final Pattern UNIT=Pattern.compile("(?:^|[^A-Za-z0-9@._:-])([A-Za-z0-9@_.:-]{1,80}\\.service)(?![A-Za-z0-9@._:-])");
 static String key(JSONObject alert){
  if(alert==null)return null;
  return alert.optString("title")+"\n"+alert.optString("observedAt")+"\n"+alert.optString("url");
 }
 static boolean sameSite(JSONObject site,String url,String name){
  return site!=null&&url!=null&&name!=null&&url.equals(site.optString("url"))&&name.equals(site.optString("name"));
 }
 static String site(JSONObject result,long checked){
  String host="";
  try{URI uri=new URI(result.optString("url"));if("https".equals(uri.getScheme())&&uri.getHost()!=null)host=uri.getHost();}
  catch(Exception ignored){}
  String state=Sites.state(result);
  String reason=Sites.detail(result);
  if(reason.length()>100||!reason.matches("[A-Za-z0-9 /·:.,-]+"))reason="See the latest phone check";
  String status=state.equals(Sites.UNKNOWN)?"No usable check":state+" · "+reason;
  return "Control HUD website check"+(host.isEmpty()?"":": "+host)+"\n"+status+
   (checked<=0||state.equals(Sites.UNKNOWN)?"":"\nObserved from this phone: "+Instant.ofEpochMilli(checked))+"\nCan you look into this?";
 }
 static String host(JSONObject alert){
  Matcher unit=UNIT.matcher(alert.optString("title"));
  String status=unit.find()?"Failed systemd unit: "+unit.group(1):"The private server health feed reported an alert.";
  String time=alert.optString("observedAt");
  try{time=Instant.parse(time).toString();}catch(Exception ignored){time="";}
  return "Control HUD server alert\n"+status+(time.isEmpty()?"":"\nObserved: "+time)+"\nCan you look into this?";
 }
}
