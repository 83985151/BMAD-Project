package cn.edu.club.registration.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * 报名模块内部事实，不是 HTTP DTO 或活动/身份接口。
 * 调用者须已鉴权，并在同一活动锁下读取同用户、同活动、同报名动作的数据。
 * 本类型不验证身份、获取时间、查询数据或维护锁。
 */
public record RegistrationFacts(
        Activity activity,
        Instant now,
        Request request,
        Optional<CurrentRegistration> current,
        Optional<CreationIntent> matchingRequest,
        Optional<CreationIntent> currentCreation) {

    public RegistrationFacts {
        Objects.requireNonNull(activity, "activity");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(matchingRequest, "matchingRequest");
        Objects.requireNonNull(currentCreation, "currentCreation");
        if (current.isEmpty()) {
            if (currentCreation.isPresent() || matchingRequest.isPresent()) {
                throw new IllegalArgumentException("请求关联不能缺失其当前报名记录");
            }
        } else {
            CurrentRegistration registration = current.get();
            CreationIntent origin = currentCreation.orElseThrow(
                    () -> new IllegalArgumentException("必须提供本轮成功创建意图"));
            if (origin.registrationId() != registration.id() || origin.round() != registration.round()) {
                throw new IllegalArgumentException("本轮创建意图与当前记录不一致");
            }
            if (registration.state() == ParticipationState.EVENT_INVALIDATED && !activity.cancelled()) {
                throw new IllegalArgumentException("活动失效记录不能作为未取消活动的事实");
            }
            if (matchingRequest.isPresent()) {
                CreationIntent matched = matchingRequest.get();
                if (!matched.requestId().equals(request.requestId())
                        || matched.registrationId() != registration.id()
                        || matched.round() > registration.round()
                        || (matched.round() == registration.round() && !matched.equals(origin))) {
                    throw new IllegalArgumentException("已匹配的请求关联与当前事实不一致");
                }
            } else if (origin.requestId().equals(request.requestId())) {
                throw new IllegalArgumentException("本轮原请求不能遗漏其请求关联");
            }
        }
    }

    /** 仅包含本次范围内的活动事实；其他生命周期/停用资格由调用层先处理。 */
    public record Activity(boolean cancelled, boolean closed, Instant deadline, int capacity, int occupied, Instant registrationStartsAt) {
        public Activity(boolean cancelled, boolean closed, Instant deadline, int capacity, int occupied) {
            this(cancelled, closed, deadline, capacity, occupied, null);
        }
        public Activity {
            Objects.requireNonNull(deadline, "deadline");
            if (capacity <= 0 || occupied < 0 || occupied > capacity) {
                throw new IllegalArgumentException("容量必须为正，占额应在零与容量之间");
            }
        }
    }

    public enum ExpectedState { ABSENT, CANCELLED }

    /** CANCELLED 仅表示观察到学生主动取消；不表示目标状态。内部命名不是最终协议。 */
    public record Preconditions(ExpectedState state, Long round, Long version) {
        public Preconditions {
            Objects.requireNonNull(state, "state");
            if (state == ExpectedState.ABSENT) {
                if (round != null || version != null) {
                    throw new IllegalArgumentException("首次不存在条件不携带轮次/版本");
                }
            } else if (round == null || version == null || round <= 0 || version <= 0) {
                throw new IllegalArgumentException("重报必须携带正数取消轮次及版本");
            }
        }

        public static Preconditions absent() {
            return new Preconditions(ExpectedState.ABSENT, null, null);
        }

        public static Preconditions cancelled(long round, long version) {
            return new Preconditions(ExpectedState.CANCELLED, round, version);
        }
    }

    public record Request(String requestId, Preconditions preconditions) {
        public Request {
            requireRequestId(requestId);
            Objects.requireNonNull(preconditions, "preconditions");
        }
    }

    /** 当前记录快照，不是旧成功回执。候补键不等于动态展示位置。 */
    public record CurrentRegistration(long id, long round, long version, ParticipationState state,
                                      Instant registeredAt, Long waitOrder) {
        public CurrentRegistration {
            if (id <= 0 || round <= 0 || version <= 0) {
                throw new IllegalArgumentException("当前记录标识、轮次、版本必须为正");
            }
            Objects.requireNonNull(state, "state");
            Objects.requireNonNull(registeredAt, "registeredAt");
            if ((waitOrder != null && waitOrder <= 0)
                    || (state == ParticipationState.WAITLISTED && waitOrder == null)) {
                throw new IllegalArgumentException("候补必须有正数持久序号");
            }
        }

        public boolean participating() {
            return state == ParticipationState.EFFECTIVE || state == ParticipationState.WAITLISTED
                    || state == ParticipationState.PROMOTED;
        }
    }

    public enum ParticipationState { EFFECTIVE, WAITLISTED, PROMOTED, CANCELLED, EVENT_INVALIDATED, ADMIN_CANCELLED }

    /** 仅保存成功创建意图；不在这里规定持久轮次的起始值或递增算法。 */
    public record CreationIntent(String requestId, Preconditions preconditions, long registrationId, long round) {
        public CreationIntent {
            requireRequestId(requestId);
            Objects.requireNonNull(preconditions, "preconditions");
            if (registrationId <= 0 || round <= 0) {
                throw new IllegalArgumentException("成功记录标识和轮次必须为正");
            }
            if (preconditions.state() == ExpectedState.CANCELLED && preconditions.round() >= round) {
                throw new IllegalArgumentException("重报的取消来源轮次必须早于成功轮次");
            }
        }
    }

    private static void requireRequestId(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            throw new IllegalArgumentException("requestId 不能为空");
        }
    }
}
