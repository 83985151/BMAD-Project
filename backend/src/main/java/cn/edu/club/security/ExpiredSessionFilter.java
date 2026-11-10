package cn.edu.club.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ExpiredSessionFilter extends OncePerRequestFilter {
    private final ObjectProvider<SessionRevocationService> sessions;
    public ExpiredSessionFilter(ObjectProvider<SessionRevocationService> sessions) { this.sessions = sessions; }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        var session = request.getSession(false);
        var service=sessions.getIfAvailable();
        if (service != null && session != null && service.isExpired(session.getId())) {
            service.remove(session.getId()); session.invalidate();
            response.setStatus(401); response.setContentType(MediaType.APPLICATION_JSON_VALUE); response.getWriter().write("{\"code\":\"AUTH_REQUIRED\"}"); return;
        }
        chain.doFilter(request, response);
    }
}
