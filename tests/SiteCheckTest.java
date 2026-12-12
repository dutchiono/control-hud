package app.controlhud.android;
import java.net.*;
import java.io.IOException;
import javax.net.ssl.SSLHandshakeException;
import java.util.*;
import org.json.*;

public final class SiteCheckTest {
 private static final String ROOT="https://example.com/";
 private static JSONObject site(String name,String path)throws Exception{
  return new JSONObject().put("name",name).put("url",ROOT+path);
 }
 private static class Response extends HttpURLConnection{
  final int status;final String location;boolean closed;
  Response(URL url,int status,String location){super(url);this.status=status;this.location=location;}
  public void disconnect(){closed=true;}public boolean usingProxy(){return false;}public void connect(){}
  public int getResponseCode(){return status;}
  public String getHeaderField(String name){return "Location".equalsIgnoreCase(name)?location:null;}
 }
 private static class Fake implements Sites.Connector{
  final Map<String,Object> available=new HashMap<>();final List<Response> requests=new ArrayList<>();
  void add(String path,int code,String location)throws Exception{
   URL u=new URL(ROOT+path);available.put(u.toString(),new Response(u,code,location));
  }
  void fail(String path,IOException failure){available.put(ROOT+path,failure);}
  public HttpURLConnection open(String url)throws IOException{
   Object value=available.get(url);
   if(value instanceof IOException)throw (IOException)value;
   if(!(value instanceof Response))throw new AssertionError("Unexpected request "+url);
   Response res=(Response)value;requests.add(res);return res;
  }
 }
 private static void equal(Object expected,Object actual){if(!expected.equals(actual))throw new AssertionError(expected+" != "+actual);}
 public static void main(String[] args)throws Exception{
  Fake f=new Fake();
  f.add("",301,"/home#section");f.add("home",200,null);f.add("missing",404,null);f.add("down",503,null);
  f.add("cycle",308,"/cycle");f.add("downgrade",302,"http://example.com/");f.add("bad",302,null);
  for(int j=0;j<=4;j++)f.add("chain"+j,307,"/chain"+(j+1));
  f.fail("dns",new UnknownHostException());f.fail("tls",new SSLHandshakeException("test"));f.fail("time",new SocketTimeoutException());
  JSONObject up=Sites.check(site("Working",""),f), missing=Sites.check(site("Missing","missing"),f);
  equal("Up",Sites.state(up));equal("HTTP 200 after redirect",Sites.detail(up));equal(1,up.getInt("redirects"));
  equal("HTTP 404 · page not found",Sites.detail(missing));
  equal("HTTP 503 · service unavailable",Sites.detail(Sites.check(site("Down","down"),f)));
  equal("Redirect loop",Sites.detail(Sites.check(site("Loop","cycle"),f)));
  equal("Redirect not using safe HTTPS",Sites.detail(Sites.check(site("Downgrade","downgrade"),f)));
  equal("HTTP 302 missing redirect destination",Sites.detail(Sites.check(site("Bad","bad"),f)));
  equal("Too many redirects",Sites.detail(Sites.check(site("Chain","chain0"),f)));
  equal("DNS could not resolve",Sites.detail(Sites.check(site("DNS","dns"),f)));
  equal("Request timed out",Sites.detail(Sites.check(site("Timed","time"),f)));
  equal("TLS connection failed",Sites.detail(Sites.check(site("TLS","tls"),f)));
  for(Response r:f.requests){equal(true,r.closed);equal(false,r.getInstanceFollowRedirects());}
  JSONObject checked=new JSONObject().put("sites",new JSONArray().put(up).put(missing));
  JSONObject wanted=new JSONObject().put("sites",new JSONArray().put(site("Working","")).put(site("New","new")).put(site("Missing","missing")));
  List<JSONObject> result=Sites.ordered(checked,wanted);
  equal("Missing",result.get(0).getString("name"));equal("No check yet",Sites.detail(result.get(1)));equal("Up",Sites.state(result.get(2)));
  Fake trio=new Fake();
  trio.add("home",200,null);trio.add("shop",200,null);
  trio.fail("web",new SSLHandshakeException("unrecognized_name"));
  JSONArray actual=new JSONArray().put(Sites.check(site("Main site","home"),trio)).put(Sites.check(site("Shop","shop"),trio)).put(Sites.check(site("Demo","web"),trio));
  JSONArray config=new JSONArray().put(site("Main site","home")).put(site("Shop","shop")).put(site("Demo","web"));
  JSONObject first=Sites.ordered(new JSONObject().put("sites",actual),new JSONObject().put("sites",config)).get(0);
  equal("Demo",first.getString("name"));equal("TLS connection failed",Sites.detail(first));
  JSONObject oldWatch=new JSONObject().put("sites",actual);
  JSONObject oldConfig=new JSONObject().put("sites",config);
  equal(true,Sites.covers(oldWatch,oldConfig));
  config.put(site("Example repo","trainer"));
  equal(false,Sites.covers(oldWatch,oldConfig));
  String configFile=new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("app/src/main/assets/watchlist.json")),java.nio.charset.StandardCharsets.UTF_8);
  JSONObject defaults=new JSONObject(configFile);Data.validate(defaults);
  equal(0,defaults.getJSONArray("sites").length());
  JSONObject imported=new JSONObject().put("sites",new JSONArray().put(new JSONObject().put("name","My renamed example").put("url","https://example.org/")).put(site("External","x")));
  JSONArray remote=new JSONArray().put(new JSONObject().put("label","Example").put("url","https://example.org/"))
   .put(new JSONObject().put("label","New service").put("url","https://service.hud.example.org/"))
   .put(new JSONObject().put("label","Unsafe").put("url","https://localhost/private"))
   .put(new JSONObject().put("label","Unsafe").put("url","https://app.hud.example.org/?secret=1"));
  JSONObject combined=Data.withHostedSites(imported,new JSONObject().put("sites",remote));
  equal(3,combined.getJSONArray("sites").length());
  equal("My renamed example",combined.getJSONArray("sites").getJSONObject(0).getString("name"));
  equal("New service",combined.getJSONArray("sites").getJSONObject(2).getString("name"));
  equal(2,imported.getJSONArray("sites").length());
  System.out.println("Website checker cases passed");
 }
}
