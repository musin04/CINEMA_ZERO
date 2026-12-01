package es.cinemazero;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import android.util.Log;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Session secrets use authenticated encryption backed by Android Keystore.
 * Ordinary UI state remains in the existing preferences. Never fall back to
 * plaintext writes; process recovery uses the same installation-local key.
 */
final class SessionVault implements SharedPreferences {
    private static final String ALIAS="cinema.session.aes.v1", PREFIX="gcm1:";
    private static final Set<String> SENSITIVE=new HashSet<>(Arrays.asList(
        "token","pin","ownerSecret","resumeToken","resumePin","resumeOwnerSecret",
        "remoteWatchUrl","remotePin","remoteResume","resumePath"));
    private static final Object LOCK=new Object();
    private final SharedPreferences raw;
    private SessionVault(SharedPreferences raw){this.raw=raw;}
    static SharedPreferences preferences(Context context){
        return new SessionVault(context.getSharedPreferences("session",Context.MODE_PRIVATE));
    }
    private static SecretKey key(boolean create) throws Exception {
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");store.load(null);
        java.security.Key existing=store.getKey(ALIAS,null);
        if(existing instanceof SecretKey)return (SecretKey)existing;
        if(!create)throw new java.security.GeneralSecurityException("Session key unavailable");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
            KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }
    private static byte[] aad(String name){return ("cinema.session.v1:"+name).getBytes(StandardCharsets.UTF_8);}
    private static String seal(String name,String value){
        synchronized(LOCK){
            try{
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE,key(true));cipher.updateAAD(aad(name));
                byte[] iv=cipher.getIV(), encrypted=cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
                if(iv.length!=12)throw new java.security.GeneralSecurityException("Unexpected IV size");
                byte[] payload=new byte[iv.length+encrypted.length];
                System.arraycopy(iv,0,payload,0,iv.length);
                System.arraycopy(encrypted,0,payload,iv.length,encrypted.length);
                return PREFIX+Base64.encodeToString(payload,Base64.NO_WRAP);
            }catch(Exception e){throw new IllegalStateException("No se pudo proteger la sesión",e);}
        }
    }
    private static String unseal(String name,String value)throws Exception{
        byte[] payload=Base64.decode(value.substring(PREFIX.length()),Base64.NO_WRAP);
        if(payload.length<28)throw new java.security.GeneralSecurityException("Invalid ciphertext");
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,payload,0,12));
        cipher.updateAAD(aad(name));
        return new String(cipher.doFinal(payload,12,payload.length-12),StandardCharsets.UTF_8);
    }
    @Override public String getString(String name,String fallback){
        if(!SENSITIVE.contains(name))return raw.getString(name,fallback);
        synchronized(LOCK){
            try{
                String value=raw.getString(name,null);
                if(value==null)return fallback;
                if(value.isEmpty()){raw.edit().remove(name).commit();return fallback;}
                if(value.startsWith(PREFIX))return unseal(name,value);
                // Upgrade an existing installation without discarding its room.
                // Commit the encrypted replacement before returning plaintext.
                if(!raw.edit().putString(name,seal(name,value)).commit())
                    throw new IllegalStateException("Migration could not be committed");
                return value;
            }catch(Exception failure){
                if(!raw.edit().remove(name).commit())
                    CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.STORAGE_FAILURE);
                Log.w("CinemaSession","Session credential unavailable; fresh authentication required");
                return fallback;
            }
        }
    }
    /** Remove all legacy sensitive values at first use, even if a particular
     * credential is not read again (for example an expired remote invitation).
     */
    static void migrate(Context context){
        SharedPreferences session=preferences(context);
        for(String name:SENSITIVE)session.getString(name,null);
    }
    @Override public Map<String,?> getAll(){
        Map<String,Object> copy=new HashMap<>();
        for(Map.Entry<String,?> entry:raw.getAll().entrySet()){
            String name=entry.getKey();
            if(SENSITIVE.contains(name)){String value=getString(name,null);if(value!=null)copy.put(name,value);}
            else copy.put(name,entry.getValue());
        }
        return copy;
    }
    @Override public Set<String> getStringSet(String k,Set<String> d){return raw.getStringSet(k,d);}
    @Override public int getInt(String k,int d){return raw.getInt(k,d);}
    @Override public long getLong(String k,long d){return raw.getLong(k,d);}
    @Override public float getFloat(String k,float d){return raw.getFloat(k,d);}
    @Override public boolean getBoolean(String k,boolean d){return raw.getBoolean(k,d);}
    @Override public boolean contains(String k){return raw.contains(k);}
    @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){raw.registerOnSharedPreferenceChangeListener(l);}
    @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l){raw.unregisterOnSharedPreferenceChangeListener(l);}
    @Override public Editor edit(){return new VaultEditor(raw.edit());}
    private static final class VaultEditor implements Editor {
        private final Editor raw;
        VaultEditor(Editor raw){this.raw=raw;}
        private void requireOrdinary(String name){if(SENSITIVE.contains(name))throw new IllegalArgumentException("Sensitive session fields require encrypted strings");}
        @Override public Editor putString(String k,String v){
            if(SENSITIVE.contains(k)){
                if(v==null||v.isEmpty())raw.remove(k);else raw.putString(k,seal(k,v));
            }else raw.putString(k,v);
            return this;
        }
        @Override public Editor putStringSet(String k,Set<String> v){requireOrdinary(k);raw.putStringSet(k,v);return this;}
        @Override public Editor putInt(String k,int v){requireOrdinary(k);raw.putInt(k,v);return this;}
        @Override public Editor putLong(String k,long v){requireOrdinary(k);raw.putLong(k,v);return this;}
        @Override public Editor putFloat(String k,float v){requireOrdinary(k);raw.putFloat(k,v);return this;}
        @Override public Editor putBoolean(String k,boolean v){requireOrdinary(k);raw.putBoolean(k,v);return this;}
        @Override public Editor remove(String k){raw.remove(k);return this;}
        @Override public Editor clear(){raw.clear();return this;}
        @Override public boolean commit(){synchronized(LOCK){return raw.commit();}}
        @Override public void apply(){synchronized(LOCK){raw.apply();}}
    }
}
