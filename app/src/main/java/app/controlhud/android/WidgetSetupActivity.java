package app.controlhud.android;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.*;
import android.os.Bundle;
import android.graphics.Color;
import android.view.View;
import android.widget.*;
import java.util.*;
import org.json.*;

public final class WidgetSetupActivity extends Activity {
 private static class Choice{
  final String mode,key,label;
  Choice(String mode,String key,String label){this.mode=mode;this.key=key;this.label=label;}
 }
 static String pref(int id,String field){return "widgetFocus"+field+id;}
 @Override protected void onCreate(Bundle state){
  super.onCreate(state);
  int id=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
  Intent result=new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,id);setResult(RESULT_CANCELED,result);
  AppWidgetManager manager=AppWidgetManager.getInstance(this);
  AppWidgetProviderInfo info=manager.getAppWidgetInfo(id);
  if(info==null||!new ComponentName(this,ControlWidget.class).equals(info.provider)){finish();return;}
  ArrayList<Choice> choices=new ArrayList<>();
  choices.add(new Choice("all","","All tabs"));choices.add(new Choice("overview","","Overview only"));choices.add(new Choice("codex","","AI providers"));
  choices.add(new Choice("work","","Work"));choices.add(new Choice("needs","","Needs You"));
  for(JSONObject site:Sites.ordered(Data.snapshot(this),Data.effectiveConfig(this)))
   choices.add(new Choice("site",site.optString("url"),"Site: "+site.optString("name")));
  JSONArray registered=CodexPairing.roster(this);JSONObject codex=CodexPairing.meterSnapshot(this);
  for(int i=0;i<registered.length();i++){
   JSONObject account=registered.optJSONObject(i);if(account==null)continue;
   String slot=account.optString("slot");if(!CodexPairing.validId(slot))continue;
   choices.add(new Choice("account",slot,"Codex: "+Hud.name(this,slot,CodexPairing.meter(this,codex,slot),i+1)));
  }
  for(String idValue:ProviderStatus.IDS)choices.add(new Choice("provider",idValue,"AI: "+ProviderStatus.label(idValue)));
  SharedPreferences prefs=Data.prefs(this);
  String mode=prefs.getString(pref(id,"Mode"),"all"),key=prefs.getString(pref(id,"Key"),"");
  LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(18),dp(18),dp(18),dp(18));
  TextView heading=new TextView(this);heading.setText("Pin this widget");heading.setTextSize(23);heading.setTextColor(Color.WHITE);body.addView(heading);
  TextView note=new TextView(this);note.setText("Choose what this copy shows. Another copy can show a different view.");note.setPadding(0,dp(5),0,dp(9));body.addView(note);
  ListView list=new ListView(this);list.setChoiceMode(ListView.CHOICE_MODE_SINGLE);List<String> labels=new ArrayList<>();
  int selected=0;
  for(int i=0;i<choices.size();i++){Choice c=choices.get(i);labels.add(c.label);if(c.mode.equals(mode)&&c.key.equals(key))selected=i;}
  list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_single_choice,labels));list.setItemChecked(selected,true);
  body.addView(list,new LinearLayout.LayoutParams(-1,0,1));
  Button save=new Button(this);save.setText("Save widget view");body.addView(save);
  save.setOnClickListener(v->{
   int picked=list.getCheckedItemPosition();if(picked<0||picked>=choices.size())return;
   Choice choice=choices.get(picked);
   int tab="codex".equals(choice.mode)||"account".equals(choice.mode)||"provider".equals(choice.mode)?1:"work".equals(choice.mode)||"needs".equals(choice.mode)?2:0;
   prefs.edit().putString(pref(id,"Mode"),choice.mode).putString(pref(id,"Key"),choice.key).putInt("widgetTab"+id,tab).apply();
   ControlWidget.render(this);RefreshJob.request(this,false);setResult(RESULT_OK,result);finish();
  });setContentView(body);
 }
 private int dp(int n){return Math.round(getResources().getDisplayMetrics().density*n);}
}
