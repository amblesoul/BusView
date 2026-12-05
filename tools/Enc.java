import java.io.*;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Password-encrypts/decrypts a file (AES-256-GCM, PBKDF2 key). Usage: enc <in> <out> <pass> | dec <in> <out> <pass> */
public final class Enc {
    public static void main(String[] a) throws Exception {
        byte[] in = read(new File(a[1]));
        boolean enc = a[0].equals("enc");
        byte[] salt = enc ? rnd(16) : copy(in, 0, 16);
        byte[] iv = enc ? rnd(12) : copy(in, 16, 12);
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
        SecretKey raw = f.generateSecret(new PBEKeySpec(a[3].toCharArray(), salt, 120000, 256));
        SecretKeySpec key = new SecretKeySpec(raw.getEncoded(), "AES");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(enc ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] body = enc ? in : copy(in, 28, in.length - 28);
        byte[] out = c.doFinal(body);
        try (FileOutputStream o = new FileOutputStream(a[2])) { if (enc) { o.write(salt); o.write(iv); } o.write(out); }
    }
    static byte[] read(File f) throws IOException { ByteArrayOutputStream b = new ByteArrayOutputStream(); try (FileInputStream i = new FileInputStream(f)) { byte[] buf = new byte[8192]; int n; while ((n = i.read(buf)) > 0) b.write(buf, 0, n); } return b.toByteArray(); }
    static byte[] rnd(int n) { byte[] b = new byte[n]; new SecureRandom().nextBytes(b); return b; }
    static byte[] copy(byte[] s, int off, int len) { byte[] b = new byte[len]; System.arraycopy(s, off, b, 0, len); return b; }
}
