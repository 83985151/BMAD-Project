-- B在PR60分配V10，仅新增成功取消receipt，不回写V1–V9或回填旧请求。
CREATE TABLE registration_cancellation_request (
    user_id BIGINT NOT NULL,
    request_id VARBINARY(128) NOT NULL,
    event_id BIGINT NOT NULL,
    registration_id BIGINT NOT NULL,
    expected_round BIGINT NOT NULL,
    expected_version BIGINT NOT NULL,
    reason_normalized TEXT NULL,
    cancelled_version BIGINT NOT NULL,
    cancel_history_id BIGINT NOT NULL,
    completed_at DATETIME(3) NOT NULL,
    PRIMARY KEY (user_id, request_id),
    CONSTRAINT uq_cancel_request_round UNIQUE (registration_id, expected_round),
    CONSTRAINT uq_cancel_request_history UNIQUE (cancel_history_id),
    INDEX ix_cancel_request_identity (registration_id, event_id, user_id),
    CONSTRAINT fk_cancel_request_identity FOREIGN KEY (registration_id, event_id, user_id)
        REFERENCES registration_current (registration_id, event_id, user_id)
        ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT fk_cancel_request_history FOREIGN KEY (cancel_history_id)
        REFERENCES registration_history (history_id) ON DELETE RESTRICT ON UPDATE RESTRICT,
    CONSTRAINT ck_cancel_request_numbers CHECK
        (user_id > 0 AND event_id > 0 AND registration_id > 0 AND expected_round > 0
         AND expected_version > 0 AND expected_version < 9223372036854775807
         AND cancelled_version > expected_version AND cancelled_version - expected_version = 1
         AND cancel_history_id > 0),
    CONSTRAINT ck_cancel_request_id CHECK (OCTET_LENGTH(request_id) BETWEEN 1 AND 128),
    CONSTRAINT ck_cancel_request_reason CHECK
        (reason_normalized IS NULL OR CHAR_LENGTH(reason_normalized) BETWEEN 1 AND 1000)
) ENGINE=InnoDB;
-- 历史动作/归属/前后状态/轮次版本/原因及时间须由应用同事务写入及读取完整性检查。
-- 单列history外键不宣称保证这些语义；不把旧轮次绑定current.round_no。
