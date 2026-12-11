package dev.toolstack.cart;

/** Stands in for SecurityContextHolder: the logged-in user lives in hidden per-request context. */
public final class CurrentUser {
    private static final ThreadLocal<String> USER = new ThreadLocal<>();

    private CurrentUser() {}

    public static void set(String user) { USER.set(user); }

    public static String get() { return USER.get(); }
}
