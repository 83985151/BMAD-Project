package cn.edu.club.security;

import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

public final class AuthenticatedUser implements UserDetails {
    private final long userId;
    private final String username;
    private final String passwordHash;
    private final UserRole role;
    private final AccountStatus accountStatus;

    public AuthenticatedUser(long userId, String username, String passwordHash,
                             UserRole role, AccountStatus accountStatus) {
        this.userId = userId;
        this.username = username;
        this.passwordHash = passwordHash;
        this.role = role;
        this.accountStatus = accountStatus;
    }

    public long userId() { return userId; }
    public UserRole role() { return role; }
    public AccountStatus accountStatus() { return accountStatus; }
    @Override public String getUsername() { return username; }
    @Override public String getPassword() { return passwordHash; }
    @Override public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }
    @Override public boolean isEnabled() { return accountStatus == AccountStatus.ACTIVE; }
}
