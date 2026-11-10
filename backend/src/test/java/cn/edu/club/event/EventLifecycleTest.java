package cn.edu.club.event;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;

class EventLifecycleTest {
    @Test void publishedAndCancelledHaveExactRegistrationMeaning() {
        assertFalse(new EventLifecycle(EventLifecycle.PUBLISHED).cancelledForRegistration());
        assertTrue(new EventLifecycle(EventLifecycle.CANCELLED).cancelledForRegistration());
    }

    @ParameterizedTest
    @ValueSource(strings={"PENDING_REVIEW","REJECTED","DRAFT","ENDED","CLOSED","DEADLINE_REACHED","UNKNOWN","published","cancelled"," PUBLISHED","PUBLISHED ","PUBLISHED\t"})
    void unsupportedOrNoncanonicalStatesStopBeforeRegistrationFacts(String code) {
        var lifecycle=new EventLifecycle(code);
        var failure=assertThrows(EventRegistrationStateException.class,lifecycle::cancelledForRegistration);
        assertEquals(code,lifecycle.code());
        assertEquals(code,failure.lifecycleCode());
    }

    @ParameterizedTest @NullAndEmptySource @ValueSource(strings={" ","\t"})
    void emptyCodesStillFailConstruction(String code) {
        assertThrows(IllegalArgumentException.class,()->new EventLifecycle(code));
    }

    @Test void valueObjectCompatibilityIsPreserved() {
        assertEquals(new EventLifecycle("UNKNOWN"),new EventLifecycle("UNKNOWN"));
        assertNotEquals(new EventLifecycle("PUBLISHED"),new EventLifecycle("published"));
    }
}
