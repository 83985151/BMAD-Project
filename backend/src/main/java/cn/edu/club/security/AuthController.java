package cn.edu.club.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import cn.edu.club.account.AccountRepository;
import org.springframework.beans.factory.ObjectProvider;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthenticationManager authenticationManager;
    private final SecurityContextRepository contexts = new HttpSessionSecurityContextRepository();
    private final CsrfTokenRepository csrfTokens;
    private final CurrentUserProvider currentUsers;
    private final ObjectProvider<SessionRevocationService> sessions;
    private final AccountRepository accounts;

    public AuthController(AuthenticationManager authenticationManager, CsrfTokenRepository csrfTokens,
                          CurrentUserProvider currentUsers, ObjectProvider<SessionRevocationService> sessions, AccountRepository accounts) {
        this.authenticationManager = authenticationManager;
        this.csrfTokens = csrfTokens;
        this.currentUsers = currentUsers;
        this.sessions = sessions;
        this.accounts = accounts;
}
    @GetMapping("/csrf")
    public CsrfResponse csrf(CsrfToken token) { return new CsrfResponse(token.getToken()); }

    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request,
                                   HttpServletRequest httpRequest, HttpServletResponse httpResponse) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(request.username(), request.password()));
        } catch (InternalAuthenticationServiceException ex) {
            SecurityContextHolder.clearContext();
            throw ex;
        } catch (AuthenticationException ex) {
            SecurityContextHolder.clearContext();
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse("INVALID_CREDENTIALS"));
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        authentication = new LoginAuthentication(authentication);
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        HttpSession session=httpRequest.getSession(true);
        String previousSessionId = session.getId();
        httpRequest.changeSessionId();
        csrfTokens.saveToken(null, httpRequest, httpResponse);
        contexts.saveContext(context, httpRequest, httpResponse);
        AuthenticatedUser user=(AuthenticatedUser) authentication.getPrincipal();
        var sessionService = sessions.getIfAvailable();
        if (sessionService != null) {
            String currentSessionId = httpRequest.getSession(false).getId();
            if (!previousSessionId.equals(currentSessionId)) sessionService.remove(previousSessionId);
            sessionService.register(currentSessionId, user);
        }
        try {
            if (sessionService != null && !accounts.isActive(user.userId())) {
                cleanupFailedLogin(httpRequest, httpResponse, sessionService);
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(new ErrorResponse("INVALID_CREDENTIALS"));
            }
        } catch (RuntimeException ex) {
            cleanupFailedLogin(httpRequest, httpResponse, sessionService);
            throw ex;
        }
        return ResponseEntity.ok().header(AuthContextFilter.HEADER, ((LoginAuthentication) authentication).authContext()).body(currentUsers.requireCurrentUser());
}

    private void cleanupFailedLogin(HttpServletRequest request, HttpServletResponse response,
                                    SessionRevocationService sessionService) {
        SecurityContextHolder.clearContext();
        csrfTokens.saveToken(null, request, response);
        HttpSession session = request.getSession(false);
        if (session != null) {
            sessionService.remove(session.getId());
            session.invalidate();
        }
    }
    @GetMapping("/me")
    public CurrentUser me() { return currentUsers.requireCurrentUser(); }

    @PostMapping("/recover")
    public ResponseEntity<?> recover(HttpServletRequest request, HttpServletResponse response,
      @org.springframework.web.bind.annotation.RequestHeader("X-Expected-Auth-Context") String expected) {
        HttpSession session=request.getSession(false);
        if(session==null) return ResponseEntity.status(409).body(new ErrorResponse("AUTH_CONTEXT_UNCONFIRMED"));
        var saved=session.getAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        var authentication=saved instanceof SecurityContext context ? context.getAuthentication() : null;
        if(authentication == null && expected.equals(session.getAttribute("RECOVERED_AUTH_CONTEXT"))) return ResponseEntity.noContent().build();
        if(!(authentication instanceof LoginAuthentication login) || !login.authContext().equals(expected))
            return ResponseEntity.status(409).body(new ErrorResponse("AUTH_CONTEXT_CHANGED"));
        var service=sessions.getIfAvailable();
        if(service!=null) service.remove(session.getId());
        SecurityContextHolder.clearContext();
        session.setAttribute("RECOVERED_AUTH_CONTEXT", expected);
        session.removeAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
        csrfTokens.saveToken(null, request, response);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        SecurityContextHolder.clearContext();
        csrfTokens.saveToken(null, request, null);
        HttpSession session = request.getSession(false);
        if (session != null) { var sessionService=sessions.getIfAvailable(); if (sessionService != null) sessionService.remove(session.getId()); session.invalidate(); }
        return ResponseEntity.noContent().build();
    }

    public record LoginRequest(@NotBlank String username, @NotBlank String password) {}
    public record CsrfResponse(String token) {}
    public record ErrorResponse(String code) {}
}
