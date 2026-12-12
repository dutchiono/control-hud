package app.controlhud.android;

import java.net.IDN;
import java.net.URI;
import java.util.Locale;
import org.json.JSONException;

final class Endpoint {
 static String origin(String raw)throws JSONException{
  try{
   URI u=new URI(raw.trim());String host=u.getHost();
   if(!"https".equals(u.getScheme())||host==null||u.getRawUserInfo()!=null||u.getRawQuery()!=null||u.getRawFragment()!=null||
    (!"".equals(u.getRawPath())&&!"/".equals(u.getRawPath()))||u.getPort()==0||u.getPort()>65535)
    throw new IllegalArgumentException();
   String lower=host.toLowerCase(Locale.ROOT);
   if(!lower.matches("(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"))
    throw new IllegalArgumentException();
   String approved="https://"+IDN.toASCII(lower)+(u.getPort()<0?"":":"+u.getPort());
   if(!approved.equalsIgnoreCase(raw.trim().replaceFirst("/$","")))throw new IllegalArgumentException();
   return approved;
  }catch(Exception e){throw new JSONException("Use a complete HTTPS origin, such as https://hud.example.org, without a path, query, or credentials.");}
 }
 static String credential(Object value)throws JSONException{
  if(!(value instanceof String)||!((String)value).matches("[0-9a-f]{64}"))throw new JSONException("Expected a 64-character lowercase hexadecimal setup token.");
  return (String)value;
 }
}
