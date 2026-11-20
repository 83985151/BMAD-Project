package cn.edu.club.event;

import cn.edu.club.account.AccountRepository;
import cn.edu.club.security.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(AdminAuditRecordController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class, AccessAuthorizer.class,
 SecurityExceptionHandler.class, AdminAuditRecordService.class, AdminAuditRecordExceptionHandler.class})
class AdminAuditRecordMvcTest {
 @Autowired MockMvc mvc; @MockitoBean AccountRepository accounts; @MockitoBean AdminAuditRecordRepository repository;
 AuthenticatedUser actor(UserRole role){return new AuthenticatedUser(7,"actor","",role,AccountStatus.ACTIVE);}
 AdminAuditRecordRepository.Row row(String type){return new AdminAuditRecordRepository.Row(type,type.equals("REVIEW")?0:1,Long.MAX_VALUE,9,"活动",3,"社团",type.equals("REVIEW")?"REJECT":"CANCEL",8,"disabled-user",Instant.parse("2030-01-02T00:00:00.123Z"),"<script>原因</script>");}
 @BeforeEach void setup(){when(repository.find(any(),any(),any(),any(),any(),any())).thenReturn(List.of(row("REVIEW")));when(repository.findDetail("REVIEW",Long.MAX_VALUE)).thenReturn(Optional.of(row("REVIEW")));when(repository.findDetail("CANCELLATION",Long.MAX_VALUE)).thenReturn(Optional.of(row("CANCELLATION")));}
 @Test void authorizationPrecedesParsingAndReading()throws Exception{for(String path:List.of("/api/admin/audit-records?objectId=bad","/api/admin/audit-records/UNKNOWN:bad")){mvc.perform(get(path)).andExpect(status().isUnauthorized());for(var role:List.of(UserRole.STUDENT,UserRole.CLUB_MANAGER))mvc.perform(get(path).with(user(actor(role)))).andExpect(status().isForbidden());}verifyNoInteractions(repository);}
 @Test void returnsMinimalListAndSourceSpecificDetails()throws Exception{mvc.perform(get("/api/admin/audit-records").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$.records[0].recordId").value("REVIEW:9223372036854775807")).andExpect(jsonPath("$.records[0].objectId").value("9")).andExpect(jsonPath("$.records[0].actorUserId").value("8")).andExpect(jsonPath("$.records[0].occurredAt").value("2030-01-02T00:00:00.123Z")).andExpect(jsonPath("$.records[0].snapshot").doesNotExist()).andExpect(jsonPath("$.records[0].password").doesNotExist()).andExpect(jsonPath("$.records[0].passwordHash").doesNotExist()).andExpect(jsonPath("$.records[0].session").doesNotExist()).andExpect(jsonPath("$.records[0].csrf").doesNotExist()).andExpect(jsonPath("$.records[0].editToken").doesNotExist()).andExpect(jsonPath("$.records[0].registration").doesNotExist());mvc.perform(get("/api/admin/audit-records/REVIEW:9223372036854775807").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$.opinion").value("<script>原因</script>")).andExpect(jsonPath("$.publicReason").doesNotExist()).andExpect(jsonPath("$.snapshot").doesNotExist()).andExpect(jsonPath("$.passwordHash").doesNotExist()).andExpect(jsonPath("$.session").doesNotExist()).andExpect(jsonPath("$.csrf").doesNotExist()).andExpect(jsonPath("$.editToken").doesNotExist()).andExpect(jsonPath("$.registration").doesNotExist());mvc.perform(get("/api/admin/audit-records/CANCELLATION:9223372036854775807").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$.publicReason").exists()).andExpect(jsonPath("$.opinion").doesNotExist());}
 @Test void validatesAllStrictParametersWithoutQuerying()throws Exception{for(String query:List.of("objectType=OTHER","objectId=1","objectType=EVENT&objectId=01","action=approve","actorUserId=%2B1","from=2030-01-01","to=bad","from=2030-01-02T00:00:00.0001Z","from=0999-12-31T00:00:00.000Z","to=%2B10000-01-01T00:00:00.000Z","from=2030-01-02T00:00:00Z&to=2030-01-02T00:00:00Z","after=bad%2Bcursor","after=OTIyMzM3MjAzNjg1NDc3NTgwNzowOjE")){reset(repository);mvc.perform(get("/api/admin/audit-records?"+query).with(user(actor(UserRole.ADMIN)))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_AUDIT_QUERY"));verifyNoInteractions(repository);}}
 @Test void registrationIsReservedAndEmpty()throws Exception{mvc.perform(get("/api/admin/audit-records?objectType=REGISTRATION&objectId=1").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$.records").isEmpty()).andExpect(jsonPath("$.nextCursor").doesNotExist());verifyNoInteractions(repository);}
 @Test void combinesFiltersAndUnknownDetailsAreNotFound()throws Exception{mvc.perform(get("/api/admin/audit-records").param("objectType","EVENT").param("objectId","9").param("action","REJECT").param("actorUserId","8").param("from","2030-01-02T08:00:00+08:00").param("to","2030-01-03T00:00:00Z").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk());verify(repository).find(eq(9L),eq("REJECT"),eq(8L),eq(Instant.parse("2030-01-02T00:00:00Z")),eq(Instant.parse("2030-01-03T00:00:00Z")),isNull());for(String id:List.of("UNKNOWN:1","REVIEW:0","REVIEW:01","REVIEW:9223372036854775808","REVIEW:1"))mvc.perform(get("/api/admin/audit-records/"+id).with(user(actor(UserRole.ADMIN)))).andExpect(status().isNotFound());}
}
