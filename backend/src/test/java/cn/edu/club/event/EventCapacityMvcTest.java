package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.security.*;
import cn.edu.club.account.AccountRepository;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(EventCapacityController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class, AccessAuthorizer.class,
    SecurityExceptionHandler.class, EventCapacityExceptionHandler.class, EventCapacityService.class})
class EventCapacityMvcTest {
    @Autowired MockMvc mvc;
    @Autowired EventCapacityService service;
    @Autowired AccessAuthorizer access;
    @MockitoBean AccountRepository accounts;
    @MockitoBean ClubService clubs;
    @MockitoBean EventCreationRepository events;
    @MockitoBean BusinessTime time;
    @MockitoBean RegistrationCapacitySupport adapter;
    AuthenticatedUser manager() { return new AuthenticatedUser(7,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE); }
    EventCreationRepository.Event event(int capacity, String lifecycle, boolean closed) {
        return new EventCreationRepository.Event(11,9,"X","text","L",Instant.parse("2030-01-03T00:00:00Z"),Instant.parse("2030-01-02T00:00:00Z"),capacity,Instant.parse("2030-01-01T00:00:00Z"),lifecycle,closed,null);
    }
    EventCreationRepository.Event prepare(String lifecycle, boolean closed) {
        var event=event(3,lifecycle,closed);
        when(events.lock(11)).thenReturn(Optional.of(event));
        when(events.find(11,9)).thenReturn(Optional.of(event));
        when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));
        when(time.now()).thenReturn(event.createdAt());when(adapter.occupied(11)).thenReturn(2);return event;
    }
    org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder patchRequest(String body,String token) {
        var request=patch("/api/manager/events/11/capacity").with(user(manager())).with(csrf()).contentType("application/json").content(body);
        if(token!=null)request.header("If-Match",token);return request;
    }
    @Test void realSecurityChainRejectsAnonymousWrongRoleAndMissingCsrf() throws Exception {
        mvc.perform(patch("/api/manager/events/11/capacity").with(csrf()).contentType("application/json").content("{\"capacity\":4}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/manager/events/11/capacity")).andExpect(status().isUnauthorized());
        for(var role:List.of(UserRole.STUDENT,UserRole.ADMIN)) {
            var actor=new AuthenticatedUser(7,"x","",role,AccountStatus.ACTIVE);
            mvc.perform(patch("/api/manager/events/11/capacity").with(user(actor)).with(csrf()).contentType("application/json").content("{\"capacity\":4}")).andExpect(status().isForbidden());
            mvc.perform(get("/api/manager/events/11/capacity").with(user(actor))).andExpect(status().isForbidden());
        }
        mvc.perform(patch("/api/manager/events/11/capacity").with(user(manager())).contentType("application/json").content("{\"capacity\":4}")).andExpect(status().isForbidden());verifyNoInteractions(events,clubs,adapter);
    }
    @Test void getShowsStringIdentitySnapshotAndRealOccupied() throws Exception {
        var event=prepare("PUBLISHED",false);
        mvc.perform(get("/api/manager/events/11/capacity").with(user(manager()))).andExpect(status().isOk())
            .andExpect(jsonPath("$.event.eventId").value("11")).andExpect(jsonPath("$.event.editToken").value(PendingEventEditService.editToken(event)))
            .andExpect(jsonPath("$.registrationCapacityReady").value(true)).andExpect(jsonPath("$.occupied").value(2)).andExpect(jsonPath("$.remaining").value(1)).andExpect(jsonPath("$.adjustable").value(true));
    }
    @Test void openExpansionIsOnlyPromotionPathAndChecksLockOrder() throws Exception {
        var event=prepare("PUBLISHED",false);when(events.find(11,9)).thenReturn(Optional.of(event(5,"PUBLISHED",false)));
        when(adapter.occupied(11)).thenReturn(2,3);when(adapter.promoteWaitlisted(11,event.createdAt())).thenReturn(1);
        mvc.perform(patchRequest("{\"capacity\":5}",PendingEventEditService.editToken(event))).andExpect(status().isOk()).andExpect(jsonPath("$.occupied").value(3));
        var order=inOrder(events,clubs,time,adapter);order.verify(events).lock(11);order.verify(clubs).lockMembership(7,false);order.verify(clubs).requireActiveClub(9);order.verify(time).now();order.verify(adapter).occupied(11);order.verify(events).updateCapacity(11,5);order.verify(adapter).promoteWaitlisted(11,event.createdAt());
    }
    @Test void closedExpansionAndShrinkNeverPromoteAndNoopNeverWrites() throws Exception {
        for(boolean closed:List.of(false,true)) for(int value:List.of(2,3,5)) {
            if(!closed && value==5)continue;
            var event=prepare("PUBLISHED",closed);when(events.find(11,9)).thenReturn(Optional.of(event(value,"PUBLISHED",closed)));
            mvc.perform(patchRequest("{\"capacity\":"+value+"}",PendingEventEditService.editToken(event))).andExpect(status().isOk()).andExpect(jsonPath("$.event.registrationClosed").value(closed));
        }
        verify(adapter,never()).promoteWaitlisted(anyLong(),any());verify(events,never()).updateCapacity(11,3);
    }
    @Test void absentOrMultipleAdaptersAreNotReadyWithUnknownCounts() {
        var event=prepare("PUBLISHED",false);
        var principal=manager();org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(principal,null,principal.getAuthorities()));
        try {
            for(var adapters:List.of(List.<RegistrationCapacitySupport>of(),List.of(adapter,adapter))) {
                var isolated=new EventCapacityService(events,clubs,access,time,adapters);
                var snapshot=isolated.read(11);assertNull(snapshot.occupied());assertNull(snapshot.remaining());assertFalse(snapshot.registrationCapacityReady());assertFalse(snapshot.adjustable());
                var error=assertThrows(EventCapacityService.Failure.class,()->isolated.adjust(11,new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("capacity",4),PendingEventEditService.editToken(event)));
                assertEquals("REGISTRATION_CAPACITY_NOT_READY",error.code());
            }
        } finally { org.springframework.security.core.context.SecurityContextHolder.clearContext(); }
        verifyNoInteractions(adapter);verify(events,never()).updateCapacity(anyLong(),anyInt());
    }
    @Test void invalidExtraAndMalformedFieldsNeverWrite() throws Exception {
        var event=prepare("PUBLISHED",false);
        for(String body:List.of("{}","[]","null","{","{\"capacity\":0}","{\"capacity\":-1}","{\"capacity\":1.5}","{\"capacity\":\"4\"}","{\"capacity\":2147483648}"))
            mvc.perform(patchRequest(body,PendingEventEditService.editToken(event))).andExpect(status().isBadRequest());
        for(String field:List.of("title","content","location","startsAt","deadline","eventId","clubId","createdAt","userId","lifecycle","registrationClosed","publicCancellationReason"))
            mvc.perform(patchRequest("{\"capacity\":4,\""+field+"\":null}",PendingEventEditService.editToken(event))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.request").exists());
        verify(events,never()).updateCapacity(anyLong(),anyInt());
    }
    @Test void staleMissingTokensAndLifecycleOrDeadlineRejectBeforePort() throws Exception {
        for(String lifecycle:List.of("PENDING_REVIEW","REJECTED","CANCELLED","UNKNOWN")) {
            var event=prepare(lifecycle,false);mvc.perform(patchRequest("{\"capacity\":4}",PendingEventEditService.editToken(event))).andExpect(status().isConflict());
        }
        var event=prepare("PUBLISHED",false);
        for(String token:new String[]{null,"*","old","\"bad\""})mvc.perform(patchRequest("{\"capacity\":4}",token)).andExpect(status().isConflict());
        for(var now:List.of(event.deadline(),event.deadline().plusMillis(1))) {
            when(time.now()).thenReturn(now);mvc.perform(patchRequest("{\"capacity\":4}",PendingEventEditService.editToken(event))).andExpect(status().isConflict());
        }
        verifyNoInteractions(adapter);verify(events,never()).updateCapacity(anyLong(),anyInt());
    }
    @Test void ownershipPrecedesDisabledFeedbackAndInvalidIdsAreHidden() throws Exception {
        var event=prepare("PUBLISHED",false);when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,10,"DISABLED"));
        mvc.perform(patchRequest("{\"capacity\":4}",PendingEventEditService.editToken(event))).andExpect(status().isNotFound());
        for(String id:List.of("12","0","bad","9223372036854775808"))mvc.perform(get("/api/manager/events/"+id+"/capacity").with(user(manager()))).andExpect(status().isNotFound());
        verify(clubs,never()).requireActiveClub(anyLong());verifyNoInteractions(adapter);
    }
    @Test void disabledOwnClubRetainsReadButRejectsWrite() throws Exception {
        var event=prepare("PUBLISHED",false);when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"DISABLED"));doThrow(new ClubFailure(409,"CLUB_DISABLED","社团已停用")).when(clubs).requireActiveClub(9);
        mvc.perform(get("/api/manager/events/11/capacity").with(user(manager()))).andExpect(status().isOk()).andExpect(jsonPath("$.adjustable").value(false));
        mvc.perform(patchRequest("{\"capacity\":4}",PendingEventEditService.editToken(event))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLUB_DISABLED"));verify(events,never()).updateCapacity(anyLong(),anyInt());
    }
    @Test void latestOccupiedLowerBoundAndInvalidCollaborationReturnsReject() throws Exception {
        var event=prepare("PUBLISHED",false);when(adapter.occupied(11)).thenReturn(3);
        mvc.perform(patchRequest("{\"capacity\":2}",PendingEventEditService.editToken(event))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.capacity").exists());
        for(int count:List.of(-1,4)){when(adapter.occupied(11)).thenReturn(count);mvc.perform(patchRequest("{\"capacity\":4}",PendingEventEditService.editToken(event))).andExpect(status().isConflict());}
        when(events.find(11,9)).thenReturn(Optional.of(event(5,"PUBLISHED",false)));when(adapter.occupied(11)).thenReturn(2);
        for(int promoted:List.of(-1,4,1)){when(adapter.promoteWaitlisted(anyLong(),any())).thenReturn(promoted);mvc.perform(patchRequest("{\"capacity\":5}",PendingEventEditService.editToken(event))).andExpect(status().isConflict());}
    }
}
