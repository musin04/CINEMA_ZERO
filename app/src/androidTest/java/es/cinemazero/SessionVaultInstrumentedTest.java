package es.cinemazero;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real Android Keystore and real SharedPreferences, never a simulated cipher. */
@RunWith(AndroidJUnit4.class)
public final class SessionVaultInstrumentedTest {
    private Context context;
    private SharedPreferences raw,vault;
    @Before public void setup(){
        context=ApplicationProvider.getApplicationContext();
        raw=context.getSharedPreferences("session",Context.MODE_PRIVATE);
        assertTrue(raw.edit().clear().commit());
        vault=SessionVault.preferences(context);
    }
    @After public void cleanup(){raw.edit().clear().commit();}
    @Test public void secretsAreEncryptedAndRecoverySurvivesNewWrapper(){
        String token=java.util.UUID.randomUUID().toString().replace("-","")+String.format(java.util.Locale.ROOT,"%08x",new java.security.SecureRandom().nextInt());
        String pin="123456",owner="synthetic-owner-credential";
        assertTrue(vault.edit().putString("resumeToken",token).putString("resumePin",pin)
            .putString("resumeOwnerSecret",owner).putBoolean("resumeRoom",true).commit());
        assertTrue(raw.getString("resumeToken","").startsWith("gcm1:"));
        assertTrue(raw.getString("resumePin","").startsWith("gcm1:"));
        assertTrue(raw.getString("resumeOwnerSecret","").startsWith("gcm1:"));
        assertNotEquals(token,raw.getString("resumeToken",""));
        assertNotEquals(pin,raw.getString("resumePin",""));
        assertNotEquals(owner,raw.getString("resumeOwnerSecret",""));
        SharedPreferences recovered=SessionVault.preferences(context);
        assertEquals(token,recovered.getString("resumeToken",""));
        assertEquals(pin,recovered.getString("resumePin",""));
        assertEquals(owner,recovered.getString("resumeOwnerSecret",""));
        assertTrue(recovered.getBoolean("resumeRoom",false));
        assertTrue(recovered.edit().putBoolean("resumeRoom",false).remove("resumeToken")
            .remove("resumePin").remove("resumeOwnerSecret").commit());
        assertFalse(raw.contains("resumeToken"));assertFalse(raw.contains("resumePin"));assertFalse(raw.contains("resumeOwnerSecret"));
    }
    @Test public void migrationTamperAndFieldSubstitutionFailClosed(){
        assertTrue(raw.edit().putString("pin","000012").putString("ownerSecret","synthetic-legacy").commit());
        SessionVault.migrate(context);
        assertEquals("000012",vault.getString("pin",""));
        assertNotEquals("000012",raw.getString("pin",""));
        String cipher=raw.getString("pin","");
        assertTrue(raw.edit().putString("resumePin",cipher).commit());
        assertEquals("unavailable",vault.getString("resumePin","unavailable"));
        assertFalse(raw.contains("resumePin"));
        assertTrue(raw.edit().putString("pin","gcm1:broken").commit());
        assertEquals("unavailable",vault.getString("pin","unavailable"));
        assertFalse(raw.contains("pin"));
    }
    @Test public void corruptPreferenceTypeAndSensitiveWritesFailClosed(){
        assertTrue(raw.edit().putInt("resumeToken",42).commit());
        assertEquals("unavailable",vault.getString("resumeToken","unavailable"));
        assertFalse(raw.contains("resumeToken"));
        assertTrue(raw.edit().putString("pin","000012").commit());
        try{vault.edit().putInt("pin",123456);fail("Sensitive non-string write accepted");}
        catch(IllegalArgumentException expected){}
        assertEquals("000012",vault.getString("pin",""));
        assertTrue(raw.getString("pin","").startsWith("gcm1:"));
    }
    @Test public void randomIvAndSensitiveClear(){
        assertTrue(vault.edit().putString("pin","654321").commit());
        String first=raw.getString("pin","");
        assertTrue(vault.edit().putString("pin","654321").commit());
        assertNotEquals(first,raw.getString("pin",""));
        assertTrue(vault.edit().putString("pin","").commit());
        assertFalse(raw.contains("pin"));
    }
    @Test public void remoteHostCheckpointSurvivesOnlyUnderItsOwnKey(){
        String owner=java.util.UUID.randomUUID().toString();
        assertTrue(vault.edit().putString("remoteResume",owner).commit());
        String encrypted=raw.getString("remoteResume","");
        assertTrue(encrypted.startsWith("gcm1:"));
        assertFalse(encrypted.contains(owner));
        assertEquals(owner,SessionVault.preferences(context).getString("remoteResume",""));
        assertTrue(raw.edit().putString("remotePin",encrypted).commit());
        assertEquals("",vault.getString("remotePin",""));
        assertTrue(vault.edit().remove("remoteResume").commit());
        assertFalse(raw.contains("remoteResume"));
    }
}
