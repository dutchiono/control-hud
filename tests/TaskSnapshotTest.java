package app.controlhud.android;

import org.json.*;

public final class TaskSnapshotTest {
 private static void equal(Object expected,Object actual){
  if(!expected.equals(actual))throw new AssertionError("Expected "+expected+", got "+actual);
 }
 private static String wrap(String rows){
  return "{\"version\":1,\"generatedAt\":\"2026-01-01T00:00:00Z\",\"tasks\":["+rows+"]}";
 }
 private static String task(String id,String status){
  return "{\"id\":\""+id+"\",\"status\":\""+status+"\",\"title\":\"Task\",\"extra\":\"not stored\"}";
 }
 private static void reject(String raw)throws Exception {
  try{Tasks.parse(raw);}catch(JSONException expected){return;}
  throw new AssertionError("Unexpected acceptance: "+raw);
 }
 public static void main(String[] args)throws Exception {
  JSONObject parsed=Tasks.parse(wrap(task("a","working")+","+task("b","blocked")+","+task("c","done")));
  equal("1 working · 1 blocked · 1 done",Tasks.summary(parsed));
  equal("0 working · 0 blocked · 0 done",Tasks.summary(Tasks.parse(wrap(""))));
  equal("Work status · tap to open",Tasks.summary(null));
  equal(false,parsed.getJSONArray("tasks").getJSONObject(0).has("extra"));
  reject(wrap(task("duplicated","working")+","+task("duplicated","done")));
  reject(wrap(task("a","pending")));
  reject(wrap(task("../other","done")));
  reject(wrap(task("a","done")).replace("Task","left\\u202Eright"));
  reject(wrap("").replace("version\":1","version\":2"));
  reject(wrap("").replace("2026-","9998-"));
  reject(wrap("")+"{}");
  reject(wrap("").replace("2026-01-01T00:00:00Z","not a date"));
  System.out.println("Task snapshot parser cases passed");
 }
}
