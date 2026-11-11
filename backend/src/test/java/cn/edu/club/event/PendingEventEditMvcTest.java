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

@WebMvcTest(ManagerEventController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class, AccessAuthorizer.class,
    SecurityExceptionHandler.class, EventCreationExceptionHandler.class, EventCreationService.class, PendingEventEditService.class})
class PendingEventEditMvcTest {
    @Autowired MockMvc mvc;
    @MockitoBean AccountRepository accounts;
    @MockitoBean ClubService clubs;
    @MockitoBean EventCreationRepository events;
    @MockitoBean BusinessTime time;
    @MockitoBean EventReviewService reviewer;
    @MockitoBean RejectedEventResubmitService resubmitter;
    AuthenticatedUser manager() { return new AuthenticatedUser(7,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE); }
    EventCreationRepository.Event event(String lifecycle, String title, String content) {
        return new EventCreationRepository.Event(11,9,title,content,"L",Instant.parse("2030-01-03T00:00:00Z"),Instant.parse("2030-01-02T00:00:00Z"),3,Instant.parse("2030-01-01T00:00:00Z"),lifecycle,false,null);
    }
    EventCreationRepository.Event prepare(String lifecycle) {
        var event=event(lifecycle,"X","text");
        when(events.lock(11)).thenReturn(Optional.of(event));
        when(events.find(11,9)).thenReturn(Optional.of(event));
        when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));
        when(time.now()).thenReturn(event.createdAt());return event;
    }
    @Test void authenticatedCsrfSixFieldUpdateReturnsFingerprint() throws Exception {
        var event=prepare("PENDING_REVIEW");
        mvc.perform(put("/api/manager/events/11").with(user(manager())).with(csrf()).header("If-Match",PendingEventEditService.editToken(event)).contentType("application/json").content(EventCreationMvcTest.BODY))
            .andExpect(status().isOk()).andExpect(jsonPath("$.editToken").value(PendingEventEditService.editToken(event))).andExpect(jsonPath("$.lifecycle").value("PENDING_REVIEW"));
        var order=inOrder(events,clubs,time);order.verify(events).lock(11);order.verify(clubs).lockMembership(7,false);order.verify(clubs).requireActiveClub(9);order.verify(time).now();order.verify(events).update(eq(11L),any());
    }
    @Test void anonymousWrongRoleAndMissingCsrfNeverWrite() throws Exception {
        mvc.perform(put("/api/manager/events/11").with(csrf()).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isUnauthorized());
        for(var role:List.of(UserRole.STUDENT,UserRole.ADMIN)) {
            var actor=new AuthenticatedUser(7,"x","",role,AccountStatus.ACTIVE);
            mvc.perform(put("/api/manager/events/11").with(user(actor)).with(csrf()).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isForbidden());
        }
        mvc.perform(put("/api/manager/events/11").with(user(manager())).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isForbidden());verifyNoInteractions(events,clubs);
    }
    @Test void missingAndCrossClubHideDisabledStatus() throws Exception {
        prepare("PENDING_REVIEW");when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,10,"DISABLED"));
        for(String id:List.of("11","12","0","bad","9223372036854775808"))
            mvc.perform(put("/api/manager/events/"+id).with(user(manager())).with(csrf()).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isNotFound());
        verify(clubs,never()).requireActiveClub(anyLong());verify(events,never()).update(anyLong(),any());
    }
    @Test void missingWildcardMalformedAndOldTokensConflict() throws Exception {
        prepare("PENDING_REVIEW");
        for(String token:List.of("", "*", "old", "\"bad\"")) {
            var request=put("/api/manager/events/11").with(user(manager())).with(csrf()).contentType("application/json").content(EventCreationMvcTest.BODY);
            if(!token.isEmpty())request.header("If-Match",token);
            mvc.perform(request).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("EVENT_CONFLICT"));
        }
        verify(events,never()).update(anyLong(),any());
    }
    @Test void everyNonPendingIncludingUnknownStatusConflicts() throws Exception {
        for(String lifecycle:List.of("PUBLISHED","CANCELLED","REJECTED","UNKNOWN")) {
            var event=prepare(lifecycle);
            mvc.perform(put("/api/manager/events/11").with(user(manager())).with(csrf()).header("If-Match",PendingEventEditService.editToken(event)).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isConflict());
        }
        verify(events,never()).update(anyLong(),any());
    }
    @Test void extraAndInvalidFieldsAndLockedClockReject() throws Exception {
        var event=prepare("PENDING_REVIEW");
        var mapper=new com.fasterxml.jackson.databind.ObjectMapper();
        for(String field:List.of("eventId","clubId","createdAt","lifecycle","registrationClosed","userId")) {
            var body=(com.fasterxml.jackson.databind.node.ObjectNode)mapper.readTree(EventCreationMvcTest.BODY);body.put(field,"forged");
            mvc.perform(put("/api/manager/events/11").with(user(manager())).with(csrf()).header("If-Match",PendingEventEditService.editToken(event)).contentType("application/json").content(body.toString())).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.request").exists());
        }
        when(time.now()).thenReturn(event.deadline());
        mvc.perform(put("/api/manager/events/11").with(user(manager())).with(csrf()).header("If-Match",PendingEventEditService.editToken(event)).contentType("application/json").content(EventCreationMvcTest.BODY)).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.deadline").exists());
        verify(events,never()).update(anyLong(),any());
    }
    @Test void fingerprintUsesLengthBoundariesAndNullableLegacyValues() {
        assertNotEquals(PendingEventEditService.editToken(event("PENDING_REVIEW","ab","c")),PendingEventEditService.editToken(event("PENDING_REVIEW","a","bc")));
        assertNotEquals(PendingEventEditService.editToken(event("PENDING_REVIEW",null,"")),PendingEventEditService.editToken(event("PENDING_REVIEW","",null)));
        assertEquals(PendingEventEditService.editToken(event("PENDING_REVIEW","x","y")),PendingEventEditService.editToken(event("PENDING_REVIEW","x","y")));
    }
}
