package cn.edu.club.event;
import cn.edu.club.club.ClubService;
import cn.edu.club.security.*;
import cn.edu.club.account.AccountRepository;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import com.fasterxml.jackson.databind.ObjectMapper;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EventCancellationController.class)
@Import({SecurityConfig.class,DatabaseUserDetailsService.class,CurrentUserProvider.class,AccessAuthorizer.class,
 SecurityExceptionHandler.class,EventCreationExceptionHandler.class,EventCancellationService.class})
class EventCancellationMvcTest {
 @Autowired MockMvc mvc; @Autowired ObjectMapper mapper;
 @MockitoBean AccountRepository accounts;
 @MockitoBean EventCreationRepository events; @MockitoBean EventCancellationRepository cancellations;
 @MockitoBean EventReviewService reviews; @MockitoBean BusinessTime time;
 @MockitoBean EventCancellationRegistrationPort adapter;
 AuthenticatedUser actor(UserRole role){return new AuthenticatedUser(7,"actor","",role,AccountStatus.ACTIVE);}
 EventCreationRepository.Event event(String state){return new EventCreationRepository.Event(11,9,"X","text","L",Instant.parse("2030-01-03T00:00:00Z"),Instant.parse("2030-01-02T00:00:00Z"),3,Instant.parse("2030-01-01T00:00:00Z"),state,true,"CANCELLED".equals(state)?"original":null);}
 @BeforeEach void setup(){when(events.lock(11)).thenReturn(Optional.of(event("PUBLISHED")));when(reviews.latestToken(any())).thenReturn("review");when(cancellations.latest(11)).thenReturn(Optional.empty());when(time.now()).thenReturn(event("PUBLISHED").createdAt());}
 String token()throws Exception{return mapper.readTree(mvc.perform(get("/api/admin/event-cancellations/11").with(user(actor(UserRole.ADMIN)))).andReturn().getResponse().getContentAsString()).get("cancellationToken").textValue();}
 org.springframework.test.web.servlet.ResultActions cancel(String body,String token)throws Exception{return mvc.perform(post("/api/admin/event-cancellations/11/cancel").with(user(actor(UserRole.ADMIN))).with(csrf()).header("If-Match",token).contentType("application/json").content(body));}
 @Test void trustedActorSnapshotAndOrder()throws Exception {
  String snapshot=token();clearInvocations(events,cancellations,time,adapter);
  cancel("{\"reason\":\"  😀 \u0085\"}",snapshot).andExpect(status().isOk());
  var order=inOrder(events,cancellations,time,adapter);order.verify(events).lock(11);order.verify(time).now();order.verify(cancellations).cancel(11,"😀");order.verify(adapter).invalidate(11,7,event("PUBLISHED").createdAt(),"😀");order.verify(cancellations).append(eq(11L),eq(7L),any(),eq("😀"),contains("PUBLISHED"));
 }
 @Test void authenticationRoleAndCsrf()throws Exception {
  mvc.perform(get("/api/admin/event-cancellations")).andExpect(status().isUnauthorized());
  for(var role:List.of(UserRole.STUDENT,UserRole.CLUB_MANAGER))mvc.perform(post("/api/admin/event-cancellations/11/cancel").with(user(actor(role))).with(csrf()).contentType("application/json").content("{\"reason\":\"x\"}")).andExpect(status().isForbidden());
  mvc.perform(post("/api/admin/event-cancellations/11/cancel").with(user(actor(UserRole.ADMIN))).contentType("application/json").content("{}")).andExpect(status().isForbidden());verifyNoInteractions(events,cancellations,adapter);
 }
 @Test void strictBodiesMalformedJsonAndUnicode()throws Exception {
  for(String body:List.of("{} {}","{\"reason\":\"one\",\"reason\":\"two\"}","{}","[]","null","{","{\"reason\":null}","{\"reason\":3}","{\"reason\":\"x\",\"actorUserId\":1}","{\"reason\":\"\\ud800\"}"))cancel(body,"old").andExpect(status().isBadRequest());
  for(String value:List.of("", " \u0085\u00a0\u3000 ","😀".repeat(1001)))cancel(mapper.writeValueAsString(Map.of("reason",value)),"old").andExpect(status().isBadRequest());
  cancel(mapper.writeValueAsString(Map.of("reason","😀".repeat(1000))),token()).andExpect(status().isOk());
 }
 @Test void nonAdminsCannotReadQueueOrCancellationHistory()throws Exception {
  for(var role:List.of(UserRole.STUDENT,UserRole.CLUB_MANAGER)) {
   mvc.perform(get("/api/admin/event-cancellations").with(user(actor(role))))
      .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
   mvc.perform(get("/api/admin/event-cancellations/11").with(user(actor(role))))
      .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
  }
  verifyNoInteractions(events,cancellations,reviews,adapter,time);
 }
 @Test void staleMissingWildcardUnknownAndOtherStatesRejected()throws Exception {
  for(String value:List.of("", "*", "old"))cancel("{\"reason\":\"x\"}",value).andExpect(status().isConflict());
  for(String state:List.of("PENDING_REVIEW","REJECTED","UNKNOWN")){when(events.lock(11)).thenReturn(Optional.of(event(state)));cancel("{\"reason\":\"x\"}",token()).andExpect(status().isConflict());}
  verify(cancellations,never()).cancel(anyLong(),any());verifyNoInteractions(adapter);
 }
 @Test void repeatValidatesInputButReturnsOriginalWithoutAdapterOrWrites()throws Exception {
  when(events.lock(11)).thenReturn(Optional.of(event("CANCELLED")));
  var original=new EventCancellationRepository.Cancellation("1","11","5",event("CANCELLED").createdAt(),"CANCEL","original","snapshot");when(cancellations.latest(11)).thenReturn(Optional.of(original));
  cancel("{\"reason\":\"different\"}","stale").andExpect(status().isOk()).andExpect(jsonPath("$.cancellation.publicReason").value("original"));
  cancel("{}","stale").andExpect(status().isBadRequest());verify(cancellations,never()).cancel(anyLong(),any());verify(cancellations,never()).append(anyLong(),anyLong(),any(),any(),any());verifyNoInteractions(adapter,time);
 }
 @Test void absentAndMultipleDependenciesFailClosed()throws Exception {
  ObjectProvider<EventCancellationRegistrationPort> provider=mock(ObjectProvider.class);
  var service=new EventCancellationService(events,cancellations,reviews,provider,new AccessAuthorizer(new CurrentUserProvider()),time,mapper);
  var principal=actor(UserRole.ADMIN);org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
  try {for(int count:List.of(0,2)){when(provider.stream()).thenAnswer(inv->count==0?Stream.empty():Stream.of(adapter,adapter));var failure=assertThrows(EventCancellationFailure.class,()->service.cancel(11,mapper.createObjectNode().put("reason","x"),readToken(service)));assertEquals("EVENT_CANCELLATION_DEPENDENCY_NOT_READY",failure.code());}}finally{org.springframework.security.core.context.SecurityContextHolder.clearContext();}
  verify(cancellations,never()).cancel(anyLong(),any());verifyNoInteractions(adapter,time);
 }
 String readToken(EventCancellationService service){return service.read(11).cancellationToken();}
 @Test void cursorAndResourceValidation()throws Exception {
  when(events.publishedQueue(0)).thenReturn(List.of(event("PUBLISHED")));mvc.perform(get("/api/admin/event-cancellations").with(user(actor(UserRole.ADMIN)))).andExpect(status().isOk()).andExpect(jsonPath("$[0].eventId").value("11"));
  for(String cursor:List.of("-1","01","abc","9223372036854775808"))mvc.perform(get("/api/admin/event-cancellations").param("afterId",cursor).with(user(actor(UserRole.ADMIN)))).andExpect(status().isBadRequest());
  for(String id:List.of("12","0","01","9223372036854775808"))mvc.perform(get("/api/admin/event-cancellations/"+id).with(user(actor(UserRole.ADMIN)))).andExpect(status().isNotFound());
 }
}
