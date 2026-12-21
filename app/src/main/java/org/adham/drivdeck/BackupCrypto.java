package org.adham.drivdeck;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Passphrase encryption for the sensitive part of a backup. PBKDF2-HMAC-SHA256 stretches the
 * passphrase with a random salt, AES-256-GCM seals the payload and rejects a wrong passphrase
 * or any altered byte.
 */
public final class BackupCrypto {
    public static final String PREFIX = "v1";
    static final int ITERATIONS = 120_000;
    private static final int SALT_BYTES = 16;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final int TAG_BYTES = TAG_BITS / 8;
    private static final int KEY_BITS = 256;
    private static final SecureRandom RANDOM = new SecureRandom();

    public static final class DecryptException extends Exception {
        DecryptException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private BackupCrypto() {
    }

    public static String encrypt(String plaintext, String passphrase) throws Exception {
        if (plaintext == null || passphrase == null || passphrase.isEmpty()) {
            throw new IllegalArgumentException("passphrase required");
        }
        byte[] salt = new byte[SALT_BYTES];
        byte[] iv = new byte[IV_BYTES];
        RANDOM.nextBytes(salt);
        RANDOM.nextBytes(iv);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt), new GCMParameterSpec(TAG_BITS, iv));
        byte[] sealed = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        Base64.Encoder encoder = Base64.getEncoder();
        return PREFIX + ":" + encoder.encodeToString(salt) + ":" + encoder.encodeToString(iv) + ":"
                + encoder.encodeToString(sealed);
    }

    public static String decrypt(String blob, String passphrase) throws DecryptException {
        if (blob == null || passphrase == null || passphrase.isEmpty()) {
            throw new DecryptException("missing", null);
        }
        String[] parts = blob.trim().split(":");
        if (parts.length != 4 || !PREFIX.equals(parts[0])) {
            throw new DecryptException("format", null);
        }
        try {
            Base64.Decoder decoder = Base64.getDecoder();
            byte[] salt = decoder.decode(parts[1]);
            byte[] iv = decoder.decode(parts[2]);
            byte[] sealed = decoder.decode(parts[3]);
            if (salt.length != SALT_BYTES || iv.length != IV_BYTES || sealed.length <= TAG_BYTES) {
                throw new DecryptException("shape", null);
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt),
                    new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(sealed), StandardCharsets.UTF_8);
        } catch (DecryptException keep) {
            throw keep;
        } catch (Exception failed) {
            throw new DecryptException("decrypt", failed);
        }
    }

    private static SecretKeySpec key(String passphrase, byte[] salt) throws Exception {
        PBEKeySpec spec = new PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_BITS);
        try {
            byte[] raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec).getEncoded();
            return new SecretKeySpec(raw, "AES");
        } finally {
            spec.clearPassword();
        }
    }
}
