package app.controlhud.android;
import org.json.*;
import java.time.Instant;
import java.util.*;

public final class WidgetPresentationTest {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static JSONObject meter(String slot,int window,int left,long reset)throws Exception{
  return new JSONObject().put("slot",slot).put("windows",new JSONArray().put(new JSONObject().put("durationMinutes",window)
   .put("resetsAt",Instant.ofEpochMilli(reset)).put("remainingPercent",left)));
 }
 public static void main(String[] args)throws Exception{
  long now=1800000000000L;
  JSONObject snapshot=new JSONObject().put("observedAt",Instant.ofEpochMilli(now-60000L));
  JSONObject low=meter("slot1",300,10,now+65*60000L),high=meter("slot2",300,70,now+120*60000L),
   expired=meter("slot-aaaaaaaaaaaaaaaaaaaaaaaa",300,99,now-1),
   onlyWeek=meter("slot-aaaaaaaaaaaaaaaaaaaaaaaa",10080,80,now+25*3600000L);
  check("resets in 1h 5m".equals(WidgetPresentation.reset(Hud.reading(low,0),now)));
  check(WidgetPresentation.reset(Hud.reading(expired,0),now).isEmpty());
  check(WidgetPresentation.bestRoom(snapshot,Arrays.asList(low,expired,high,onlyWeek),0,now)==high);
  check(WidgetPresentation.bestRoom(snapshot,Arrays.asList(low,high,onlyWeek),1,now)==null);
  check(WidgetPresentation.bestRoom(snapshot,Arrays.asList(low,high,onlyWeek),0,now+35*60000L)==null);
  check(WidgetPresentation.bestRoom(snapshot,Arrays.asList(low,meter("slot2",300,10,now+120*60000L)),0,now)==null);
  JSONObject noCheck=new JSONObject().put("name","No check"),failed=new JSONObject().put("status","HTTP 503");
  check(WidgetPresentation.topIncident(Arrays.asList(noCheck,failed))==failed);
  check(WidgetPresentation.topIncident(Arrays.asList(noCheck))==null);
  check(WidgetPresentation.mode("all")&&WidgetPresentation.mode("account")&&!WidgetPresentation.mode("external"));
  System.out.println("Widget pin modes, incident selection, countdowns, and comparable fresh headroom passed");
 }
}
