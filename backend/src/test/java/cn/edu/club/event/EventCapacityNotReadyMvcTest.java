package cn.edu.club.event;

import cn.edu.club.club.*;
import cn.edu.club.security.*;
import cn.edu.club.account.AccountRepository;
import cn.edu.club.time.BusinessTime;
import java.time.Instant;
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

/** No RegistrationCapacitySupport bean: exercises the production fail-closed default. */
@WebMvcTest(EventCapacityController.class)
@Import({SecurityConfig.class, DatabaseUserDetailsService.class, CurrentUserProvider.class, AccessAuthorizer.class,
    SecurityExceptionHandler.class, EventCapacityExceptionHandler.class, EventCapacityService.class})
class EventCapacityNotReadyMvcTest {
    @Autowired MockMvc mvc;
    @MockitoBean AccountRepository accounts;
    @MockitoBean ClubService clubs;
    @MockitoBean EventCreationRepository events;
    @MockitoBean BusinessTime time;
    @Test void noAdapterReadReturnsNullAndAllWritesIncludingNoopReturnNotReady() throws Exception {
        var event=new EventCreationRepository.Event(11,9,"X","text","L",Instant.parse("2030-01-03T00:00:00Z"),Instant.parse("2030-01-02T00:00:00Z"),3,Instant.parse("2030-01-01T00:00:00Z"),"PUBLISHED",false,null);
        when(events.lock(11)).thenReturn(Optional.of(event));when(clubs.lockMembership(7,false)).thenReturn(new ClubRepository.Membership(7,9,"ACTIVE"));when(time.now()).thenReturn(event.createdAt());
        var manager=new AuthenticatedUser(7,"manager","",UserRole.CLUB_MANAGER,AccountStatus.ACTIVE);
        mvc.perform(get("/api/manager/events/11/capacity").with(user(manager))).andExpect(status().isOk())
            .andExpect(jsonPath("$.registrationCapacityReady").value(false)).andExpect(jsonPath("$.occupied").value(org.hamcrest.Matchers.nullValue()))
            .andExpect(jsonPath("$.remaining").value(org.hamcrest.Matchers.nullValue())).andExpect(jsonPath("$.adjustable").value(false));
        for(int value:new int[]{2,3,4})mvc.perform(patch("/api/manager/events/11/capacity").with(user(manager)).with(csrf()).header("If-Match",PendingEventEditService.editToken(event)).contentType("application/json").content("{\"capacity\":"+value+"}"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("REGISTRATION_CAPACITY_NOT_READY"));
        verify(events,never()).updateCapacity(anyLong(),anyInt());
    }
}
