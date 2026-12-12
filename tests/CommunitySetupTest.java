package app.controlhud.android;
import org.json.*;
import java.nio.file.*;
import java.net.HttpURLConnection;
public class CommunitySetupTest{
 static void ok(boolean value){if(!value)throw new AssertionError();}
 interface Input{void parse()throws Exception;}
 static void refuse(Input input)throws Exception{try{input.parse();}catch(JSONException e){return;}throw new AssertionError("Input accepted");}
 public static void main(String[] args)throws Exception{
  JSONObject defaults=new JSONObject(Files.readString(Path.of("app/src/main/assets/watchlist.json")));
  Data.validate(defaults);
  ok(defaults.getJSONArray("sites").length()==0&&defaults.getJSONArray("repos").length()==0);
  ok(Endpoint.origin("https://HUD.example.org:8443/").equals("https://hud.example.org:8443"));
  for(String raw:new String[]{"http://hud.example.org","https://user:hudtoken@hud.example.org","https://hud.example.org/elsewhere","https://hud.example.org?token=hello","https://hud.example.org/#secret","https://hud.example.org:0","https://hud.example.org:65536","https://hud.example.org:"})
   refuse(()->Endpoint.origin(raw));
  ok(Endpoint.credential("0".repeat(64)).length()==64);
  refuse(()->Endpoint.credential("abc"));refuse(()->Endpoint.credential("a".repeat(64)+"\nauthorization: hidden"));
  HttpURLConnection c=Data.connection("https://hud.example.org/control-feed/tasks.json");
  ok(!c.getInstanceFollowRedirects());c.disconnect();
  System.out.println("Blank first-run config, strict HTTPS origins, credential format and no redirects passed");
 }
}
