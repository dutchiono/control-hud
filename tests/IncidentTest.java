package app.controlhud.android;
import org.json.*;
import java.time.Instant;

public final class IncidentTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  JSONObject site=new JSONObject().put("name","Example").put("url","https://example.com/private/API_KEY?secret=value").put("status","HTTP 503").put("http",503);
  String report=Incident.site(site,1000L);
  check(report.contains("example.com")&&report.contains("HTTP 503")&&report.contains("Observed from this phone"));
  check(!report.contains("private")&&!report.contains("secret")&&!report.contains("API_KEY"));
  check(Incident.sameSite(site,site.getString("url"),"Example"));
  check(!Incident.sameSite(site,site.getString("url"),"Another"));
  JSONObject alert=new JSONObject().put("title","Failed units: nginx.service").put("summary","private metadata").put("observedAt",Instant.now().toString());
  check(Incident.host(alert).contains("nginx.service")&&!Incident.host(alert).contains("private metadata"));
  check(!Incident.key(alert).equals(Incident.key(new JSONObject(alert.toString()).put("observedAt","older"))));
  JSONObject running=new JSONObject().put("version",1).put("generatedAt",Instant.now().toString()).put("tasks",new JSONArray()
   .put(new JSONObject().put("id","job").put("title","Watchdog").put("status","working")));
  check(Hud.dotReadout(running).contains("1 reported active"));check("Watchdog".equals(Hud.topDotWork(running)));
  check(Hud.workTitles(running).contains("Reported active: Watchdog"));
  check(!Hud.validEmail("a@example.com\\ncode")&&Hud.validEmail("a+b@example.com"));
  check(CodexPairing.parse("{\"state\":\"connected\",\"accountEmail\":\"a@example.com\"}",false).has("accountEmail"));
  System.out.println("Incident redaction, matched target, Dot activity and account identity passed");
 }
}
