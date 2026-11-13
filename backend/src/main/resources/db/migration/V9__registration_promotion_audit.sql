-- B已分配V9；不回写V1–V8。旧历史保留NULL，不回填虚构主体/来源。
ALTER TABLE registration_history
    ADD COLUMN executor_type VARCHAR(16) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD COLUMN trigger_source VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NULL,
    ADD CONSTRAINT ck_reg_history_executor CHECK (executor_type IS NULL OR (executor_type = 'SYSTEM' AND OCTET_LENGTH(executor_type)=6)),
    ADD CONSTRAINT ck_reg_history_trigger CHECK (trigger_source IS NULL OR
        (trigger_source='CAPACITY_INCREASE' AND OCTET_LENGTH(trigger_source)=17) OR
        (trigger_source='STUDENT_CANCEL' AND OCTET_LENGTH(trigger_source)=14)),
    ADD CONSTRAINT ck_reg_history_structured_promotion CHECK (
        (executor_type IS NULL AND trigger_source IS NULL)
        OR (action = 'PROMOTE' AND executor_type IS NOT NULL AND executor_type = 'SYSTEM'
            AND trigger_source IS NOT NULL AND trigger_source IN ('CAPACITY_INCREASE','STUDENT_CANCEL') AND operator_user_id IS NOT NULL)
    );
-- 两列同时NULL是旧历史兼容空间；DDL不能区分旧行与新行。
-- 新PROMOTE路径由容量服务强制写入SYSTEM/来源/真实触发者，不允许降级为NULL。
