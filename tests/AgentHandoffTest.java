package app.controlhud.android;
import org.json.*;

public final class AgentHandoffTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception {
  JSONObject site=new JSONObject().put("name","Example").put("url","https://example.org/private/key?token=secret").put("status","HTTP 503").put("http",503);
  String prompt=AgentHandoff.prompt(Incident.site(site,1000L));
  check(prompt.contains("read-only")&&prompt.contains("without my approval")&&prompt.contains("example.org")&&prompt.contains("HTTP 503"));
  check(!prompt.contains("private/key")&&!prompt.contains("token=secret")&&!prompt.contains("Can you look into this?"));
  check(AgentHandoff.prompt("bad\u202Etext").isEmpty()&&AgentHandoff.prompt("a".repeat(551)).isEmpty());
  JSONObject alert=new JSONObject().put("title","Failed units: nginx.service").put("summary","untrusted raw logs");
  String server=AgentHandoff.prompt(Incident.host(alert));
  check(server.contains("nginx.service")&&!server.contains("untrusted raw logs"));
  android.content.Intent send=AgentHandoff.send(prompt);
  check("android.intent.action.SEND".equals(send.getAction())&&"text/plain".equals(send.getType())&&prompt.equals(send.getStringExtra("android.intent.extra.TEXT"))&&send.getPackage()==null);
  System.out.println("Reviewed agent prompt matches incident and excludes sensitive paths/logs");
 }
}
