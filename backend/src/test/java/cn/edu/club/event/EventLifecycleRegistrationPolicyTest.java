package cn.edu.club.event;

import static org.junit.jupiter.api.Assertions.*;
import static cn.edu.club.registration.domain.RegistrationFacts.*;
import cn.edu.club.registration.domain.*;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;

/** 状态识别与既有C纯策略的组合，不声称真实事务、社团校验或持久化已完成。 */
class EventLifecycleRegistrationPolicyTest {
    private static final Instant DEADLINE=Instant.parse("2030-01-01T00:00:00Z");
    private final RegistrationDecisionPolicy policy=new RegistrationDecisionPolicy();

    RegistrationDecision decide(String lifecycle,boolean closed,Instant now,int occupied,
            Request request,CurrentRegistration current,CreationIntent matched,CreationIntent origin) {
        boolean cancelled=new EventLifecycle(lifecycle).cancelledForRegistration();
        return policy.decide(new RegistrationFacts(new Activity(cancelled,closed,DEADLINE,2,occupied),now,request,
                Optional.ofNullable(current),Optional.ofNullable(matched),Optional.ofNullable(origin)));
    }

    @Test void publishedUsesCapacityForEffectiveOrWaitlisted() {
        var request=new Request("first",Preconditions.absent());
        assertEquals(RegistrationDecision.Kind.CREATE_EFFECTIVE,decide("PUBLISHED",false,DEADLINE.minusMillis(1),1,request,null,null,null).kind());
        assertEquals(RegistrationDecision.Kind.CREATE_WAITLISTED,decide("PUBLISHED",false,DEADLINE.minusMillis(1),2,request,null,null,null).kind());
    }

    @Test void publishedStillHonorsClosureAndExactDeadlineForNewRounds() {
        var request=new Request("first",Preconditions.absent());
        assertTrue(decide("PUBLISHED",true,DEADLINE.minusMillis(1),1,request,null,null,null).reasons().contains(RegistrationDecision.Reason.REGISTRATION_CLOSED));
        assertTrue(decide("PUBLISHED",false,DEADLINE,1,request,null,null,null).reasons().contains(RegistrationDecision.Reason.DEADLINE_REACHED));
        var cancelled=new CurrentRegistration(1,1,2,ParticipationState.CANCELLED,DEADLINE.minusSeconds(60),null);
        var origin=new CreationIntent("first",Preconditions.absent(),1,1);
        var reapply=new Request("again",Preconditions.cancelled(1,2));
        assertTrue(decide("PUBLISHED",true,DEADLINE.minusMillis(1),1,reapply,cancelled,null,origin).reasons().contains(RegistrationDecision.Reason.REGISTRATION_CLOSED));
        assertTrue(decide("PUBLISHED",false,DEADLINE,1,reapply,cancelled,null,origin).reasons().contains(RegistrationDecision.Reason.DEADLINE_REACHED));
    }

    @ParameterizedTest
    @CsvSource({"EFFECTIVE,true","EFFECTIVE,false","WAITLISTED,true","WAITLISTED,false","PROMOTED,true","PROMOTED,false"})
    void publishedKeepsLegitimateSameRoundReadOnlyResultAfterClosureAndDeadline(ParticipationState state,boolean sameKey) {
        Long order=state==ParticipationState.EFFECTIVE ? null : 7L;
        var current=new CurrentRegistration(1,1,9,state,DEADLINE.minusSeconds(60),order);
        var origin=new CreationIntent("first",Preconditions.absent(),1,1);
        var result=decide("PUBLISHED",true,DEADLINE.plusSeconds(1),1,
                new Request(sameKey ? "first" : "another",Preconditions.absent()),current,sameKey ? origin : null,origin);
        assertEquals(RegistrationDecision.Kind.EXISTING,result.kind());
        assertEquals(current,result.currentResult().orElseThrow());
    }

    @Test void eventCancellationOverridesOldParticipationWithoutMutatingTheSnapshot() {
        var current=new CurrentRegistration(1,1,1,ParticipationState.WAITLISTED,DEADLINE.minusSeconds(60),1L);
        var origin=new CreationIntent("first",Preconditions.absent(),1,1);
        var result=decide("CANCELLED",false,DEADLINE.minusMillis(1),1,new Request("first",Preconditions.absent()),current,origin,origin);
        assertEquals(RegistrationDecision.Kind.EVENT_CANCELLED,result.kind());
        assertEquals(ParticipationState.EVENT_INVALIDATED,result.currentResult().orElseThrow().state());
        assertEquals(ParticipationState.WAITLISTED,current.state());
    }

    @ParameterizedTest @ValueSource(strings={"PENDING_REVIEW","REJECTED","DRAFT","ENDED","OTHER"})
    void unavailableLifecycleDoesNotEnterNormalOrRetryDecision(String lifecycle) {
        var current=new CurrentRegistration(1,1,1,ParticipationState.EFFECTIVE,DEADLINE.minusSeconds(60),null);
        var origin=new CreationIntent("first",Preconditions.absent(),1,1);
        assertThrows(EventRegistrationStateException.class,()->decide(lifecycle,false,DEADLINE.minusMillis(1),1,new Request("first",Preconditions.absent()),null,null,null));
        assertThrows(EventRegistrationStateException.class,()->decide(lifecycle,false,DEADLINE.minusMillis(1),1,new Request("first",Preconditions.absent()),current,origin,origin));
    }
}
