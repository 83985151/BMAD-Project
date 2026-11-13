package cn.edu.club.registration;
import cn.edu.club.registration.domain.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EventInvalidationPlanTest {
    CurrentRegistration row(long id,ParticipationState state) { return new CurrentRegistration(id,3,7,state,Instant.EPOCH,state==ParticipationState.WAITLISTED?9L:null); }
    @Test void onlyCurrentParticipantsSelectedInStableOrder() {
        var selected=EventInvalidationPlan.select(List.of(row(3,ParticipationState.WAITLISTED),row(2,ParticipationState.PROMOTED),row(1,ParticipationState.EFFECTIVE),row(4,ParticipationState.CANCELLED),row(5,ParticipationState.EVENT_INVALIDATED)));
        assertEquals(List.of(1L,2L,3L),selected.stream().map(EventInvalidationPlan.Target::registrationId).toList());
        selected.forEach(t->{assertEquals(3,t.round());assertEquals(7,t.versionBefore());assertEquals(ParticipationState.EVENT_INVALIDATED,t.toState());});
    }
    @Test void emptyAndAlreadyInvalidatedDoNothing() { assertTrue(EventInvalidationPlan.select(List.of()).isEmpty()); assertTrue(EventInvalidationPlan.select(List.of(row(1,ParticipationState.EVENT_INVALIDATED))).isEmpty()); }
    @Test void duplicateIdentityRejected() { assertThrows(IllegalArgumentException.class,()->EventInvalidationPlan.select(List.of(row(1,ParticipationState.EFFECTIVE),row(1,ParticipationState.WAITLISTED)))); }
}
