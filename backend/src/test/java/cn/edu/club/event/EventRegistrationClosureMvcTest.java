package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.security.*;
import cn.edu.club.account.AccountRepository;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EventRegistrationClosureController.class)
@Import({SecurityConfig.class,DatabaseUserDetailsService.class,CurrentUserProvider.class,AccessAuthorizer.class,
    SecurityExceptionHandler.class,EventCreationExceptionHandler.class,EventRegistrationClosureService.class})
class EventRegistrationClosureMvcTest {
    @Autowired MockMvc mvc;
    @MockitoBean AccountRepository accounts;
    @MockitoBean ClubService clubs;
    @MockitoBean EventCreationRepository events;
    @MockitoBean BusinessTime time;
    final String url="/api/manager/events/11/registration-closure";
    AuthenticatedUser manager(){return new AuthenticatedUser(7,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE);}
    EventCreationRepository.Event prepare(String state,boolean closed){
        var event=new EventCreationRepository.Event(11,9,"活动","内容","地点",Instant.parse("2030-01-03T00:00:00Z"),Instant.parse("2030-01-02T00:00:00Z"),3,Instant.parse("2030-01-01T00:00:00Z"),state,closed,null);
        when(events.lock(11)).thenReturn(Optional.of(event));when(events.find(11,9)).thenReturn(Optional.of(event));
        when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));
        when(time.now()).thenReturn(event.createdAt());return event;
    }
    @Test void getReturnsSnapshotAndEligibilityWithoutWriting() throws Exception {
        var event=prepare("PUBLISHED",false);
        mvc.perform(get(url).with(user(manager()))).andExpect(status().isOk()).andExpect(jsonPath("$.eligible").value(true))
            .andExpect(jsonPath("$.closureToken").value(PendingEventEditService.editToken(event))).andExpect(jsonPath("$.event.eventId").value("11"));
        verify(events,never()).closeRegistration(anyLong());
        var order=inOrder(events,clubs,time);order.verify(events).requireClosureTransaction();order.verify(events).lock(11);
        order.verify(clubs).lockMembership(7,false);order.verify(clubs).requireActiveClub(9);order.verify(time).now();
    }
    @Test void csrfEmptyObjectAndCurrentSnapshotClose() throws Exception {
        var event=prepare("PUBLISHED",false);
        when(events.find(11,9)).thenReturn(Optional.of(new EventCreationRepository.Event(11,9,event.title(),event.content(),event.location(),event.startsAt(),event.deadline(),event.capacity(),event.createdAt(),event.lifecycle(),true,null)));
        mvc.perform(post(url).with(user(manager())).with(csrf()).header("If-Match",PendingEventEditService.editToken(event)).contentType("application/json").content("{}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.event.registrationClosed").value(true)).andExpect(jsonPath("$.code").value("REGISTRATION_CLOSED"));
        verify(events).closeRegistration(11);
    }
    @Test void anonymousRoleAndCsrfBoundaries() throws Exception {
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        mvc.perform(post(url).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isUnauthorized());
        for(var role:List.of(UserRole.ADMIN,UserRole.STUDENT)) {
            var actor=new AuthenticatedUser(7,"x","",role,AccountStatus.ACTIVE);
            mvc.perform(get(url).with(user(actor))).andExpect(status().isForbidden());
            mvc.perform(post(url).with(user(actor)).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isForbidden());
        }
        mvc.perform(post(url).with(user(manager())).contentType("application/json").content("{}")).andExpect(status().isForbidden());verifyNoInteractions(events,clubs);
    }
    @Test void foreignMissingAndInvalidIdsHideExistence() throws Exception {
        prepare("PUBLISHED",false);when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,10,"DISABLED"));
        for(String id:List.of("11","12","0","bad","9223372036854775808"))
            mvc.perform(get(url.replace("/11/","/"+id+"/")).with(user(manager()))).andExpect(status().isNotFound());
        verify(clubs,never()).requireActiveClub(anyLong());verify(events,never()).closeRegistration(anyLong());
    }
    @Test void unassignedAndDisabledStillRejectRepeat() throws Exception {
        prepare("PUBLISHED",true);when(clubs.lockMembership(7,false)).thenThrow(new ClubFailure(404,"RESOURCE_NOT_FOUND","资源不存在"));
        mvc.perform(post(url).with(user(manager())).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isNotFound());
        reset(clubs);when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"DISABLED"));doThrow(new ClubFailure(409,"CLUB_DISABLED","社团已停用")).when(clubs).requireActiveClub(9);
        mvc.perform(post(url).with(user(manager())).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isConflict());verify(events,never()).closeRegistration(anyLong());
    }
    @Test void missingWildcardMalformedAndStaleSnapshotsConflict() throws Exception {
        prepare("PUBLISHED",false);
        for(String token:List.of("","*","old","\"bad\"")) {
            var request=post(url).with(user(manager())).with(csrf()).contentType("application/json").content("{}");if(!token.isEmpty())request.header("If-Match",token);
            mvc.perform(request).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVENT_CONFLICT"));
        }verify(events,never()).closeRegistration(anyLong());
    }
    @Test void exactDeadlineAndLaterRejectFirstClosure() throws Exception {
        var event=prepare("PUBLISHED",false);
        for(var now:List.of(event.deadline(),event.deadline().plusMillis(1))){when(time.now()).thenReturn(now);
            mvc.perform(get(url).with(user(manager()))).andExpect(status().isOk()).andExpect(jsonPath("$.eligible").value(false));
            mvc.perform(post(url).with(user(manager())).with(csrf()).header("If-Match",PendingEventEditService.editToken(event)).contentType("application/json").content("{}")).andExpect(status().isConflict());
        }verify(events,never()).closeRegistration(anyLong());
    }
    @Test void closedRetryAfterDeadlineNeedsNoCurrentTokenAndHasZeroWrites() throws Exception {
        var event=prepare("PUBLISHED",true);when(time.now()).thenReturn(event.deadline().plusSeconds(1));
        for(String token:List.of("","stale")) {
            var request=post(url).with(user(manager())).with(csrf()).contentType("application/json").content("{}");if(!token.isEmpty())request.header("If-Match",token);
            mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.code").value("REGISTRATION_CLOSED"));
        }verify(events,never()).closeRegistration(anyLong());verifyNoInteractions(time);
    }
    @Test void rejectedPendingCancelledUnknownNeverBypassOnClosedFlag() throws Exception {
        for(String state:List.of("PENDING_REVIEW","REJECTED","CANCELLED","UNKNOWN"))for(boolean closed:List.of(true,false)){
            prepare(state,closed);mvc.perform(post(url).with(user(manager())).with(csrf()).contentType("application/json").content("{}")).andExpect(status().isConflict());
            mvc.perform(get(url).with(user(manager()))).andExpect(status().isOk()).andExpect(jsonPath("$.code").value("EVENT_STATE_REJECTED"));
        }verify(events,never()).closeRegistration(anyLong());
    }
    @Test void strictEmptyObjectRejectsForgedFieldsAndMalformedBodies() throws Exception {
        prepare("PUBLISHED",true);
        for(String body:List.of("{} {}","{} true","{} null","{} garbage","null","[]","true","{","{\"registrationClosed\":false}","{\"eventId\":12}","{\"userId\":7}","{\"capacity\":2}"))
            mvc.perform(post(url).with(user(manager())).with(csrf()).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        verify(events,never()).closeRegistration(anyLong());
    }
}
