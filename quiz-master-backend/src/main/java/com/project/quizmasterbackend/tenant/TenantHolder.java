package com.project.quizmasterbackend.tenant;

/** Request-scoped holder: set by JwtRequestFilter, cleared in its finally block. */
public final class TenantHolder {

    private static final ThreadLocal<TenantContext> CURRENT = new ThreadLocal<>();

    private TenantHolder() {
    }

    public static void set(TenantContext context) {
        CURRENT.set(context);
    }

    /** Null when the request is not authenticated by a token. */
    public static TenantContext get() {
        return CURRENT.get();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
