package android.util;

/** Host equivalent of the two API 8 Base64 calls used by the content core. */
public final class Base64 {
    public static final int DEFAULT = 0;
    public static final int NO_WRAP = 2;
    public static byte[] decode(String value, int flags) { return java.util.Base64.getDecoder().decode(value); }
    public static String encodeToString(byte[] value, int flags) { return java.util.Base64.getEncoder().encodeToString(value); }
}
