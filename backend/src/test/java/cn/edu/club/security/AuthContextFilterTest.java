package cn.edu.club.security;

import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import static org.junit.jupiter.api.Assertions.*;

class AuthContextFilterTest {
    @AfterEach void clear(){SecurityContextHolder.clearContext();}
    LoginAuthentication login(long id){var p=new AuthenticatedUser(id,"u"+id,"hash",UserRole.STUDENT,AccountStatus.ACTIVE);return new LoginAuthentication(UsernamePasswordAuthenticationToken.authenticated(p,null,p.getAuthorities()));}
    @Test void randomContextIsStablePerLoginAndChangesForSameAccount(){
        var values=new HashSet<String>();for(int i=0;i<100;i++){var auth=login(101);assertTrue(auth.authContext().matches("[A-Za-z0-9_-]{43}"));assertEquals(auth.authContext(),auth.authContext());assertTrue(values.add(auth.authContext()));assertEquals(101,((AuthenticatedUser)auth.getPrincipal()).userId());}
    }
    @Test void responseKeepsCapturedPrincipalContextWhenSharedSessionIsReplaced()throws Exception{
        var first=login(101);var second=login(102);var context=SecurityContextHolder.createEmptyContext();context.setAuthentication(first);SecurityContextHolder.setContext(context);
        var request=new MockHttpServletRequest("GET","/api/auth/me");request.setServletPath("/api/auth/me");request.getSession().setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,context);var response=new MockHttpServletResponse();
        new AuthContextFilter().doFilter(request,response,(r,s)->{var next=SecurityContextHolder.createEmptyContext();next.setAuthentication(second);request.getSession().setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,next);assertSame(first,SecurityContextHolder.getContext().getAuthentication());response.getWriter().write("101");});
        assertEquals("101",response.getContentAsString());assertEquals(first.authContext(),response.getHeader(AuthContextFilter.HEADER));assertNotEquals(second.authContext(),response.getHeader(AuthContextFilter.HEADER));assertEquals("no-store",response.getHeader("Cache-Control"));
    }
    @Test void missingOrCorruptBindingCannotProducePrivateSuccessEvenWithForgedHeader()throws Exception{
        var legacy=UsernamePasswordAuthenticationToken.authenticated(login(101).getPrincipal(),null,List.of());var corrupt=login(101);org.springframework.test.util.ReflectionTestUtils.setField(corrupt,"authContext","bad");
        for(var auth:List.of(legacy,corrupt)){SecurityContextHolder.getContext().setAuthentication(auth);var r=new MockHttpServletRequest("GET","/api/registrations/me");r.setServletPath("/api/registrations/me");r.addHeader(AuthContextFilter.HEADER,login(102).authContext());var s=new MockHttpServletResponse();new AuthContextFilter().doFilter(r,s,(request,response)->fail("不能执行私有读取"));assertEquals(401,s.getStatus());assertNull(s.getHeader(AuthContextFilter.HEADER));assertEquals("no-store",s.getHeader("Cache-Control"));}
    }
    @Test void otherRoutesAndMethodsRetainExistingBehavior()throws Exception{
        for(String path:List.of("/api/events/1/registrations/me","/api/auth/csrf","/api/student/events")){var r=new MockHttpServletRequest("GET",path);r.setServletPath(path);var s=new MockHttpServletResponse();new AuthContextFilter().doFilter(r,s,(request,response)->response.getWriter().write("untouched"));assertEquals("untouched",s.getContentAsString());assertNull(s.getHeader(AuthContextFilter.HEADER));}
    }
}
