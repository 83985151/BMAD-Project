package cn.edu.club.registration.application;

import org.springframework.stereotype.Service;

@Service
public class ManagerRosterExportService {
    private final ManagerRosterService roster;
    private final ManagerRosterWorkbookWriter writer;
    public ManagerRosterExportService(ManagerRosterService roster,ManagerRosterWorkbookWriter writer){this.roster=roster;this.writer=writer;}
    public record Download(byte[] bytes,String eventId,String evaluatedAt) {}
    public static class GenerationFailed extends RuntimeException { public GenerationFailed(Throwable cause){super("Workbook generation failed",cause);} }
    public Download export(long event){
        var snapshot=roster.readExportSnapshot(event);
        try{return new Download(writer.write(snapshot),snapshot.activity().eventId(),snapshot.evaluatedAt());}
        catch(Exception e){throw new GenerationFailed(e);}
    }
}
