package app.controlhud.android;

import android.content.Intent;

final class AgentHandoff {
 static final String PREVIEW="agentPreview";
 private static final String INSTRUCTION="Investigate the incident below. Start with read-only checks, explain the likely cause, and suggest the safest next step. Do not change or deploy anything without my approval.";
 private static final int MAX_REPORT=550;
 private AgentHandoff(){}
 static String prompt(String report){
  if(report==null)return "";
  String safe=report.trim();
  String trailing="\nCan you look into this?";
  if(safe.endsWith(trailing))safe=safe.substring(0,safe.length()-trailing.length());
  if(safe.isEmpty()||safe.length()>MAX_REPORT||safe.codePoints().anyMatch(ch->
    (Character.isISOControl(ch)&&ch!='\n')||Character.getType(ch)==Character.FORMAT||ch==0x2028||ch==0x2029))return "";
  return INSTRUCTION+"\n\n"+safe;
 }
 static Intent send(String payload){
  return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,payload);
 }
}
