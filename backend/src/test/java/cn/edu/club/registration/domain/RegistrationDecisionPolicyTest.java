package cn.edu.club.registration.domain;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import static cn.edu.club.registration.domain.RegistrationDecision.Kind.*;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.DEADLINE_REACHED;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.REGISTRATION_CLOSED;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.REQUEST_EXPIRED;
import static cn.edu.club.registration.domain.RegistrationDecision.Reason.REQUEST_MISMATCH;
import static cn.edu.club.registration.domain.RegistrationFacts.*;
import static cn.edu.club.registration.domain.RegistrationFacts.ParticipationState.*;
import static org.junit.jupiter.api.Assertions.*;

/** 仅验证固定契约的纯判断，不构成登录、事务、队列或并发验收。 */
class RegistrationDecisionPolicyTest {
    private static final Instant DEADLINE = Instant.parse("2026-11-07T12:00:00Z");
    private static final Instant BEFORE = DEADLINE.minusSeconds(1);
    private static final Instant REGISTERED = BEFORE.minusSeconds(60);
    private final RegistrationDecisionPolicy policy = new RegistrationDecisionPolicy();

    @Test
    void registrationOpensAtConfiguredMillisecondAndLegacyEventsRemainOpen() {
        var opening = BEFORE;
        var activity = new Activity(false, false, DEADLINE, 3, 0, opening);
        assertDecision(facts(activity, opening.minusMillis(1), "early", Preconditions.absent(),
                null, null, null), REJECTED, Set.of(RegistrationDecision.Reason.REGISTRATION_NOT_STARTED));
        assertDecision(facts(activity, opening, "on-time", Preconditions.absent(),
                null, null, null), CREATE_EFFECTIVE, Set.of());
        assertDecision(facts(new Activity(false, false, DEADLINE, 3, 0), opening.minusMillis(1), "legacy",
                Preconditions.absent(), null, null, null), CREATE_EFFECTIVE, Set.of());
    }

    static Stream<Arguments> availablePlaces() {
        return Stream.of(Arguments.of(2, CREATE_EFFECTIVE), Arguments.of(3, CREATE_WAITLISTED));
    }

    @ParameterizedTest
    @MethodSource("availablePlaces")
    void firstSubmissionUsesCurrentOccupancy(int occupied, RegistrationDecision.Kind expected) {
        assertDecision(facts(activity(false, false, occupied), BEFORE, "new", Preconditions.absent(),
                null, null, null), expected, Set.of());
    }

    @ParameterizedTest
    @MethodSource("availablePlaces")
    void newKeyWithLatestCancellationCanReapply(int occupied, RegistrationDecision.Kind expected) {
        var cancelled = current(1, 2, CANCELLED);
        var origin = origin("first", Preconditions.absent(), 1);
        var result = assertDecision(facts(activity(false, false, occupied), BEFORE, "reapply",
                Preconditions.cancelled(1, 2), cancelled, null, origin), expected, Set.of());
        // 新增决策不夹带旧报名结果或旧候补优先权。
        assertTrue(result.currentResult().isEmpty());
        assertEquals(CANCELLED, cancelled.state());
    }

    static Stream<Arguments> deadlineCases() {
        return Stream.of(
                Arguments.of(DEADLINE.minusMillis(1), DEADLINE, CREATE_EFFECTIVE),
                Arguments.of(DEADLINE, DEADLINE, REJECTED),
                Arguments.of(DEADLINE.plusMillis(1), DEADLINE, REJECTED),
                Arguments.of(DEADLINE.plusNanos(100), DEADLINE.plusNanos(900_000), REJECTED),
                Arguments.of(DEADLINE.minusNanos(1), DEADLINE.plusNanos(900_000), CREATE_EFFECTIVE));
    }

    @ParameterizedTest
    @MethodSource("deadlineCases")
    void serverTimeUsesTruncatedMilliseconds(Instant now, Instant deadline, RegistrationDecision.Kind expected) {
        assertDecision(facts(new Activity(false, false, deadline, 3, 2), now, "new",
                Preconditions.absent(), null, null, null), expected,
                expected == REJECTED ? Set.of(DEADLINE_REACHED) : Set.of());
    }

    @ParameterizedTest
    @MethodSource("deadlineCases")
    void legitimateReapplicationAlsoUsesServerDeadline(Instant now, Instant deadline,
                                                       RegistrationDecision.Kind expected) {
        var origin = origin("first", Preconditions.absent(), 1);
        assertDecision(facts(new Activity(false, false, deadline, 3, 2), now, "new",
                Preconditions.cancelled(1, 2), current(1, 2, CANCELLED), null, origin), expected,
                expected == REJECTED ? Set.of(DEADLINE_REACHED) : Set.of());
    }

    @Test
    void manualClosureRejectsFirstSubmissionAndLegitimateReapplication() {
        assertDecision(facts(activity(false, true, 2), BEFORE, "new", Preconditions.absent(),
                null, null, null), REJECTED, Set.of(REGISTRATION_CLOSED));
        assertDecision(facts(activity(false, true, 2), BEFORE, "new", Preconditions.cancelled(1, 2),
                current(1, 2, CANCELLED), null, origin("first", Preconditions.absent(), 1)),
                REJECTED, Set.of(REGISTRATION_CLOSED));
    }

    static Stream<Arguments> missingCurrentReapplicationCases() {
        return Stream.of(
                Arguments.of(false, BEFORE, REJECTED, Set.of(REQUEST_EXPIRED)),
                Arguments.of(true, BEFORE, NEEDS_CONFIRMATION, Set.of(REQUEST_EXPIRED, REGISTRATION_CLOSED)),
                Arguments.of(false, DEADLINE, NEEDS_CONFIRMATION, Set.of(REQUEST_EXPIRED, DEADLINE_REACHED)));
    }

    @ParameterizedTest
    @MethodSource("missingCurrentReapplicationCases")
    void reapplicationCannotInventMissingCancelledRecord(boolean closed, Instant now,
            RegistrationDecision.Kind expected, Set<RegistrationDecision.Reason> reasons) {
        assertDecision(facts(activity(false, closed, 2), now, "reapply", Preconditions.cancelled(1, 2),
                null, null, null), expected, reasons);
    }

    @Test
    void firstRoundLostResponseReturnsCurrentPromotedResult() {
        var origin = origin("first", Preconditions.absent(), 1);
        var current = current(1, 9, PROMOTED);
        var result = assertDecision(facts(activity(false, false, 3), BEFORE, "first", Preconditions.absent(),
                current, origin, origin), EXISTING, Set.of());
        assertSame(current, result.currentResult().orElseThrow());
    }

    static Stream<Arguments> repeatCases() {
        return Stream.of(EFFECTIVE, WAITLISTED, PROMOTED).flatMap(state ->
                Stream.of(false, true).flatMap(sameKey -> Stream.of(
                        Arguments.of(state, sameKey, false, BEFORE),
                        Arguments.of(state, sameKey, true, BEFORE),
                        Arguments.of(state, sameKey, false, DEADLINE),
                        Arguments.of(state, sameKey, true, DEADLINE.plusSeconds(1)))));
    }

    @ParameterizedTest
    @MethodSource("repeatCases")
    void retryReturnsCurrentRoundDespiteVersionAndAccessChanges(ParticipationState state, boolean sameKey,
                                                               boolean closed, Instant now) {
        // 本轮是重报成功，当前版本已经变化；不可拿旧创建前置版本再次拒绝。
        var preconditions = Preconditions.cancelled(1, 2);
        var origin = origin("success", preconditions, 2);
        var current = current(2, 8, state);
        var result = assertDecision(facts(activity(false, closed, 3), now, sameKey ? "success" : "other",
                preconditions, current, sameKey ? origin : null, origin), EXISTING, Set.of());
        assertSame(current, result.currentResult().orElseThrow());
        assertEquals(REGISTERED, result.currentResult().orElseThrow().registeredAt());
        assertEquals(current.waitOrder(), result.currentResult().orElseThrow().waitOrder());
    }

    @Test
    void sameKeyCannotChangeItsPreconditions() {
        var origin = origin("success", Preconditions.absent(), 1);
        assertDecision(facts(activity(false, false, 2), BEFORE, "success", Preconditions.cancelled(1, 2),
                current(1, 1, EFFECTIVE), origin, origin), REJECTED, Set.of(REQUEST_MISMATCH));
    }

    static Stream<Arguments> staleRequests() {
        var first = origin("first", Preconditions.absent(), 1);
        var second = origin("second", Preconditions.cancelled(1, 2), 2);
        return Stream.of(
                Arguments.of(current(1, 2, CANCELLED), first, "first", Preconditions.absent(), first),
                Arguments.of(current(1, 2, CANCELLED), first, "unknown", Preconditions.absent(), null),
                Arguments.of(current(2, 4, CANCELLED), second, "unknown", Preconditions.cancelled(1, 2), null),
                Arguments.of(current(2, 3, WAITLISTED), second, "first", Preconditions.absent(), first),
                Arguments.of(current(2, 3, EFFECTIVE), second, "unknown", Preconditions.absent(), null),
                Arguments.of(current(2, 3, EFFECTIVE), second, "unknown", Preconditions.cancelled(1, 1), null));
    }

    @ParameterizedTest
    @MethodSource("staleRequests")
    void lateRequestsCannotCreateAnotherRound(CurrentRegistration current, CreationIntent origin,
                                              String key, Preconditions preconditions, CreationIntent match) {
        assertDecision(facts(activity(false, false, 2), BEFORE, key, preconditions, current, match, origin),
                REJECTED, Set.of(REQUEST_EXPIRED));
    }

    @ParameterizedTest
    @EnumSource(ParticipationState.class)
    void cancelledEventNeverReplaysParticipation(ParticipationState state) {
        var origin = origin("first", Preconditions.absent(), 1);
        var current = current(1, 5, state);
        var result = assertDecision(facts(activity(true, true, 3), DEADLINE, "first", Preconditions.absent(),
                current, origin, origin), EVENT_CANCELLED, Set.of(RegistrationDecision.Reason.EVENT_CANCELLED));
        var displayed = result.currentResult().orElseThrow();
        assertEquals(current.participating() ? EVENT_INVALIDATED : state, displayed.state());
        assertEquals(current.id(), displayed.id());
        assertEquals(current.version(), displayed.version());
        assertEquals(current.registeredAt(), displayed.registeredAt());
        assertEquals(current.waitOrder(), displayed.waitOrder());
        assertEquals(state, current.state());
    }

    @Test
    void cancelledEventWithoutRegistrationDoesNotInventOne() {
        var result = assertDecision(facts(activity(true, false, 0), BEFORE, "new", Preconditions.absent(),
                null, null, null), EVENT_CANCELLED, Set.of(RegistrationDecision.Reason.EVENT_CANCELLED));
        assertTrue(result.currentResult().isEmpty());
    }

    @Test
    void cancelledEventAlsoOverridesAnOldRoundReceipt() {
        var first = origin("first", Preconditions.absent(), 1);
        var second = origin("second", Preconditions.cancelled(1, 2), 2);
        var result = assertDecision(facts(activity(true, false, 3), BEFORE, "first", Preconditions.absent(),
                current(2, 7, WAITLISTED), first, second), EVENT_CANCELLED,
                Set.of(RegistrationDecision.Reason.EVENT_CANCELLED));
        assertEquals(2, result.currentResult().orElseThrow().round());
        assertEquals(EVENT_INVALIDATED, result.currentResult().orElseThrow().state());
    }

    static Stream<Arguments> unresolvedCases() {
        var origin = origin("first", Preconditions.absent(), 1);
        var participating = current(1, 1, EFFECTIVE);
        return Stream.of(
                Arguments.of(facts(activity(false, true, 2), DEADLINE, "new", Preconditions.absent(), null, null, null),
                        Set.of(REGISTRATION_CLOSED, DEADLINE_REACHED)),
                Arguments.of(facts(activity(false, true, 2), BEFORE, "first", Preconditions.cancelled(1, 2), participating, origin, origin),
                        Set.of(REQUEST_MISMATCH, REGISTRATION_CLOSED)),
                Arguments.of(facts(activity(false, false, 2), DEADLINE, "first", Preconditions.cancelled(1, 2), participating, origin, origin),
                        Set.of(REQUEST_MISMATCH, DEADLINE_REACHED)),
                Arguments.of(facts(activity(true, true, 2), DEADLINE, "first", Preconditions.cancelled(1, 2), participating, origin, origin),
                        Set.of(REQUEST_MISMATCH, REGISTRATION_CLOSED, DEADLINE_REACHED, RegistrationDecision.Reason.EVENT_CANCELLED)),
                Arguments.of(facts(activity(true, false, 2), BEFORE, "first", Preconditions.cancelled(1, 2), participating, origin, origin),
                        Set.of(REQUEST_MISMATCH, RegistrationDecision.Reason.EVENT_CANCELLED)),
                Arguments.of(facts(activity(false, true, 2), DEADLINE, "unknown", Preconditions.absent(), current(1, 2, CANCELLED), null, origin),
                        Set.of(REQUEST_EXPIRED, REGISTRATION_CLOSED, DEADLINE_REACHED)));
    }

    @ParameterizedTest
    @MethodSource("unresolvedCases")
    void combinedRestrictionsRetainAllReasons(RegistrationFacts facts, Set<RegistrationDecision.Reason> expected) {
        assertDecision(facts, NEEDS_CONFIRMATION, expected);
    }

    @Test
    void decisionsAndFactsRemainImmutable() {
        var origin = origin("first", Preconditions.absent(), 1);
        var current = current(1, 3, WAITLISTED);
        var facts = facts(activity(false, false, 3), BEFORE, "first", Preconditions.absent(), current, origin, origin);
        var result = policy.decide(facts);
        assertEquals(result, policy.decide(facts));
        assertSame(current, facts.current().orElseThrow());
        assertSame(origin, facts.currentCreation().orElseThrow());
        var reasons = EnumSet.of(REQUEST_EXPIRED);
        var rejected = new RegistrationDecision(REJECTED, reasons, Optional.empty());
        reasons.clear();
        assertEquals(Set.of(REQUEST_EXPIRED), rejected.reasons());
        assertThrows(UnsupportedOperationException.class, () -> rejected.reasons().clear());
    }

    @Test
    void malformedLocalFactsFailBeforeBusinessDecision() {
        assertThrows(NullPointerException.class, () -> policy.decide(null));
        assertThrows(IllegalArgumentException.class, () -> new Request(" ", Preconditions.absent()));
        assertThrows(IllegalArgumentException.class, () -> new Activity(false, false, DEADLINE, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new Activity(false, false, DEADLINE, 3, -1));
        assertThrows(IllegalArgumentException.class, () -> new Activity(false, false, DEADLINE, 3, 4));
        assertThrows(IllegalArgumentException.class, () -> new Preconditions(ExpectedState.ABSENT, 1L, null));
        assertThrows(IllegalArgumentException.class, () -> Preconditions.cancelled(1, 0));
        assertThrows(IllegalArgumentException.class, () -> new CurrentRegistration(1, 0, 1, EFFECTIVE, BEFORE, null));
        assertThrows(IllegalArgumentException.class, () -> new CurrentRegistration(1, 1, 1, WAITLISTED, BEFORE, null));
        assertThrows(IllegalArgumentException.class, () -> origin("first", Preconditions.absent(), 0));
        var origin = origin("first", Preconditions.absent(), 1);
        var current = current(1, 1, EFFECTIVE);
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "first", Preconditions.absent(), null, origin, null));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "new", Preconditions.absent(), current, null, null));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "first", Preconditions.absent(), current, null, origin));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "first", Preconditions.absent(), current, origin("first", Preconditions.absent(), 1),
                origin("different", Preconditions.absent(), 1)));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "first", Preconditions.absent(), current(1, 1, EVENT_INVALIDATED), origin, origin));
    }

    @Test
    void cancellationSourceMustPrecedeSuccessfulReapplicationWithoutFixingIncrementSize() {
        assertThrows(IllegalArgumentException.class,
                () -> origin("reapply", Preconditions.cancelled(2, 4), 2));
        assertThrows(IllegalArgumentException.class,
                () -> origin("reapply", Preconditions.cancelled(3, 4), 2));
        // 只约束前后关系，不把契约的示例数字变成固定 +1 或初始值协议。
        assertDoesNotThrow(() -> origin("reapply", Preconditions.cancelled(2, 4), 5));
    }

    @Test
    void associationCannotReferToAnotherRecordRoundOrRequest() {
        var current = current(1, 1, EFFECTIVE);
        var origin = origin("first", Preconditions.absent(), 1);
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "other", Preconditions.absent(), current, null,
                new CreationIntent("first", Preconditions.absent(), 99, 1)));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "other", Preconditions.absent(), current, null, origin("first", Preconditions.absent(), 2)));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "old", Preconditions.absent(), current,
                new CreationIntent("old", Preconditions.absent(), 99, 1), origin));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "old", Preconditions.absent(), current, origin("old", Preconditions.absent(), 2), origin));
        assertThrows(IllegalArgumentException.class, () -> facts(activity(false, false, 2), BEFORE,
                "old", Preconditions.absent(), current, origin, origin));
    }

    private RegistrationDecision assertDecision(RegistrationFacts facts, RegistrationDecision.Kind kind,
                                                 Set<RegistrationDecision.Reason> reasons) {
        var decision = policy.decide(facts);
        assertEquals(kind, decision.kind());
        assertEquals(reasons, decision.reasons());
        if (kind != EXISTING && kind != EVENT_CANCELLED) {
            assertTrue(decision.currentResult().isEmpty());
        }
        return decision;
    }

    private static Activity activity(boolean cancelled, boolean closed, int occupied) {
        return new Activity(cancelled, closed, DEADLINE, 3, occupied);
    }

    private static CurrentRegistration current(long round, long version, ParticipationState state) {
        return new CurrentRegistration(42, round, version, state, REGISTERED,
                state == WAITLISTED || state == PROMOTED ? 17L : null);
    }

    private static CreationIntent origin(String key, Preconditions preconditions, long round) {
        return new CreationIntent(key, preconditions, 42, round);
    }

    private static RegistrationFacts facts(Activity activity, Instant now, String key, Preconditions preconditions,
                                            CurrentRegistration current, CreationIntent match, CreationIntent origin) {
        return new RegistrationFacts(activity, now, new Request(key, preconditions), Optional.ofNullable(current),
                Optional.ofNullable(match), Optional.ofNullable(origin));
    }
}
