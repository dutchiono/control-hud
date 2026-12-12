package app.controlhud.android;
import org.json.*;
import java.time.Instant;

public final class CodexPairingTest {
 interface Call{void run()throws Exception;}
 static void equal(Object a,Object b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
 static void reject(Call test)throws Exception{
  try{test.run();}catch(JSONException e){return;}throw new AssertionError("Input accepted unexpectedly");
 }
 public static void main(String[] args)throws Exception{
  equal("https://hud.example.org",CodexPairing.origin("https://hud.example.org/"));
  equal("https://control.hud.example.org",CodexPairing.origin("https://control.hud.example.org"));
  for(String bad:new String[]{"http://hud.example.org","https://hud.example.org:0","https://bad@hud.example.org","https://hud.example.org/evil","https://hud.example.org/?q=1","https://hud.example.org/#bad"})reject(()->CodexPairing.origin(bad));
  String start=new JSONObject().put("state","awaiting_approval").put("verificationUrl",CodexPairing.VERIFY)
   .put("userCode","ABCD-1234").put("expiresAt",Instant.now().plusSeconds(300).toString()).put("unexpectedToken","never retain").toString();
  JSONObject parsed=CodexPairing.parse(start,true);
  equal("ABCD-1234",parsed.getString("userCode"));
  equal(false,parsed.has("unexpectedToken"));
  equal("ABCD-1234",CodexPairing.parse(start,false).getString("userCode"));
  for(String bad:new String[]{"https://auth.openai.com.evil.test/codex/device","https://auth.openai.com/codex/device?code=1234","https://auth.openai.com/codex/device/#other","http://auth.openai.com/codex/device"})reject(()->CodexPairing.parse(new JSONObject(start).put("verificationUrl",bad).toString(),true));
  reject(()->CodexPairing.parse(start.replace("ABCD-1234","paste a secret"),true));
  reject(()->CodexPairing.parse("{\"state\":\"other\"}",false));
  equal("slot1",CodexPairing.id(0));equal("slot2",CodexPairing.id(1));
  JSONObject meter=new JSONObject().put("label","Personal").put("slot","slot1").put("remainingPercent",45).put("window","weekly");
  JSONObject envelope=new JSONObject().put("codex",new JSONObject().put("observedAt",Instant.now().toString()).put("accounts",new JSONArray().put(meter)));
  equal(45,CodexPairing.parseMeters(envelope.toString()).getJSONArray("accounts").getJSONObject(0).getInt("remainingPercent"));
  envelope.getJSONObject("codex").getJSONArray("accounts").put(meter);
  reject(()->CodexPairing.parseMeters(envelope.toString()));
  System.out.println("Codex pairing origin, verification URL, one-time code and state cases passed");
 }
}
