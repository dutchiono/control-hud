package app.controlhud.android;

import java.time.Instant;
import org.json.*;

public final class HudReleaseTest {
 static JSONObject site(String url,String state)throws Exception{return new JSONObject().put("name","Test").put("url",url).put("state",state);}
 static JSONObject snapshot(long at,JSONObject row)throws Exception{return new JSONObject().put("checked",at).put("sites",new JSONArray().put(row));}
 static void require(boolean b,String msg){if(!b)throw new AssertionError(msg);}
 public static void main(String[] argv)throws Exception{
  long t=System.currentTimeMillis()-20*60_000L;
  String url="https://test.example/";
  JSONObject up=site(url,Sites.UP),down=site(url,Sites.HTTP);
  JSONObject ok=snapshot(t,up),fail=snapshot(t+60_000L,down),again=snapshot(t+9*60_000L,down);
  IncidentTimeline.track(new JSONObject(),ok);IncidentTimeline.track(ok,fail);IncidentTimeline.track(fail,again);
  require("failing for 8 min".equals(IncidentTimeline.age(again,down,t+9*60_000L)),"duration");
  require(IncidentTimeline.entry(again,down).optLong("lastSuccess")==t,"last successful check");
  require(IncidentTimeline.age(again,down,t+90*60_000L).isEmpty(),"stale failure not presented as current duration");
  JSONObject recovered=snapshot(t+11*60_000L,up);IncidentTimeline.track(again,recovered);
  require(!IncidentTimeline.entry(recovered,up).has("firstFailed"),"recovery resets onset");
  JSONObject afterGap=snapshot(t+50*60_000L+5*60_000L,down);IncidentTimeline.track(again,afterGap);
  require(IncidentTimeline.entry(afterGap,down).optLong("firstFailed")==afterGap.optLong("checked"),"gap doesn't imply continuous failure");
  String now=Instant.now().minusSeconds(15).toString();
  JSONObject proof=new JSONObject().put("repo","example-owner/example-repo").put("environment","production").put("label","Example repo")
   .put("sha","457abc1234567890123456789012345678901234").put("live_sha","123abc1234567890123456789012345678901234")
   .put("observed_at",now).put("live_verified_at",now).put("live_status","verified").put("workflow_status","passed")
   .put("workflow_run_url","https://github.com/example-owner/example-repo/actions/runs/389").put("merge_url","https://github.com/wrong/repo/pull/5");
  JSONObject noProof=new JSONObject(proof.toString()).put("environment","staging");
  noProof.remove("live_sha");
  JSONObject data=new JSONObject().put("version",1).put("generatedAt",now).put("tasks",new JSONArray())
   .put(DeploymentReceipts.KEY,new JSONArray().put(proof).put(noProof));
  require(!Tasks.parse(data.toString()).has(DeploymentReceipts.KEY),"manual task data is not deploy evidence");
  JSONArray rows=Tasks.parse(data.toString(),true).getJSONArray(DeploymentReceipts.KEY);
  require(rows.length()==2,"separate deployment lanes");
  JSONObject row=rows.getJSONObject(0),staging=rows.getJSONObject(1);
  require(!row.getString("sha").equals(row.getString("live_sha")),"newer CI is not live SHA");
  require(row.getString("workflow_run_url").endsWith("/389")&&row.getString("merge_url").isEmpty(),"exact sender repository links only");
  require(staging.getString("live_status").equals("unverified"),"no positive label without evidence");
  System.out.println("HudReleaseTest passed");
 }
}
