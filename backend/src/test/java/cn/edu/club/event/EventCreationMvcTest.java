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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ManagerEventController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class, AccessAuthorizer.class,
    SecurityExceptionHandler.class, EventCreationExceptionHandler.class, EventCreationService.class, PendingEventEditService.class})
class EventCreationMvcTest {
    @Autowired MockMvc mvc;
    @MockitoBean AccountRepository accounts;
    @MockitoBean ClubService clubs;
    @MockitoBean EventCreationRepository events;
    @MockitoBean BusinessTime time;
    @MockitoBean EventReviewService reviewer;
    @MockitoBean RejectedEventResubmitService resubmitter;
    AuthenticatedUser principal(UserRole role) { return new AuthenticatedUser(7,"manager","",role,AccountStatus.ACTIVE); }
    static final String BODY = """
        {"title":" X ","content":"text","location":" L ","capacity":3,"deadline":"2030-01-02T00:00:00Z","startsAt":"2030-01-03T00:00:00Z"}
        """.strip();
    @Test void unauthorizedAndCsrfCannotWrite() throws Exception {
        mvc.perform(get("/api/manager/events")).andExpect(status().isUnauthorized());
        for (var role : List.of(UserRole.ADMIN,UserRole.STUDENT)) {
            mvc.perform(get("/api/manager/events").with(user(principal(role)))).andExpect(status().isForbidden());
            mvc.perform(post("/api/manager/events").with(user(principal(role))).with(csrf()).contentType("application/json").content(BODY)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/manager/events").with(user(principal(UserRole.CLUB_MANAGER))).contentType("application/json").content(BODY)).andExpect(status().isForbidden());
        verifyNoInteractions(events,clubs);
    }
    @Test void injectedFieldsAreExplicitlyRejectedWithoutWriting() throws Exception {
        for (String field : List.of("clubId","userId","role","lifecycle","registrationClosed","publicCancellationReason","status")) {
            mvc.perform(post("/api/manager/events").with(user(principal(UserRole.CLUB_MANAGER))).with(csrf()).contentType("application/json")
                .content(BODY.substring(0,BODY.length()-1)+",\""+field+"\":\"forged\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.request").exists());
        }
        verifyNoInteractions(events,clubs);
    }
    @Test void createReturnsPendingStringIdsAndReadListAreScoped() throws Exception {
        var event = new EventCreationRepository.Event(9007199254740993L,9,"X","text","L",Instant.parse("2030-01-03T00:00:00Z"),Instant.parse("2030-01-02T00:00:00Z"),3,Instant.parse("2030-01-01T00:00:00Z"),"PENDING_REVIEW",false,null);
        when(clubs.lockMembership(7,true)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));
        when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));
        when(time.now()).thenReturn(event.createdAt()); when(events.insert(eq(9L),any(),eq(event.createdAt()))).thenReturn(event.eventId());
        when(events.find(event.eventId(),9)).thenReturn(Optional.of(event)); when(events.list(9)).thenReturn(List.of(event));
        mvc.perform(post("/api/manager/events").with(user(principal(UserRole.CLUB_MANAGER))).with(csrf()).contentType("application/json").content(BODY))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.eventId").value("9007199254740993"))
            .andExpect(jsonPath("$.clubId").value("9")).andExpect(jsonPath("$.lifecycle").value("PENDING_REVIEW"))
            .andExpect(jsonPath("$.registrationClosed").value(false));
        mvc.perform(get("/api/manager/events/9007199254740993").with(user(principal(UserRole.CLUB_MANAGER)))).andExpect(status().isOk());
        mvc.perform(get("/api/manager/events").with(user(principal(UserRole.CLUB_MANAGER)))).andExpect(status().isOk()).andExpect(jsonPath("$[0].eventId").value("9007199254740993"));
        var order=inOrder(clubs,time,events); order.verify(clubs).lockMembership(7,true); order.verify(time).now(); order.verify(events).insert(eq(9L),any(),eq(event.createdAt()));
    }
    @Test void missingCrossClubAndMalformedIdsUseSame404() throws Exception {
        when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));
        when(events.find(anyLong(),eq(9L))).thenReturn(Optional.empty());
        for (String id : List.of("1","2","invalid","9223372036854775808"))
            mvc.perform(get("/api/manager/events/"+id).with(user(principal(UserRole.CLUB_MANAGER)))).andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
    @Test void fieldErrorsAndDisabledMembershipKeepExplicitStatus() throws Exception {
        mvc.perform(post("/api/manager/events").with(user(principal(UserRole.CLUB_MANAGER))).with(csrf()).contentType("application/json").content("{}"))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.title").exists());
        var overflowBody = new com.fasterxml.jackson.databind.ObjectMapper().readTree(BODY);
        ((com.fasterxml.jackson.databind.node.ObjectNode)overflowBody).put("deadline","+999999999-12-31T23:59:59-18:00");
        mvc.perform(post("/api/manager/events").with(user(principal(UserRole.CLUB_MANAGER))).with(csrf()).contentType("application/json").content(overflowBody.toString()))
            .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.deadline").exists());
        when(clubs.lockMembership(7,true)).thenThrow(new ClubFailure(409,"CLUB_DISABLED","社团已停用"));
        mvc.perform(post("/api/manager/events").with(user(principal(UserRole.CLUB_MANAGER))).with(csrf()).contentType("application/json").content(BODY)).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CLUB_DISABLED"));
        verifyNoInteractions(events,time);
    }
}
