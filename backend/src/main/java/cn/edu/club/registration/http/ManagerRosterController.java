package cn.edu.club.registration.http;

import cn.edu.club.registration.application.ManagerRosterService;
import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.UserRole;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Set;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/manager/events/{eventId}/registrations")
public class ManagerRosterController {
    private final ManagerRosterService service;
    private final AccessAuthorizer access;
    public ManagerRosterController(ManagerRosterService service,AccessAuthorizer access){this.service=service;this.access=access;}
    public record Reply(String code,Object data) {}
    public static class InvalidQuery extends RuntimeException {}
    @GetMapping(produces="application/json")
    public Reply read(@PathVariable("eventId") String value,HttpServletRequest request) throws IOException {
        access.requireRole(UserRole.CLUB_MANAGER);
        long id;try {if(!value.matches("[1-9][0-9]*"))throw new NumberFormatException();id=Long.parseLong(value);}catch(NumberFormatException e){throw new InvalidQuery();}
        if(request.getInputStream().read()!=-1)throw new InvalidQuery();
        for(var entry:request.getParameterMap().entrySet())if(!Set.of("view","page","size").contains(entry.getKey())||entry.getValue().length!=1)throw new InvalidQuery();
        String view=request.getParameter("view");if(view==null)view="EFFECTIVE";
        if(!Set.of("EFFECTIVE","WAITLISTED","HISTORY").contains(view))throw new InvalidQuery();
        int page=number(request,"page",0,Integer.MAX_VALUE),size=number(request,"size",20,100);
        try{Math.multiplyExact(page,size);}catch(ArithmeticException e){throw new InvalidQuery();}
        return new Reply("REGISTRATION_ROSTER",service.read(id,view,page,size));
    }
    private static int number(HttpServletRequest request,String key,int fallback,int max){
        String value=request.getParameter(key);if(value==null)return fallback;
        try{if(!value.matches("0|[1-9][0-9]*"))throw new NumberFormatException();int n=Integer.parseInt(value);if(n>max||(key.equals("size")&&n==0))throw new NumberFormatException();return n;}catch(NumberFormatException e){throw new InvalidQuery();}
    }
}
