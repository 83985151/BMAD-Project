package cn.edu.club.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.csrf.HttpSessionCsrfTokenRepository;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;

@Configuration
public class SecurityConfig {
    private final ObjectProvider<ExpiredSessionFilter> expiredSessions;
    public SecurityConfig(ObjectProvider<ExpiredSessionFilter> expiredSessions) { this.expiredSessions = expiredSessions; }
    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(authorize -> authorize
                .requestMatchers("/api/system/health", "/api/auth/csrf", "/api/auth/login", "/api/auth/recover").permitAll()
                .anyRequest().authenticated());
        http.addFilterBefore(new SessionCoordinationFilter(), org.springframework.security.web.context.SecurityContextHolderFilter.class);
        http.csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository()));
        ExpiredSessionFilter expired = expiredSessions.getIfAvailable();
        if (expired != null) http.addFilterBefore(expired, CsrfFilter.class);
        http.exceptionHandling(errors -> errors
                .authenticationEntryPoint((request, response, exception) -> {
                    response.setStatus(401);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.getWriter().write("{\"code\":\"AUTH_REQUIRED\"}");
                })
                .accessDeniedHandler((request, response, exception) -> {
                    response.setStatus(403);
                    response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                    response.getWriter().write("{\"code\":\"ACCESS_DENIED\"}");
                }));
        http.addFilterAfter(new AuthContextFilter(), org.springframework.security.web.access.intercept.AuthorizationFilter.class);
        return http.build();
}
    @Bean
    AuthenticationManager authenticationManager(AuthenticationConfiguration configuration) throws Exception {
        return configuration.getAuthenticationManager();
    }

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean
    CsrfTokenRepository csrfTokenRepository() { return new HttpSessionCsrfTokenRepository(); }

    @Bean
    SessionRegistry sessionRegistry() { return new SessionRegistryImpl(); }

    @Bean
    @ConditionalOnBean(SessionRevocationService.class)
    ServletListenerRegistrationBean<SessionRegistryCleanupListener> sessionRegistryCleanupListener(
            SessionRevocationService sessions) {
        return new ServletListenerRegistrationBean<>(new SessionRegistryCleanupListener(sessions));
    }

}
