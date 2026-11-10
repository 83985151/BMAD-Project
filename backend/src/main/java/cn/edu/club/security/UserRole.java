package cn.edu.club.security;

public enum UserRole {
    STUDENT, CLUB_MANAGER, ADMIN;

    public static UserRole fromDatabase(String value) {
        try { return valueOf(value); }
        catch (RuntimeException exception) { throw new IllegalArgumentException("Unknown database role"); }
    }
}
