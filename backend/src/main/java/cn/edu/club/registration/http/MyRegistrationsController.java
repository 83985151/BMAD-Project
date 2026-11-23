package cn.edu.club.registration.http;

import cn.edu.club.registration.application.MyRegistrationsService;
import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.ResourceNotFoundException;
import cn.edu.club.security.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Set;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/registrations/me")
public class MyRegistrationsController {
    private final AccessAuthorizer access;
    private final MyRegistrationsService service;
    public MyRegistrationsController(AccessAuthorizer access,MyRegistrationsService service) { this.access=access;this.service=service; }
    public record Reply(String code,Object data) {}
    public static class InvalidQuery extends RuntimeException {}
    @GetMapping(produces="application/json")
    public Reply list(HttpServletRequest request) throws IOException {
        var user=access.requireRole(UserRole.STUDENT);
        parameters(request,Set.of("page","size","participationState"));
        int page=number(request,"page",0,Integer.MAX_VALUE), size=number(request,"size",20,50);
        offset(page,size);
        String state=request.getParameter("participationState");
        if(state!=null&&!Set.of("EFFECTIVE","WAITLISTED","PROMOTED","CANCELLED","EVENT_INVALIDATED","ADMIN_CANCELLED").contains(state))throw new InvalidQuery();
        return new Reply("REGISTRATION_LIST",service.list(user.userId(),page,size,state));
    }
    @GetMapping(value="/{registrationId}",produces="application/json")
    public Reply detail(@PathVariable("registrationId") String value,HttpServletRequest request) throws IOException {
        var user=access.requireRole(UserRole.STUDENT);
        long id;
        try { if(!value.matches("[1-9][0-9]*"))throw new NumberFormatException();id=Long.parseLong(value); }
        catch(NumberFormatException ex) { throw new ResourceNotFoundException(); }
        parameters(request,Set.of("historyPage","historySize"));
        int page=number(request,"historyPage",0,Integer.MAX_VALUE),size=number(request,"historySize",20,50);
        offset(page,size);
        return new Reply("REGISTRATION_DETAIL",service.detail(user.userId(),id,page,size));
    }
    private static void parameters(HttpServletRequest r,Set<String> allowed) throws IOException {
        if(r.getInputStream().read()!=-1)throw new InvalidQuery();
        for(var e:r.getParameterMap().entrySet()) if(!allowed.contains(e.getKey())||e.getValue().length!=1)throw new InvalidQuery();
    }
    private static int number(HttpServletRequest r,String key,int fallback,int max) {
        String value=r.getParameter(key);if(value==null)return fallback;
        try { if(!value.matches("0|[1-9][0-9]*"))throw new NumberFormatException();int n=Integer.parseInt(value);
            if(n>max||(key.endsWith("ize")&&n==0))throw new NumberFormatException();return n;
        } catch(NumberFormatException ex) { throw new InvalidQuery(); }
    }
    private static void offset(int page,int size) { try {Math.multiplyExact(page,size);}catch(ArithmeticException ex){throw new InvalidQuery();} }
}
