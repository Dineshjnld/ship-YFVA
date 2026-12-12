package ai.omnidot.notes;

import android.app.Activity;
import android.os.Bundle;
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

/** Only Android callers holding the DUMP permission may enroll this installation. */
public class LinkActivity extends Activity {
    private static final String ALIAS = "omnidot-usb-link";
    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }
    static String token(Context ctx) throws Exception {
        String stored = ctx.getSharedPreferences(ALIAS,MODE_PRIVATE).getString("sealed","");
        if (stored.isEmpty()) return "";
        String[] parts = stored.split("[.]",2);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,Base64.decode(parts[0],Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(parts[1],Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        String input = getIntent().getStringExtra("link");
        if (input != null && input.matches("[a-f0-9]{64}")) {
            try {
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.ENCRYPT_MODE,key());
                String sealed=Base64.encodeToString(cipher.getIV(),Base64.NO_WRAP)+"."+
                        Base64.encodeToString(cipher.doFinal(input.getBytes(StandardCharsets.UTF_8)),Base64.NO_WRAP);
                getSharedPreferences(ALIAS,MODE_PRIVATE).edit().putString("sealed",sealed).commit();
            } catch (Exception ignored) { setResult(RESULT_CANCELED); }
        }
        getIntent().removeExtra("link");
        finishAndRemoveTask();
    }
}
