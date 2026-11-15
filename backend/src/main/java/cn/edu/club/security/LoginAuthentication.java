package cn.edu.club.security;

import java.security.SecureRandom;
import java.util.Base64;
import org.springframework.security.core.Authentication;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;

/** 一次成功登录的认证对象；标记仅用于响应归属，不接受其作为凭据。 */
public final class LoginAuthentication extends UsernamePasswordAuthenticationToken {
    private static final long serialVersionUID = 1L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final String authContext;

    public LoginAuthentication(Authentication authenticated) {
        super(authenticated.getPrincipal(), authenticated.getCredentials(), authenticated.getAuthorities());
        if (!authenticated.isAuthenticated() || !(authenticated.getPrincipal() instanceof AuthenticatedUser))
            throw new IllegalArgumentException("需要可信的数据库认证结果");
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        authContext = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        setDetails(authenticated.getDetails());
    }
    public String authContext() { return authContext; }
}
