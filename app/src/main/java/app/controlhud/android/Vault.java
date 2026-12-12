package app.controlhud.android;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONException;

final class Vault {
 private static final String NAME="control-hud-local-bearers";
 private static synchronized SecretKey key()throws Exception {
  KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
  if(store.containsAlias(NAME))return (SecretKey)store.getKey(NAME,null);
  KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  generator.init(new KeyGenParameterSpec.Builder(NAME,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
  return generator.generateKey();
 }
 static String protect(String name,String plaintext)throws JSONException {
  if(plaintext.isEmpty())return "";
  try{
   Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key());
   c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
   return Base64.encodeToString(c.getIV(),Base64.NO_WRAP)+":"+Base64.encodeToString(c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
  }catch(Exception e){throw new JSONException("Could not protect this token with Android Keystore.");}
 }
 static String get(Context ctx,String name){
  String stored=Data.prefs(ctx).getString(name,"");
  if(stored.isEmpty())return "";
  try{
   String[] pieces=stored.split(":",-1);if(pieces.length!=2)return "";
   Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
   c.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(pieces[0],Base64.NO_WRAP)));
   c.updateAAD(name.getBytes(StandardCharsets.UTF_8));
   return Endpoint.credential(new String(c.doFinal(Base64.decode(pieces[1],Base64.NO_WRAP)),StandardCharsets.UTF_8));
  }catch(Exception e){return "";}
 }
}
