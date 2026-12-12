package app.controlhud.android;
import org.json.*;
import java.time.Instant;

public final class ProviderStatusTest{
 private static void check(boolean value){if(!value)throw new AssertionError();}
 private static JSONObject row(String id,String state,long time)throws Exception{
  return new JSONObject().put("id",id).put("state",state).put("observedAt",Instant.ofEpochMilli(time).toString());
 }
 private static JSONObject snapshot(long now,JSONArray providers)throws Exception{
  return new JSONObject().put("version",1).put("generatedAt",Instant.ofEpochMilli(now).toString()).put("tasks",new JSONArray()).put("providers",providers);
 }
 public static void main(String[] args)throws Exception{
  long now=System.currentTimeMillis();
  JSONObject claude=row("claude","available",now).put("source","Official statusline")
   .put("metrics",new JSONArray().put(new JSONObject().put("label","Tokens").put("value","3200")))
   .put("meters",new JSONArray().put(new JSONObject().put("label","Five-hour").put("remainingPercent",24)
    .put("resetAt",Instant.ofEpochMilli(now+900000L).toString()))
    .put(new JSONObject().put("label","Bad").put("remainingPercent",101))
    .put(new JSONObject().put("label","Past").put("remainingPercent",100).put("resetAt",Instant.ofEpochMilli(now-60000L).toString())));
  JSONObject grok=row("grok","available",now).put("metrics",new JSONArray().put(new JSONObject().put("label","Requests").put("value","31")));
  JSONObject hermes=row("hermes","degraded",now-31*60000L);
  JSONObject raw=snapshot(now,new JSONArray().put(claude).put(grok).put(hermes).put(row("fake","available",now)));
  check(Tasks.parse(raw.toString()).optJSONArray("providers")==null);
  JSONObject sync=Tasks.parse(raw.toString(),true);
  check(sync.getJSONArray("providers").length()==3);
  check(ProviderStatus.visibleMeters(ProviderStatus.find(sync,"claude"),now).getJSONObject(0).getInt("remainingPercent")==24);
  check(ProviderStatus.visibleMeters(ProviderStatus.find(sync,"claude"),now).length()==1);
  check(ProviderStatus.visibleMeters(ProviderStatus.find(sync,"grok"),now).length()==0);
  check(ProviderStatus.find(sync,"grok").getJSONArray("metrics").length()==1);
  check("Last report stale".equals(ProviderStatus.status(ProviderStatus.find(sync,"hermes"),now)));
  check("Not connected".equals(ProviderStatus.status(ProviderStatus.find(sync,"fake"),now)));
  JSONObject unavailable=Tasks.parse(snapshot(now,new JSONArray().put(new JSONObject(claude.toString()).put("state","unavailable"))).toString(),true);
  check(ProviderStatus.visibleMeters(ProviderStatus.find(unavailable,"claude"),now).length()==0);
  JSONObject cleared=Feed.merge(sync,new JSONObject().put("generatedAt",raw.getString("generatedAt")).put("tasks",new JSONArray()));
  check(!cleared.has("providers"));
  check(WidgetPresentation.mode("provider"));
  System.out.println("Authenticated provider schema, real optional quota, stale/unavailable masking and provider pin passed");
 }
}
