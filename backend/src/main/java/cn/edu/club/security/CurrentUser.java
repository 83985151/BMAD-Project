package cn.edu.club.security;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;

public record CurrentUser(
        @JsonSerialize(using = ToStringSerializer.class) long userId,
        String username,
        UserRole role,
        AccountStatus accountStatus) {
    static CurrentUser from(AuthenticatedUser principal) {
        return new CurrentUser(principal.userId(), principal.getUsername(),
                principal.role(), principal.accountStatus());
    }
}
