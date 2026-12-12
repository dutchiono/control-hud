package app.controlhud.android;

import org.json.*;

final class ConnectionSetup {
 final String feedOrigin,feedToken,codexOrigin,codexPairingToken,codexStatusToken;
 private ConnectionSetup(String origin,String feed,String bridge,String pair,String read){
  feedOrigin=origin;feedToken=feed;codexOrigin=bridge;codexPairingToken=pair;codexStatusToken=read;
 }
 static ConnectionSetup manual(String origin,String token)throws JSONException{
  return new ConnectionSetup(Endpoint.origin(origin),Endpoint.credential(token),"","","");
 }
 static ConnectionSetup parse(String raw)throws JSONException{
  JSONTokener p=new JSONTokener(raw);Object v=p.nextValue();
  if(!(v instanceof JSONObject)||p.nextClean()!=0)throw new JSONException("Expected one setup object.");
  JSONObject o=(JSONObject)v;
  if(!Integer.valueOf(1).equals(o.opt("version")))throw new JSONException("Expected a version 1 setup file.");
  boolean feed=o.has("feedOrigin")||o.has("feedToken");
  boolean codex=o.has("codexPairingOrigin")||o.has("codexPairingToken")||o.has("codexStatusToken");
  if(!feed&&!codex)throw new JSONException("Setup file contains no connections.");
  String origin=feed?Endpoint.origin(Tasks.field(o,"feedOrigin",180,true)):"";
  String secret=feed?Endpoint.credential(o.opt("feedToken")):"";
  String bridge=codex?Endpoint.origin(Tasks.field(o,"codexPairingOrigin",128,true)):"";
  String pair=codex?Endpoint.credential(o.opt("codexPairingToken")):"";
  String read=codex?Endpoint.credential(o.opt("codexStatusToken")):"";
  if(codex&&(pair.equals(read)||(feed&&(secret.equals(pair)||secret.equals(read)))))throw new JSONException("Use a different token for each connection scope.");
  return new ConnectionSetup(origin,secret,bridge,pair,read);
 }
 boolean hasFeed(){return !feedOrigin.isEmpty();}
 boolean hasCodex(){return !codexOrigin.isEmpty();}
 String description(){
  StringBuilder d=new StringBuilder("Only continue if you trust these addresses. The app sends each token only to its listed server over HTTPS.");
  if(hasFeed())d.append("\n\nServer feed: ").append(feedOrigin);
  if(hasCodex())d.append("\n\nCodex bridge: ").append(codexOrigin);
  return d.toString();
 }
 JSONObject codex()throws JSONException{
  if(!hasCodex())return new JSONObject();
  return new JSONObject().put("codexPairingOrigin",codexOrigin).put("codexPairingToken",codexPairingToken).put("codexStatusToken",codexStatusToken);
 }
}
