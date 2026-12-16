package dev.local.hongguotv;

public final class RuntimeRouteCheck {
    public static void main(String[] args) {
        for (int sdk = 19; sdk <= 37; sdk++) {
            String expected = sdk <= 22 ? "dev.local.hongguotv.legacy.MainActivity" : "dev.local.hongguotv.ModernActivity";
            if (!expected.equals(RuntimeRoute.home(sdk))) throw new AssertionError("Unexpected launcher on " + sdk);
        }
        System.out.println("PASS API 19-22 native home, 23-37 modern home (routing logic only)");
    }
}
