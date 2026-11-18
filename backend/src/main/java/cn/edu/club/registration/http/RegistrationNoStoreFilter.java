package cn.edu.club.registration.http;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** 同时覆盖到达控制器之前的认证、CSRF及媒体类型错误。 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RegistrationNoStoreFilter extends OncePerRequestFilter {
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getServletPath().matches("/api/manager/events/[^/]+/registrations(?:/export)?|/api/auth/me|/api/events/[^/]+/registrations(?:/me|/cancel)?|/api/registrations/me(?:/[^/]+)?");
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        chain.doFilter(request, response);
    }
}

