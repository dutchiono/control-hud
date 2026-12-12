package app.controlhud.android;
import org.json.*;
import java.time.Instant;
public final class HudTest {
 static void eq(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
 static JSONObject row(int minutes,int remaining)throws Exception{return new JSONObject().put("durationMinutes",minutes).put("remainingPercent",remaining);}
 static JSONObject parse(JSONObject meter)throws Exception{
  meter.put("slot","slot1");
  String raw=new JSONObject().put("codex",new JSONObject().put("observedAt",Instant.now().toString()).put("accounts",new JSONArray().put(meter))).toString();
  return CodexPairing.parseMeters(raw).getJSONArray("accounts").getJSONObject(0);
 }
 public static void main(String[] args)throws Exception {
  JSONObject meter=parse(new JSONObject().put("windows",new JSONArray().put(row(300,92)).put(row(10080,46)).put(row(1440,20))));
  eq(92,Hud.remaining(Hud.reading(meter,0)));eq(46,Hud.remaining(Hud.reading(meter,1)));
  eq(true,Hud.reading(parse(new JSONObject().put("windows",new JSONArray().put(row(1440,20)))),0)==null);
  JSONObject old=parse(new JSONObject().put("remainingPercent",70).put("window","Weekly"));
  eq(70,Hud.remaining(Hud.reading(old,1)));eq(true,Hud.reading(old,0)==null);
  JSONObject arbitrary=parse(new JSONObject().put("remainingPercent",20).put("window","24-hour"));
  eq(true,Hud.reading(arbitrary,1)==null);eq("24-hour",Hud.legacyLabel(arbitrary));
  eq(false,Hud.validName("me@example.com"));eq(true,Hud.validName("Main account"));
  eq("—",Hud.resource(null,"load1m"));eq("30%",Hud.resource(new JSONObject().put("diskPercent",30),"diskPercent"));
  System.out.println("HUD dual windows, legacy labels, alias safety, and resource format passed");
 }
}
