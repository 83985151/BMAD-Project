package cn.edu.club.registration.application;

import java.io.*;
import java.util.*;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class ManagerRosterWorkbookWriter {
    private static final String[] CURRENT={"报名记录ID(registrationId)","学生账号(studentIdentifier)","轮次(round)","参与状态(participationState)","本轮报名时间(registeredAt)","当前候补位置(waitlistPosition)"};
    private static final String[] HISTORY={"历史ID(historyId)","报名记录ID(registrationId)","学生账号(studentIdentifier)","轮次(round)","变更后版本(versionAfter)","动作(action)","原状态(fromState)","结果状态(toState)","动作时间(occurredAt)","本轮报名时间(roundRegisteredAt)","是否最新轮次(isLatestRound)","活动取消公开原因(activityCancellationReason)"};
    private static final Map<String,String> LABELS=Map.ofEntries(Map.entry("EFFECTIVE","有效报名"),Map.entry("PROMOTED","已转正（有效占额）"),Map.entry("WAITLISTED","候补中"),Map.entry("ADMIN_CANCELLED","管理员取消"),Map.entry("ADMIN_CANCEL","管理员取消"),Map.entry("CANCELLED","已取消"),Map.entry("EVENT_INVALIDATED","因活动取消而失效"),Map.entry("PUBLISHED","已发布"),Map.entry("PENDING_REVIEW","待审核"),Map.entry("REJECTED","未通过审核"),Map.entry("REGISTER","首次报名"),Map.entry("REAPPLY","重新报名"),Map.entry("PROMOTE","候补转正"),Map.entry("STUDENT_CANCEL","本人取消"),Map.entry("EVENT_CANCEL","活动取消"));
    public byte[] write(ManagerRosterService.ExportSnapshot data) throws IOException {
        return write(data,SpreadsheetVersion.EXCEL2007.getMaxRows());
    }
    // 可控小边界用于覆盖与生产同一续表算法，公开HTTP不接收行数配置。
    byte[] write(ManagerRosterService.ExportSnapshot data,int rowLimit) throws IOException {
        if(TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Workbook generation must be outside transaction");
        if(rowLimit<2||rowLimit>SpreadsheetVersion.EXCEL2007.getMaxRows())throw new IllegalArgumentException("Invalid sheet row limit");
        try(var workbook=new XSSFWorkbook();var output=new ByteArrayOutputStream()) {
            CellStyle text=workbook.createCellStyle();text.setDataFormat(workbook.createDataFormat().getFormat("@"));text.setWrapText(true);
            var activity=data.activity();var info=workbook.createSheet("活动说明");
            String[][] metadata={{"活动ID(eventId)",activity.eventId()},{"活动标题(title)",activity.title()},{"活动状态(lifecycle)",label(activity.lifecycle())},{"手动关闭(registrationClosed)",String.valueOf(activity.registrationClosed())},{"容量(capacity)",String.valueOf(activity.capacity())},{"活动取消公开原因(publicCancellationReason)",activity.publicCancellationReason()},{"当前有效人数(effectiveCount)",String.valueOf(data.summary().effectiveCount())},{"当前候补人数(waitlistedCount)",String.valueOf(data.summary().waitlistedCount())},{"历史变更条数",String.valueOf(data.history().size())},{"读取评估时间(evaluatedAt)",data.evaluatedAt()},{"说明","UTC毫秒文本；读取时快照，非精确数据库提交水位。学生账号非学号，当前账号非历史姓名快照。历史不代表当前参与；最新轮次不代表仍有效。空白表示未记录/不适用。XML不支持控制字符显示为\\uXXXX。"},{"取消活动","活动取消后当前有效/候补为零，历史保留原状态及失效结果；学生主动取消独立保留。"},{"有效名单工作表",range("有效名单",data.effective().size(),rowLimit)},{"候补名单工作表",range("候补名单",data.waitlisted().size(),rowLimit)},{"报名历史工作表",range("报名历史",data.history().size(),rowLimit)}};
            for(int i=0;i<metadata.length;i++) row(info,i,metadata[i],text);info.setColumnWidth(0,38*256);info.setColumnWidth(1,90*256);info.createFreezePane(0,1);
            sheets(workbook,"有效名单",CURRENT,data.effective().stream().map(ManagerRosterWorkbookWriter::current).toList(),rowLimit,text);
            sheets(workbook,"候补名单",CURRENT,data.waitlisted().stream().map(ManagerRosterWorkbookWriter::current).toList(),rowLimit,text);
            sheets(workbook,"报名历史",HISTORY,data.history().stream().map(h->new String[]{h.historyId(),h.registrationId(),h.studentIdentifier(),h.round(),h.versionAfter(),label(h.action()),label(h.fromState()),label(h.toState()),h.occurredAt(),h.roundRegisteredAt(),h.isLatestRound()?"是（不代表仍有效）":"否",h.activityCancellationReason()}).toList(),rowLimit,text);
            workbook.write(output);return output.toByteArray();
        }
    }
    private static String[] current(ManagerRosterService.Current c){return new String[]{c.registrationId(),c.studentIdentifier(),c.round(),label(c.participationState()),c.registeredAt(),c.waitlistPosition()==null?null:c.waitlistPosition().toString()};}
    private static String label(String value){return value==null?null:LABELS.containsKey(value)?LABELS.get(value)+"（"+value+"）":value;}
    private static String range(String base,int size,int limit){int count=Math.max(1,(int)(((long)size+limit-2)/(limit-1)));return count==1?base:base+" 至 "+base+count;}
    private static void sheets(Workbook book,String base,String[] headers,List<String[]> rows,int limit,CellStyle style){
        int index=0,part=0;do{Sheet sheet=book.createSheet(base+(part==0?"":part+1));sheet.createFreezePane(0,1);for(int c=0;c<headers.length;c++)sheet.setColumnWidth(c,28*256);row(sheet,0,headers,style);int n=1;while(index<rows.size()&&n<limit)row(sheet,n++,rows.get(index++),style);part++;}while(index<rows.size());
    }
    private static void row(Sheet sheet,int index,String[] values,CellStyle style){Row row=sheet.createRow(index);for(int i=0;i<values.length;i++){Cell cell=row.createCell(i,CellType.STRING);cell.setCellStyle(style);if(values[i]!=null)cell.setCellValue(xmlText(values[i]));}}
    private static String xmlText(String value){
        StringBuilder out=new StringBuilder();value.codePoints().forEach(c->{if(c==9||c==10||c==13||(c>=0x20&&c<=0xD7FF)||(c>=0xE000&&c<=0xFFFD)||(c>=0x10000&&c<=0x10FFFF))out.appendCodePoint(c);else out.append(String.format("\\u%04X",c));});
        if(out.length()>32767)throw new IllegalArgumentException("Cell text too long");return out.toString();
    }
}
