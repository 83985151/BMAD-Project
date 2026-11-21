package cn.edu.club.security;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;
/** Session对象锁覆盖认证读取、CSRF及整个响应；changeSessionId不改变锁对象。 */
public final class SessionCoordinationFilter extends OncePerRequestFilter {
 private static final org.slf4j.Logger DIAGNOSTIC=org.slf4j.LoggerFactory.getLogger(SessionCoordinationFilter.class);
 @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)throws ServletException,IOException {
  HttpSession session=request.getSession(false);
  if(session==null && (request.getServletPath().equals("/api/auth/login") || request.getServletPath().equals("/api/auth/csrf")))session=request.getSession(true);
  if(session==null){if(request.getServletPath().equals("/api/auth/recover")){conflict(response);return;}chain.doFilter(request,response);return;}
  synchronized(session){
   if (!isCurrent(request, session)) { conflict(response); return; }
   final HttpSession captured = session;
   final HttpSession controlled = controlled(captured);
   HttpServletRequest guarded = new HttpServletRequestWrapper(request) {
    @Override public HttpSession getSession(boolean create) {
     if (!isCurrent(request, captured)) { if (!create) return null; throw new SessionChangedException(); }
     return controlled;
    }
    @Override public HttpSession getSession() { return getSession(true); }
    @Override public String changeSessionId() {
     if (!isCurrent(request, captured)) throw new SessionChangedException();
     try { return super.changeSessionId(); } catch (IllegalStateException failure) { if (!valid(captured)) throw uncertain("changeSessionId", failure); throw failure; }
    }
   };
   try {
   if(request.getServletPath().equals("/api/auth/recover")) {
    Object saved=controlled.getAttribute( org.springframework.security.web.context.HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY);
    var authentication=saved instanceof org.springframework.security.core.context.SecurityContext context ? context.getAuthentication() : null;
    String target=request.getHeader("X-Expected-Auth-Context");
    if(!(authentication instanceof LoginAuthentication login && login.authContext().equals(target)) && !(authentication == null && target != null && target.equals(controlled.getAttribute("RECOVERED_AUTH_CONTEXT")))) {
     response.setStatus(409);response.setContentType("application/json");response.getWriter().write("{\"code\":\"AUTH_CONTEXT_CHANGED\"}");return;
    }
   }
   chain.doFilter(guarded,response);
   } catch (SessionChangedException e) { conflict(response); }
     catch (ServletException e) {
      Throwable cause=e.getCause();
      while(cause!=null && !(cause instanceof SessionChangedException))cause=cause.getCause();
      if(cause instanceof SessionChangedException)conflict(response);else throw e;
     }

  }
 }
 private static HttpSession controlled(HttpSession captured) {
  return (HttpSession) java.lang.reflect.Proxy.newProxyInstance(HttpSession.class.getClassLoader(), new Class<?>[]{HttpSession.class}, (proxy, method, arguments) -> {
   if(method.getDeclaringClass()==Object.class) return switch(method.getName()){case "equals" -> proxy == arguments[0];case "hashCode" -> System.identityHashCode(proxy);default -> "ControlledHttpSession";};
   try { return method.invoke(captured, arguments); }
   catch (java.lang.reflect.InvocationTargetException invocation) {
    Throwable failure = invocation.getCause();
    if (failure instanceof IllegalStateException && !valid(captured)) throw uncertain(method.getName(), failure);
    throw failure;
   }
  });
 }
 private static SessionChangedException uncertain(String operation, Throwable cause) {
  // Never log cause messages, stack arguments, Session IDs, headers or authentication values.
  DIAGNOSTIC.warn("Session access interrupted; operation={}; causeType={}; originUncertain=true", operation, cause.getClass().getName());
  return new SessionChangedException(cause);
 }
 private static boolean valid(HttpSession captured) { try { captured.getCreationTime(); return true; } catch (IllegalStateException invalid) { return false; } }
 private static boolean isCurrent(HttpServletRequest request, HttpSession captured) {
  try { captured.getCreationTime(); return request.getSession(false) == captured; }
  catch (IllegalStateException invalid) { return false; }
 }
 private static void conflict(HttpServletResponse response) throws IOException {
  if (response.isCommitted()) throw new IOException("Session changed after response committed; recovery unconfirmed");
  response.resetBuffer(); response.setStatus(409); response.setContentType("application/json");
  response.getWriter().write("{\"code\":\"SESSION_CHANGED\"}");
 }
 private static final class SessionChangedException extends IllegalStateException { private static final long serialVersionUID=1L; SessionChangedException() { super("Session association changed"); } SessionChangedException(Throwable cause) { super("Session invalid at recheck; original cause origin uncertain", cause); } }
}
