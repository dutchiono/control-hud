package app.controlhud.android;
import org.json.*;
import java.time.Instant;

public final class DynamicAccountsTest {
 static final String SLOT="slot-0123456789abcdef01234567";
 static void check(boolean b){if(!b)throw new AssertionError();}
 static JSONObject row(String id)throws Exception{return new JSONObject().put("slot",id);}
 static String roster(JSONObject... rows)throws Exception{JSONArray array=new JSONArray();for(JSONObject r:rows)array.put(r);return new JSONObject().put("slots",array).toString();}
 static void reject(String raw)throws Exception{try{CodexPairing.parseRoster(raw);}catch(JSONException expected){return;}throw new AssertionError("Roster passed unexpectedly");}
 public static void main(String[] args)throws Exception{
  JSONArray three=CodexPairing.parseRoster(roster(row("slot1"),row("slot2"),row(SLOT)));
  check(three.length()==3&&SLOT.equals(three.getJSONObject(2).getString("slot")));
  check(CodexPairing.pref("codexAlias","slot1").equals("codexAlias0"));
  check(CodexPairing.pref("codexAlias",SLOT).endsWith(SLOT));
  reject(roster(row("slot1"),row("slot1")));reject(roster(row("slot-../../secret")));reject(roster(row("slot-xyz")));
  JSONObject meter=new JSONObject().put("slot",SLOT).put("remainingPercent",78).put("dotSlot",true);
  JSONObject envelope=new JSONObject().put("codex",new JSONObject().put("observedAt",Instant.now().toString()).put("accounts",new JSONArray().put(meter)));
  JSONObject parsed=CodexPairing.parseMeters(envelope.toString());
  check(SLOT.equals(CodexPairing.dotSlot(three,parsed)));
  check(Hud.remaining(parsed.getJSONArray("accounts").getJSONObject(0))==78);
  three.getJSONObject(0).put("dotSlot",true);
  check(CodexPairing.dotSlot(three,parsed)==null);
  long old=System.currentTimeMillis()-16*60000L;
  JSONObject snapshot=new JSONObject().put("version",1).put("generatedAt",Instant.ofEpochMilli(old).toString()).put("tasks",new JSONArray());
  check(!Hud.dotFresh(snapshot)&&!Hud.dotReadout(snapshot).contains("0 reported"));
  System.out.println("Dynamic account list, scope attribution, direct remaining percentages and stale work report passed");
 }
}
