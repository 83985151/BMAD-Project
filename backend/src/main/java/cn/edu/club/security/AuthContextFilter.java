package cn.edu.club.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** 仅注册于Security链，在加载及校验Session之后，捕获实际Authentication的不可变标记。 */
public final class AuthContextFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Auth-Context";
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !("GET".equals(request.getMethod()) && request.getServletPath().matches(
                "/api/admin/events/[1-9][0-9]*/registrations|/api/manager/events/[^/]+/registrations(?:/export)?|/api/auth/me|/api/registrations/me(?:/[^/]+)?"))
                && !("POST".equals(request.getMethod()) && request.getServletPath().matches(
                "/api/admin/events/[1-9][0-9]*/registrations/[1-9][0-9]*/remediations|/api/events/[^/]+/registrations/cancel"));
    }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
            FilterChain chain) throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof LoginAuthentication login) || !login.isAuthenticated()
                || !(login.getPrincipal() instanceof AuthenticatedUser)
                || login.authContext() == null || !login.authContext().matches("[A-Za-z0-9_-]{43}")) {
            // 旧Session或不能绑定的认证只在本机制覆盖的读取上拒绝，不伪造新上下文。
            response.setStatus(401);
            response.setContentType("application/json");
            response.getWriter().write("{\"code\":\"AUTH_REQUIRED\"}");
            return;
        }
        final String captured = login.authContext();
        // 此后只使用本请求捕获值；不读取HttpSession中的当前SecurityContext或新登录值。
        response.setHeader(HEADER, captured);
        chain.doFilter(request, response);
    }
}

