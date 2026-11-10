package cn.edu.club.security;

public enum AccountStatus {
    ACTIVE, DISABLED;

    public static AccountStatus fromDatabase(String value) {
        try { return valueOf(value); }
        catch (RuntimeException exception) { throw new IllegalArgumentException("Unknown account status"); }
    }
}
