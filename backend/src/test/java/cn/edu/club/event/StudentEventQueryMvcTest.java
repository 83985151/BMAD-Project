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
 @Test void showsOpeningTimeAndNotStartedStatus()throws Exception{
  var opening=Instant.parse("2030-01-01T00:00:01Z");
  var deadline=Instant.parse("2030-01-02T00:00:00Z");
  when(repository.find(any(),anyInt(),anyLong())).thenReturn(List.of(new StudentEventQueryRepository.Row(11,"活动","社团",deadline.plusSeconds(1),"地点",deadline,false,2,0,opening)));
  mvc.perform(get("/api/student/events").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk())
   .andExpect(jsonPath("$.items[0].registrationStatus").value("NOT_STARTED"))
   .andExpect(jsonPath("$.items[0].registrationStartsAt").value("2030-01-01T00:00:01.000Z"));
  when(repository.findDetail(11)).thenReturn(java.util.Optional.of(new StudentEventQueryRepository.DetailRow(11,"活动","内容","社团",deadline.plusSeconds(1),"地点",deadline,false,2,0,opening)));
  mvc.perform(get("/api/student/events/11").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk())
   .andExpect(jsonPath("$.registrationStatus").value("NOT_STARTED"));
 }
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
 @Test void detailRequiresStudentAndHidesInvalidOrMissing()throws Exception{
  mvc.perform(get("/api/student/events/11")).andExpect(status().isUnauthorized());
  for(var role:List.of(UserRole.ADMIN,UserRole.CLUB_MANAGER))mvc.perform(get("/api/student/events/11").with(user(actor(role)))).andExpect(status().isForbidden());
  for(String id:List.of("0","-1","abc","9223372036854775808","11"))mvc.perform(get("/api/student/events/"+id).with(user(actor(UserRole.STUDENT)))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
 }
 @Test void detailReturnsAllFieldsAndCapacity()throws Exception{
  when(repository.findDetail(11)).thenReturn(java.util.Optional.of(detail(false,2,1,Instant.parse("2030-01-02T00:00:00Z"))));
  mvc.perform(get("/api/student/events/11").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk())
   .andExpect(jsonPath("$.eventId").value("11")).andExpect(jsonPath("$.title").value("活动")).andExpect(jsonPath("$.content").value("完整内容"))
   .andExpect(jsonPath("$.clubName").value("社团")).andExpect(jsonPath("$.startsAt").value("2030-01-03T00:00:00.000Z"))
   .andExpect(jsonPath("$.location").value("地点")).andExpect(jsonPath("$.deadline").value("2030-01-02T00:00:00.000Z"))
   .andExpect(jsonPath("$.eventStatus").value("PUBLISHED")).andExpect(jsonPath("$.capacity").value(2)).andExpect(jsonPath("$.occupiedCount").value(1))
   .andExpect(jsonPath("$.remainingCapacity").value(1)).andExpect(jsonPath("$.registrationStatus").value("OPEN")).andExpect(jsonPath("$.evaluatedAt").value("2030-01-01T00:00:00.123Z"));
  when(repository.findDetail(12)).thenReturn(java.util.Optional.of(new StudentEventQueryRepository.DetailRow(12,"超额活动","完整内容","社团",Instant.parse("2030-01-03T00:00:00Z"),"地点",Instant.parse("2030-01-02T00:00:00Z"),false,1,2)));
  mvc.perform(get("/api/student/events/12").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk()).andExpect(jsonPath("$.remainingCapacity").value(0));
 }
 @Test void detailUsesDeadlineClosedFullOpenPriority()throws Exception{
  Instant deadline=Instant.parse("2030-01-02T00:00:00Z");
  var cases=List.of(new Object[]{deadline.minusMillis(1),false,1L,"FULL"},new Object[]{deadline.minusMillis(1),true,0L,"MANUALLY_CLOSED"},new Object[]{deadline.minusMillis(1),false,0L,"OPEN"},new Object[]{deadline,false,0L,"DEADLINE_REACHED"},new Object[]{deadline.plusMillis(1),true,1L,"DEADLINE_REACHED"});
  for(var entry:cases){reset(repository,time);when(time.now()).thenReturn((Instant)entry[0]);when(repository.findDetail(11)).thenReturn(java.util.Optional.of(detail((Boolean)entry[1],1,(Long)entry[2],deadline)));
   mvc.perform(get("/api/student/events/11").with(user(actor(UserRole.STUDENT)))).andExpect(status().isOk()).andExpect(jsonPath("$.registrationStatus").value(entry[3]));verify(time,times(1)).now();}
 }
 private StudentEventQueryRepository.DetailRow detail(boolean closed,int capacity,long occupied,Instant deadline){return new StudentEventQueryRepository.DetailRow(11,"活动","完整内容","社团",Instant.parse("2030-01-03T00:00:00Z"),"地点",deadline,closed,capacity,occupied);}
}
