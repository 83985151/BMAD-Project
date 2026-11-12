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
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(StudentEventQueryController.class)
@Import({SecurityConfig.class,DatabaseUserDetailsService.class,CurrentUserProvider.class,AccessAuthorizer.class,
 SecurityExceptionHandler.class,StudentEventQueryService.class,StudentEventQueryExceptionHandler.class})
class StudentEventQueryMvcTest {
 @Autowired MockMvc mvc; @MockitoBean AccountRepository accounts; @MockitoBean StudentEventQueryRepository repository; @MockitoBean BusinessTime time;
 AuthenticatedUser actor(UserRole role){return new AuthenticatedUser(7,"actor","",role,AccountStatus.ACTIVE);}
 @BeforeEach void setup(){when(time.now()).thenReturn(Instant.parse("2030-01-01T00:00:00.123Z"));when(repository.count(any())).thenReturn(1L);
  when(repository.find(any(),eq(20),eq(0L))).thenReturn(List.of(new StudentEventQueryRepository.Row(11,"活动","社团",Instant.parse("2030-01-03T00:00:00Z"),"地点",Instant.parse("2030-01-02T00:00:00Z"),false,2,0)));}
 @Test void requiresStudentRole()throws Exception{mvc.perform(get("/api/student/events")).andExpect(status().isUnauthorized());
  for(var role:List.of(UserRole.ADMIN,UserRole.CLUB_MANAGER))mvc.perform(get("/api/student/events").with(user(actor(role)))).andExpect(status().isForbidden());verifyNoInteractions(repository);}
 @Test void returnsContractDefaults()throws Exception{mvc.perform(get("/api/student/events").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk())
  .andExpect(jsonPath("$.items[0].eventId").value("11")).andExpect(jsonPath("$.items[0].registrationStatus").value("OPEN"))
  .andExpect(jsonPath("$.page").value(0)).andExpect(jsonPath("$.size").value(20)).andExpect(jsonPath("$.evaluatedAt").value("2030-01-01T00:00:00.123Z"));}
 @Test void rejectsInvalidQueryWithoutDatabaseCall()throws Exception{for(String path:List.of("?page=-1","?size=0","?size=51","?keyword="+"😀".repeat(101)))
  mvc.perform(get("/api/student/events"+path).with(user(actor(UserRole.STUDENT)))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_EVENT_QUERY")).andExpect(jsonPath("$.fieldErrors").isNotEmpty());
  verifyNoInteractions(repository);verifyNoInteractions(time);}
 @Test void computesStatusPriority()throws Exception{var now=Instant.parse("2030-01-02T00:00:00Z");when(time.now()).thenReturn(now);
  when(repository.find(any(),anyInt(),anyLong())).thenReturn(List.of(new StudentEventQueryRepository.Row(11,"活动","社团",now,"地点",now,true,1,1)));
  mvc.perform(get("/api/student/events").with(user(actor(UserRole.STUDENT)))).andExpect(jsonPath("$.items[0].registrationStatus").value("DEADLINE_REACHED"));verify(time,times(1)).now();}
 @Test void escapesLiteralSearchWildcards()throws Exception{mvc.perform(get("/api/student/events").param("keyword"," 50%_! ").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk());
  verify(repository).count("%50!%!_!!%");verify(repository).find("%50!%!_!!%",20,0);}
 @Test void computesClosedFullAndOpen()throws Exception{var deadline=Instant.parse("2030-01-02T00:00:00Z");
  var cases=List.of(new Object[]{true,2L,"MANUALLY_CLOSED"},new Object[]{false,2L,"FULL"},new Object[]{false,1L,"OPEN"});
  for(var entry:cases){reset(repository);when(time.now()).thenReturn(Instant.parse("2030-01-01T00:00:00Z"));when(repository.count(any())).thenReturn(1L);when(repository.find(any(),anyInt(),anyLong())).thenReturn(List.of(new StudentEventQueryRepository.Row(11,"活动","社团",deadline,"地点",deadline,(Boolean)entry[0],2,(Long)entry[1])));
   mvc.perform(get("/api/student/events").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].registrationStatus").value(entry[2]));}}
 @Test void paginationMetadataEmptyAndMillisAreExact()throws Exception{when(time.now()).thenReturn(Instant.parse("2030-01-01T00:00:00Z"));when(repository.count(any())).thenReturn(21L);
  mvc.perform(get("/api/student/events").param("page","2").param("size","20").with(user(actor(UserRole.STUDENT))))
   .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty())
   .andExpect(jsonPath("$.totalElements").value(21)).andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.evaluatedAt").value("2030-01-01T00:00:00.000Z"));
  when(repository.count(any())).thenReturn(0L);mvc.perform(get("/api/student/events").with(user(actor(UserRole.STUDENT))))
   .andExpect(jsonPath("$.totalPages").value(0)).andExpect(jsonPath("$.items").isEmpty());}
}
