package cn.edu.club.registration.http;

import cn.edu.club.registration.application.StudentCancellationService;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import cn.edu.club.security.*;
import com.fasterxml.jackson.core.*;
import com.fasterxml.jackson.databind.*;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events/{eventId}/registrations/cancel")
public class StudentCancellationController {
    private static final ObjectMapper JSON=new ObjectMapper(JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());
    private final AccessAuthorizer access;
    private final StudentCancellationService service;
    public StudentCancellationController(AccessAuthorizer access,StudentCancellationService service){this.access=access;this.service=service;}
    static class Invalid extends RuntimeException {}
    static class UnsupportedMedia extends RuntimeException {}
    @PostMapping(produces="application/json")
    public StudentCancellationService.Result cancel(@PathVariable("eventId") String eventId,@RequestBody byte[] body,HttpServletRequest request){
        var user=access.requireRole(UserRole.STUDENT);
        try {
            var media=MediaType.parseMediaType(request.getContentType()==null?"":request.getContentType());
            if(!"application".equalsIgnoreCase(media.getType())||!"json".equalsIgnoreCase(media.getSubtype()))throw new UnsupportedMedia();
        }catch(InvalidMediaTypeException ex){throw new UnsupportedMedia();}
        if(!request.getParameterMap().isEmpty())throw new Invalid();
        return service.cancel(user.userId(),number(eventId),parse(body));
    }
    private static long number(String raw){
        if(raw==null||!raw.matches("[1-9][0-9]*"))throw new Invalid();
        try{return Long.parseLong(raw);}catch(NumberFormatException ex){throw new Invalid();}
    }
    private static long number(JsonNode node){if(node==null||!node.isTextual())throw new Invalid();return number(node.textValue());}
    private static void unicode(String text){
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(Character.isHighSurrogate(c)){if(++i>=text.length()||!Character.isLowSurrogate(text.charAt(i)))throw new Invalid();}
            else if(Character.isLowSurrogate(c))throw new Invalid();
        }
    }
    private static boolean space(int cp){return Character.isWhitespace(cp)||Character.isSpaceChar(cp)||cp==0x85;}
    private static String reason(JsonNode value){
        if(value==null||value.isNull())return null;
        if(!value.isTextual())throw new Invalid();
        String text=value.textValue();unicode(text);
        int start=0,end=text.length();
        while(start<end&&space(text.codePointAt(start)))start+=Character.charCount(text.codePointAt(start));
        while(end>start&&space(text.codePointBefore(end)))end-=Character.charCount(text.codePointBefore(end));
        text=text.substring(start,end);
        if(text.codePointCount(0,text.length())>1000)throw new Invalid();
        return text.isEmpty()?null:text;
    }
    private static StudentCancellationService.Command parse(byte[] bytes){
        try(var parser=JSON.createParser(bytes)){
            JsonNode node=JSON.readTree(parser);
            if(node==null||!node.isObject()||parser.nextToken()!=null)throw new Invalid();
            var names=node.fieldNames();while(names.hasNext())if(!Set.of("requestId","expectedRound","expectedVersion","reason").contains(names.next()))throw new Invalid();
            var id=node.get("requestId");if(id==null||!id.isTextual())throw new Invalid();
            unicode(id.textValue());JdbcRegistrationRepository.requestBytes(id.textValue());
            return new StudentCancellationService.Command(id.textValue(),number(node.get("expectedRound")),number(node.get("expectedVersion")),reason(node.get("reason")));
        }catch(IOException|IllegalArgumentException ex){throw new Invalid();}
    }
}
