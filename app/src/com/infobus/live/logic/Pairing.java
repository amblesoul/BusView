package com.infobus.live.logic;

/** Friendship key derivation and the location payload format (pure functions). */
public final class Pairing {
    public static final String INFO = "busview-friend-v1";
    private Pairing() {}

    /** HKDF over the ECDH secret with both user ids as salt — identical on both phones regardless of order. */
    public static String friendKeyB64(byte[] ecdhSecret, String myId, String friendId) {
        String a = myId.compareTo(friendId) <= 0 ? myId : friendId, b = myId.compareTo(friendId) <= 0 ? friendId : myId;
        byte[] salt = (a + "|" + b).getBytes();
        return B64.urlEnc(Crypto.hkdf(ecdhSecret, salt, INFO, 32));
    }

    public static String payloadJson(double lat, double lon, float acc, long tMs) {
        return "{\"lat\":" + lat + ",\"lon\":" + lon + ",\"acc\":" + acc + ",\"t\":" + tMs + "}";
    }
}
