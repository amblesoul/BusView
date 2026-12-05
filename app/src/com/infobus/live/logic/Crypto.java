package com.infobus.live.logic;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Pairing crypto on platform primitives only: ECDH P-256, HKDF-SHA256, AES-256-GCM. Works on Android 5+ and the JVM. */
public final class Crypto {
    private static final SecureRandom RND = new SecureRandom();
    private Crypto() {}

    public static KeyPair ecdhKeyPair() {
        try {
            KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
            g.initialize(new ECGenParameterSpec("secp256r1"), RND);
            return g.generateKeyPair();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public static byte[] ecdhSecret(PrivateKey mine, PublicKey theirs) {
        try {
            KeyAgreement ka = KeyAgreement.getInstance("ECDH");
            ka.init(mine);
            ka.doPhase(theirs, true);
            return ka.generateSecret();
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    /** HKDF-SHA256 (RFC 5869): expand only when salt/info are given, extract-then-expand otherwise. */
    public static byte[] hkdf(byte[] ikm, byte[] salt, String info, int len) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            if (salt == null) salt = new byte[32];
            mac.init(new SecretKeySpec(salt, "HmacSHA256"));
            byte[] prk = mac.doFinal(ikm);
            mac.init(new SecretKeySpec(prk, "HmacSHA256"));
            byte[] t = new byte[0], out = new byte[len];
            int pos = 0;
            for (int i = 1; pos < len; i++) {
                mac.update(t);
                if (info != null) mac.update(info.getBytes("UTF-8"));
                mac.update((byte) i);
                t = mac.doFinal();
                System.arraycopy(t, 0, out, pos, Math.min(t.length, len - pos));
                pos += t.length;
            }
            return out;
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public static SecretKey aesKey(byte[] raw32) { return new SecretKeySpec(raw32, "AES"); }

    /** Random 96-bit nonce; output is base64url(iv) + ":" + base64url(ciphertext||tag). */
    public static String gcmEncrypt(SecretKey key, byte[] plaintext) {
        try {
            byte[] iv = new byte[12];
            RND.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            return B64.urlEnc(iv) + ":" + B64.urlEnc(c.doFinal(plaintext));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public static byte[] gcmDecrypt(SecretKey key, String packed) throws Exception {
        int colon = packed.indexOf(':');
        if (colon <= 0) throw new IllegalArgumentException("bad ciphertext");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, B64.urlDec(packed.substring(0, colon))));
        return c.doFinal(B64.urlDec(packed.substring(colon + 1)));
    }

    /** A location time is shown as current only if it is within +10 min / −24 h of now. */
    public static boolean fresh(long tMs, long nowMs) {
        long age = nowMs - tMs;
        return age <= 24L * 3600000L && age >= -10L * 60000L;
    }

    public static String pubB64(PublicKey pk) { return B64.urlEnc(pk.getEncoded()); }
    public static PublicKey pubFromB64(String b64) {
        try { return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(B64.urlDec(b64))); }
        catch (Exception e) { throw new IllegalArgumentException(e); }
    }
    public static String privB64(PrivateKey pk) { return B64.urlEnc(pk.getEncoded()); }
    public static PrivateKey privFromB64(String b64) {
        try { return KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(B64.urlDec(b64))); }
        catch (Exception e) { throw new IllegalArgumentException(e); }
    }
    public static byte[] randomBytes(int n) { byte[] b = new byte[n]; RND.nextBytes(b); return b; }
}
