package cn.edu.club.event;

import cn.edu.club.account.AccountRepository;
import cn.edu.club.security.*;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import java.util.List;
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

@WebMvcTest(AdminGlobalEventController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class, AccessAuthorizer.class,
 SecurityExceptionHandler.class, AdminGlobalEventService.class, AdminGlobalEventExceptionHandler.class})
class AdminGlobalEventMvcTest {
 @Autowired MockMvc mvc; @MockitoBean AccountRepository accounts; @MockitoBean AdminGlobalEventRepository repository; @MockitoBean BusinessTime time;
 AuthenticatedUser actor(UserRole role){return new AuthenticatedUser(7,"actor","",role,AccountStatus.ACTIVE);}
 @BeforeEach void setup(){var row=new AdminGlobalEventRepository.Row(Long.MAX_VALUE,9,"社团","DISABLED","活动",null,Instant.parse("2030-01-02T00:00:00.123Z"),null,3,Instant.parse("2029-01-01T00:00:00Z"),"UNKNOWN_STATE",true,"正文","公开原因");when(repository.find(any(),any(),any(),any(),anyLong())).thenReturn(List.of(row));when(repository.findDetail(Long.MAX_VALUE)).thenReturn(java.util.Optional.of(row));when(time.now()).thenReturn(Instant.parse("2030-01-02T00:00:00.123Z"));}
 @Test void protectsBeforeQuery()throws Exception{mvc.perform(get("/api/admin/events")).andExpect(status().isUnauthorized());mvc.perform(get("/api/admin/events/not-an-id")).andExpect(status().isUnauthorized());for(var role:List.of(UserRole.STUDENT,UserRole.CLUB_MANAGER)){mvc.perform(get("/api/admin/events").with(user(actor(role)))).andExpect(status().isForbidden());mvc.perform(get("/api/admin/events/not-an-id").with(user(actor(role)))).andExpect(status().isForbidden());}verifyNoInteractions(repository);}
 @Test void returnsFrozenFields()throws Exception{mvc.perform(get("/api/admin/events").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$[0].eventId").value("9223372036854775807")).andExpect(jsonPath("$[0].clubId").value("9")).andExpect(jsonPath("$[0].clubStatus").value("DISABLED")).andExpect(jsonPath("$[0].lifecycle").value("UNKNOWN_STATE")).andExpect(jsonPath("$[0].registrationClosed").value(true)).andExpect(jsonPath("$[0].deadline").value("2030-01-02T00:00:00.123Z")).andExpect(jsonPath("$[0].startsAt").doesNotExist()).andExpect(jsonPath("$[0].content").doesNotExist());mvc.perform(get("/api/admin/events/9223372036854775807").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$.content").value("正文")).andExpect(jsonPath("$.publicCancellationReason").value("公开原因"));}
 @Test void deadlineAutomaticallyClosesRegistrationView()throws Exception{when(time.now()).thenReturn(Instant.parse("2030-01-02T00:00:00.122Z"));mvc.perform(get("/api/admin/events").with(user(actor(UserRole.ADMIN)))).andExpect(jsonPath("$[0].deadlineReached").value(false));when(time.now()).thenReturn(Instant.parse("2030-01-02T00:00:00.123Z"));mvc.perform(get("/api/admin/events").with(user(actor(UserRole.ADMIN)))).andExpect(jsonPath("$[0].deadlineReached").value(true));mvc.perform(get("/api/admin/events/9223372036854775807").with(user(actor(UserRole.ADMIN)))).andExpect(jsonPath("$.deadlineReached").value(true));}
 @Test void validatesCanonicalParameters()throws Exception{for(String query:List.of("clubId=01","clubId=+1","clubId=9223372036854775808","afterId=-1","afterId=00","registrationClosed=True","lifecycle=","keyword="+"😀".repeat(101))){reset(repository);mvc.perform(get("/api/admin/events?"+query).with(user(actor(UserRole.ADMIN)))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_EVENT_INPUT")).andExpect(jsonPath("$.fieldErrors").isNotEmpty());verifyNoInteractions(repository);}reset(repository);mvc.perform(get("/api/admin/events").param("lifecycle","PUBLISHED ").with(user(actor(UserRole.ADMIN)))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.lifecycle").exists());verifyNoInteractions(repository);}
 @Test void combinesAndEscapes()throws Exception{mvc.perform(get("/api/admin/events").param("keyword"," 50%_! ").param("clubId","9").param("lifecycle","PUBLISHED").param("registrationClosed","false").param("afterId","12").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk());verify(repository).find("%50!%!_!!%",9L,"PUBLISHED",false,12L);}
 @Test void blankAndMissingDetail()throws Exception{mvc.perform(get("/api/admin/events").param("keyword","\u00a0\u2007\u202f").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk());verify(repository).find(null,null,null,null,0L);when(repository.findDetail(1)).thenReturn(java.util.Optional.empty());for(String id:List.of("1","0","01","+1","9223372036854775808"))mvc.perform(get("/api/admin/events/"+id).with(user(actor(UserRole.ADMIN)))).andExpect(status().isNotFound());}
 @Test void trimsUnicodeSpaceAroundKeyword()throws Exception{mvc.perform(get("/api/admin/events").param("keyword","\u00a0\u2007活动\u202f").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk());verify(repository).find("%活动%",null,null,null,0L);}
}
