package com.example.multitenantaop.tenancy;

public final class TenantSelection {
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private TenantSelection() {}

    public static void set(String tenantId) { CURRENT.set(tenantId); }
    public static String get() { return CURRENT.get(); }
    public static void clear() { CURRENT.remove(); }
}
