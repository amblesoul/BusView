import com.infobus.live.logic.B64;
import com.infobus.live.logic.Crypto;
import com.infobus.live.logic.Pairing;
import java.security.Key;
import java.security.KeyPair;
import java.security.PrivateKey;
import java.security.PublicKey;
import javax.crypto.AEADBadTagException;
import javax.crypto.SecretKey;

public final class CryptoTest {
    public static void main(String[] a) throws Exception {
        // base64url round trips
        T.eq(new String(B64.urlDec(B64.urlEnc(new byte[0]))), "", "empty round trip");
        T.eq(B64.urlEnc(new byte[]{1, 2, 3}), "AQID", "3 bytes encode without padding");
        T.check(!B64.urlEnc(new byte[]{-1, -2, -3}).contains("+") && !B64.urlEnc(new byte[]{-1, -2, -3}).contains("/"), "url-safe alphabet");
        // ECDH: both sides derive the same secret from exchanged public keys
        KeyPair alice = Crypto.ecdhKeyPair(), bob = Crypto.ecdhKeyPair();
        byte[] s1 = Crypto.ecdhSecret(alice.getPrivate(), bob.getPublic());
        byte[] s2 = Crypto.ecdhSecret(bob.getPrivate(), alice.getPublic());
        T.check(java.util.Arrays.equals(s1, s2), "ECDH secrets match on both phones");
        T.eq(s1.length, 32, "P-256 shared secret is 32 bytes");
        // friend key: same on both sides regardless of who computes it, different for a different pair
        String k1 = Pairing.friendKeyB64(s1, "aaaa", "bbbb"), k2 = Pairing.friendKeyB64(s2, "bbbb", "aaaa");
        T.eq(k1, k2, "friend key is order-independent");
        T.check(!k1.equals(Pairing.friendKeyB64(s1, "aaaa", "cccc")), "friend key differs per friendship");
        // AES-GCM round trip + tamper detection
        SecretKey key = Crypto.aesKey(B64.urlDec(k1));
        String ct = Crypto.gcmEncrypt(key, Pairing.payloadJson(53.2842, 69.3783, 12f, 1700000000000L).getBytes("UTF-8"));
        byte[] pt = Crypto.gcmDecrypt(key, ct);
        T.check(new String(pt, "UTF-8").contains("\"lat\":53.2842"), "decrypt recovers the payload");
        T.check(!ct.equals(Crypto.gcmEncrypt(key, pt)), "a fresh nonce per message");
        char[] tampered = ct.toCharArray(); tampered[tampered.length - 2] = tampered[tampered.length - 2] == 'A' ? 'B' : 'A';
        try { Crypto.gcmDecrypt(key, new String(tampered)); T.check(false, "tampered ciphertext must throw"); }
        catch (AEADBadTagException e) { T.check(true, "tampered ciphertext throws AEADBadTagException"); }
        // freshness
        long now = 1700000000000L;
        T.check(Crypto.fresh(now - 60000, now), "one minute old is fresh");
        T.check(!Crypto.fresh(now - 25L * 3600000L, now), "25 hours old is stale");
        T.check(!Crypto.fresh(now + 11L * 60000L, now), "11 minutes in the future is rejected");
        T.check(Crypto.fresh(now + 5L * 60000L, now), "5 minutes of clock skew is tolerated");
        T.done("CryptoTest");
    }
}
