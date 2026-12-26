package com.tryouraitools.admtprivacy;

import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.credentialStore.Credentials;
import com.intellij.ide.passwordSafe.PasswordSafe;

public final class AdmtKeyStore {

    private static final CredentialAttributes ATTR =
            new CredentialAttributes("com.tryouraitools.admtprivacy.ProApiKey", "pro_api_key");

    private AdmtKeyStore() {}

    public static void saveKey(String key) {
        if (key == null || key.isBlank()) {
            PasswordSafe.getInstance().set(ATTR, null);
        } else {
            PasswordSafe.getInstance().set(ATTR, new Credentials("pro_api_key", key.trim()));
        }
    }

    public static String loadKey() {
        return PasswordSafe.getInstance().getPassword(ATTR);
    }
}
