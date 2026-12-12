package app.controlhud.android;
import org.json.*;
public final class ConnectionImportTest {
 static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
 static void bad(String raw)throws Exception{
  try{ConnectionSetup.parse(raw);throw new AssertionError("invalid setup accepted");}catch(JSONException ok){}
 }
 public static void main(String[] args)throws Exception{
  String a=new String(new char[64]).replace('\0','a'),b=a.replace('a','b'),c=a.replace('a','c');
  JSONObject feed=new JSONObject().put("version",1).put("feedOrigin","https://hud.example.org/").put("feedToken",a);
  ConnectionSetup f=ConnectionSetup.parse(feed.toString());
  check(f.hasFeed()&&!f.hasCodex(),"feed-only import");
  check(f.feedOrigin.equals("https://hud.example.org"),"address normalized");
  check(!f.description().contains(a),"never preview token");
  bad(new JSONObject(feed.toString()).put("feedOrigin","http://hud.example.org/").toString());
  bad(new JSONObject(feed.toString()).put("feedOrigin","https://hud.example.org/logs").toString());
  bad(new JSONObject(feed.toString()).put("feedOrigin","https://evil@hud.example.org").toString());
  bad(feed.toString()+"{}");bad(new JSONObject().put("version",1).put("feedOrigin","https://hud.example.org").toString());
  JSONObject mixed=new JSONObject(feed.toString()).put("codexPairingOrigin","https://codex.example.org").put("codexPairingToken",b).put("codexStatusToken",c);
  ConnectionSetup both=ConnectionSetup.parse(mixed.toString());
  check(both.description().contains("https://codex.example.org")&&!both.description().contains(c),"review exact bridge without credential");
  bad(new JSONObject(mixed.toString()).put("codexStatusToken",a).toString());
  mixed.remove("feedOrigin");mixed.remove("feedToken");
  check(!ConnectionSetup.parse(mixed.toString()).hasFeed(),"restore Codex alone");
  check(ConnectionSetup.manual("https://hud.example.org",a).hasFeed(),"manual route retained");
  System.out.println("Connection import, manual path, HTTPS review, and token-scope tests passed");
 }
}
