package cn.edu.club.event;

import cn.edu.club.security.AccessAuthorizer;
import cn.edu.club.security.UserRole;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import java.time.format.DateTimeFormatterBuilder;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudentEventQueryService {
    private final StudentEventQueryRepository repository; private final AccessAuthorizer access; private final BusinessTime time;
    public StudentEventQueryService(StudentEventQueryRepository repository,AccessAuthorizer access,BusinessTime time) {
        this.repository=repository;this.access=access;this.time=time;
    }
    public record Item(String eventId,String title,String clubName,String startsAt,String location,String deadline,
                       String eventStatus,String registrationStatus) {}
    public record Page(List<Item> items,int page,int size,long totalElements,int totalPages,String evaluatedAt) {}
    @Transactional(readOnly=true)
    public Page find(String keyword,String pageText,String sizeText) {
        access.requireRole(UserRole.STUDENT);
        Map<String,String> errors=new LinkedHashMap<>();
        String normalized=keyword==null?null:keyword.strip();
        if(normalized!=null && normalized.codePointCount(0,normalized.length())>100) errors.put("keyword","关键词最多100个字符");
        int page=parse(pageText,0,"page",0,Integer.MAX_VALUE,errors);
        int size=parse(sizeText,20,"size",1,50,errors);
        if(!errors.isEmpty()) throw new StudentEventQueryFailure(errors);
        String pattern=normalized==null||normalized.isEmpty()?null:"%"+escape(normalized)+"%";
        Instant evaluatedAt=time.now();
        long total=repository.count(pattern);
        long offset=(long)page*size;
        List<Item> items=offset>=total?List.of():repository.find(pattern,size,offset).stream().map(row->new Item(
            Long.toString(row.eventId()),row.title(),row.clubName(),format(row.startsAt()),row.location(),format(row.deadline()),"PUBLISHED",
            status(row,evaluatedAt))).toList();
        int pages=total==0?0:(int)Math.ceil((double)total/size);
        return new Page(items,page,size,total,pages,format(evaluatedAt));
    }
    private static int parse(String text,int fallback,String field,int min,int max,Map<String,String> errors) {
        if(text==null) return fallback;
        try { long value=Long.parseLong(text); if(value<min||value>max) throw new NumberFormatException(); return (int)value; }
        catch(NumberFormatException e){errors.put(field,field.equals("size")?"每页数量须为1至50":"页码须为非负整数");return fallback;}
    }
    private static String escape(String value){return value.replace("!","!!").replace("%","!%").replace("_","!_");}
    private static String format(Instant value){return new DateTimeFormatterBuilder().appendInstant(3).toFormatter().format(value);}
    private static String status(StudentEventQueryRepository.Row row,Instant now) {
        if(!now.isBefore(row.deadline())) return "DEADLINE_REACHED";
        if(row.registrationClosed()) return "MANUALLY_CLOSED";
        if(row.occupied()>=row.capacity()) return "FULL";
        return "OPEN";
    }
}
