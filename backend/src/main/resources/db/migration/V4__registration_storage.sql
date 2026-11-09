-- V4 报名最小存储结构。编号和活动 ON DELETE RESTRICT 已由 B 确认。
-- 来源：docs/design/registration-storage-draft.sql；实现基线 7d7d866242bafa72ef13f9ef0c46b4588cda13fc。
-- 必须在真实 V1/V2/V3 后执行；不创建替代账号/活动表，不插入业务数据。
-- 状态/动作编码、128字节requestId、用户删除RESTRICT及索引是C本次物理实现选择，
-- 不是新增团队业务决定；后续修订须追加迁移，不回写已执行V4。
-- UTC DATETIME(3) 依赖调用者截断毫秒以下并显式UTC转换，不依赖数据库默认舍入。
-- 本DDL不实现历史仅追加权限、锁内资格判断、序号分配、重试识别或业务事务。

-- 1. 唯一当前记录：取消后保留，合法重报更新轮次而不是插入第二条。
CREATE TABLE registration_current (
    registration_id BIGINT NOT NULL AUTO_INCREMENT,
    event_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    round_no BIGINT NOT NULL,
    version_no BIGINT NOT NULL,
    state VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    registered_at DATETIME(3) NOT NULL,
    wait_seq BIGINT NULL,
    PRIMARY KEY (registration_id),
    CONSTRAINT uq_reg_current_student_event UNIQUE (event_id, user_id),
    -- 冗余唯一键用于请求关联的复合外键，防止串用户/活动/报名记录。
    CONSTRAINT uq_reg_current_identity UNIQUE (registration_id, event_id, user_id),
    CONSTRAINT uq_reg_current_wait_seq UNIQUE (event_id, wait_seq),
    INDEX ix_reg_current_queue (event_id, state, wait_seq),
    CONSTRAINT fk_reg_current_user FOREIGN KEY (user_id)
        REFERENCES app_user (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_reg_current_event FOREIGN KEY (event_id)
        REFERENCES club_event (event_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT ck_reg_current_numbers CHECK
        (event_id > 0 AND user_id > 0 AND round_no > 0 AND version_no > 0),
    -- 编码提案对应现有内部枚举，不代表最终公共状态已确认。
    CONSTRAINT ck_reg_current_state CHECK (state IN
        ('EFFECTIVE', 'WAITLISTED', 'PROMOTED', 'CANCELLED', 'EVENT_INVALIDATED')
        AND OCTET_LENGTH(state) = OCTET_LENGTH(TRIM(state))),
    CONSTRAINT ck_reg_current_wait CHECK
        ((wait_seq IS NULL OR wait_seq > 0) AND (state <> 'WAITLISTED' OR wait_seq IS NOT NULL))
) ENGINE=InnoDB;

-- wait_seq 是持久键，不是动态展示位置；非候补态可保留旧键供追溯。
-- UNIQUE(event_id,wait_seq) 允许多条 NULL；跨轮次历史序号不靠此唯一键防复用，
-- 必须依赖第4表的持久高水位及同活动锁。序号空洞允许，不回收/重置游标。

-- 2. 追加历史：这里只建立结构，不声称 DDL 已禁止 UPDATE/DELETE。
-- Repository/数据库授权策略须保证仅追加；不设级联删除，不把历史计入占额。
CREATE TABLE registration_history (
    history_id BIGINT NOT NULL AUTO_INCREMENT,
    registration_id BIGINT NOT NULL,
    round_no BIGINT NOT NULL,
    version_after BIGINT NOT NULL,
    action VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    from_state VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    to_state VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    occurred_at DATETIME(3) NOT NULL,
    operator_user_id BIGINT NULL,
    wait_seq BIGINT NULL,
    reason TEXT NULL,
    PRIMARY KEY (history_id),
    INDEX ix_reg_history_round (registration_id, round_no, history_id),
    CONSTRAINT fk_reg_history_current FOREIGN KEY (registration_id)
        REFERENCES registration_current (registration_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_reg_history_operator FOREIGN KEY (operator_user_id)
        REFERENCES app_user (user_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT ck_reg_history_numbers CHECK
        (round_no > 0 AND version_after > 0 AND (wait_seq IS NULL OR wait_seq > 0)),
    -- 动作集为提案，后续故事的完整状态机/审计策略不由本表决定。
    CONSTRAINT ck_reg_history_action CHECK (action IN
        ('REGISTER', 'REAPPLY', 'STUDENT_CANCEL', 'PROMOTE', 'EVENT_CANCEL')
        AND OCTET_LENGTH(action) = OCTET_LENGTH(TRIM(action))),
    CONSTRAINT ck_reg_history_from CHECK (from_state IS NULL OR
        (from_state IN ('EFFECTIVE', 'WAITLISTED', 'PROMOTED', 'CANCELLED', 'EVENT_INVALIDATED')
         AND OCTET_LENGTH(from_state) = OCTET_LENGTH(TRIM(from_state)))),
    CONSTRAINT ck_reg_history_to CHECK (to_state IN
        ('EFFECTIVE', 'WAITLISTED', 'PROMOTED', 'CANCELLED', 'EVENT_INVALIDATED')
        AND OCTET_LENGTH(to_state) = OCTET_LENGTH(TRIM(to_state)))
) ENGINE=InnoDB;

-- operator_user_id 可空只为保留系统递补表示空间，具体系统操作者/审计来源需对齐。
-- reason 的公开/内部内容边界及 B 审计引用仍待确认，不直接对外返回整条历史。
-- 未添加 UNIQUE(registration_id,version_after)：每次变更/version与历史行数的
-- 最终对应关系尚待评审；也不使用时间戳作为并列事件的唯一排序键。

-- 3. 仅成功创建轮次的意图关联；不保存 HTTP 回执或旧有效响应。
CREATE TABLE registration_request (
    user_id BIGINT NOT NULL,
    event_id BIGINT NOT NULL,
    action VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    request_id VARBINARY(128) NOT NULL,
    intent_type VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expected_state VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
    expected_round BIGINT NULL,
    expected_version BIGINT NULL,
    registration_id BIGINT NOT NULL,
    success_round BIGINT NOT NULL,
    created_at DATETIME(3) NOT NULL,
    PRIMARY KEY (user_id, event_id, action, request_id),
    CONSTRAINT uq_reg_request_round UNIQUE (registration_id, success_round),
    INDEX ix_reg_request_identity (registration_id, event_id, user_id),
    CONSTRAINT fk_reg_request_identity FOREIGN KEY (registration_id, event_id, user_id)
        REFERENCES registration_current (registration_id, event_id, user_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT ck_reg_request_numbers CHECK (success_round > 0),
    -- 128字节为提案，不是正式客户端要求；二进制精确比较大小写/尾空格。
    -- JDBC 建议按严格 UTF-8 setBytes/getBytes，无截断、trim或大小写转换；
    -- Java仍须拒绝空白requestId，数据库字节长度检查不能代替文本语义校验。
    CONSTRAINT ck_reg_request_id CHECK (OCTET_LENGTH(request_id) BETWEEN 1 AND 128),
    -- REGISTER 是同一报名动作范围，首次/重报由独立意图字段区分，
    -- 不把重报拆成另一action绕过同requestId异参检查。
    CONSTRAINT ck_reg_request_action CHECK
        (action = 'REGISTER' AND OCTET_LENGTH(action) = 8),
    CONSTRAINT ck_reg_request_condition CHECK (
        (intent_type = 'FIRST' AND OCTET_LENGTH(intent_type) = 5
         AND expected_state = 'ABSENT' AND OCTET_LENGTH(expected_state) = 6
         AND expected_round IS NULL AND expected_version IS NULL)
        OR
        (intent_type = 'REAPPLY' AND OCTET_LENGTH(intent_type) = 7
         AND expected_state = 'CANCELLED' AND OCTET_LENGTH(expected_state) = 9
         AND expected_round IS NOT NULL AND expected_version IS NOT NULL
         AND expected_round > 0 AND expected_version > 0 AND expected_round < success_round)
    )
) ENGINE=InnoDB;

-- 不将 success_round 外键绑定当前 round_no：合法重报后旧请求关联仍须保留。
-- 不同requestId匹配本轮创建条件的合法重复：只读返回当前结果，不新增关联。
-- 关联必须与当前记录及历史一起保存；每轮恰有一份关联需要事务服务保证，
-- UNIQUE只保证至多一份，不能强制每条当前记录一定已有对应成功轮次关联。

-- 4. C拥有的每活动高水位；不向B活动表添加C私有计数/序号字段。
CREATE TABLE registration_queue (
    event_id BIGINT NOT NULL,
    last_seq BIGINT NOT NULL DEFAULT 0,
    PRIMARY KEY (event_id),
    CONSTRAINT fk_reg_queue_event FOREIGN KEY (event_id)
        REFERENCES club_event (event_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT ck_reg_queue_seq CHECK (last_seq >= 0)
) ENGINE=InnoDB;

