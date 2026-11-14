package cn.edu.club.registration;
import cn.edu.club.registration.domain.*;
import cn.edu.club.registration.domain.RegistrationFacts.*;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CapacityPromotionPlanTest {
    final Instant now=Instant.parse("2030-01-01T00:00:00Z"), deadline=now.plusSeconds(1);
    CurrentRegistration waiter(long id,long seq) { return new CurrentRegistration(id,3,7,ParticipationState.WAITLISTED,now,seq); }
    @Test void fifoWithGapsPreservesIdentityAndMapsAudit() {
        var p=CapacityPromotionPlan.create(3,1,true,false,deadline,now,99,List.of(waiter(3,90),waiter(1,2),waiter(2,40)));
        assertEquals(List.of(1L,2L),p.stream().map(CapacityPromotionPlan.Promotion::registrationId).toList());
        p.forEach(x->{assertEquals(3,x.round()); assertEquals(7,x.versionBefore()); assertEquals(8,x.versionAfter()); assertEquals(99,x.operatorUserId()); assertEquals("SYSTEM",x.executorType()); assertEquals("CAPACITY_INCREASE",x.triggerSource());});
    }
    @Test void insufficientWaitersAndNoVacancy() {
        assertEquals(1,CapacityPromotionPlan.create(5,1,true,false,deadline,now,99,List.of(waiter(1,8))).size());
        assertTrue(CapacityPromotionPlan.create(1,1,true,false,deadline,now,99,List.of(waiter(1,8))).isEmpty());
    }
    @Test void closedDoesNotPromote() { assertTrue(CapacityPromotionPlan.create(5,1,true,true,deadline,now,99,List.of(waiter(1,8))).isEmpty()); }
    @Test void deadlineEqualityAndUnpublishedReject() {
        assertThrows(IllegalStateException.class,()->CapacityPromotionPlan.create(5,1,true,false,deadline,deadline,99,List.of()));
        assertThrows(IllegalStateException.class,()->CapacityPromotionPlan.create(5,1,false,false,deadline,now,99,List.of()));
    }
    @Test void invalidFactsAndOverflowReject() {
        assertThrows(IllegalArgumentException.class,()->CapacityPromotionPlan.create(1,2,true,false,deadline,now,99,List.of()));
        assertThrows(IllegalArgumentException.class,()->CapacityPromotionPlan.create(5,1,true,false,deadline,now,0,List.of()));
        assertThrows(IllegalArgumentException.class,()->CapacityPromotionPlan.create(5,1,true,false,deadline,now,99,List.of(waiter(1,8),waiter(2,8))));
        var overflow=new CurrentRegistration(1,1,Long.MAX_VALUE,ParticipationState.WAITLISTED,now,1L);
        assertThrows(ArithmeticException.class,()->CapacityPromotionPlan.create(5,1,true,false,deadline,now,99,List.of(overflow)));
    }
}
