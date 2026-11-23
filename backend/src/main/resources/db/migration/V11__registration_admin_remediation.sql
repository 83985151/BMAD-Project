-- B在PR76分配V11；仅追加，不回写V1–V10。
ALTER TABLE registration_current DROP CHECK ck_reg_current_state,
 ADD CONSTRAINT ck_reg_current_state CHECK(state IN ('EFFECTIVE','WAITLISTED','PROMOTED','CANCELLED','EVENT_INVALIDATED','ADMIN_CANCELLED') AND OCTET_LENGTH(state)=OCTET_LENGTH(TRIM(state)));
ALTER TABLE registration_history DROP CHECK ck_reg_history_action, DROP CHECK ck_reg_history_from, DROP CHECK ck_reg_history_to,
 DROP CHECK ck_reg_history_trigger, DROP CHECK ck_reg_history_structured_promotion,
 ADD CONSTRAINT ck_reg_history_action CHECK(action IN ('REGISTER','REAPPLY','STUDENT_CANCEL','PROMOTE','EVENT_CANCEL','ADMIN_CANCEL') AND OCTET_LENGTH(action)=OCTET_LENGTH(TRIM(action))),
 ADD CONSTRAINT ck_reg_history_from CHECK(from_state IS NULL OR (from_state IN ('EFFECTIVE','WAITLISTED','PROMOTED','CANCELLED','EVENT_INVALIDATED','ADMIN_CANCELLED') AND OCTET_LENGTH(from_state)=OCTET_LENGTH(TRIM(from_state)))),
 ADD CONSTRAINT ck_reg_history_to CHECK(to_state IN ('EFFECTIVE','WAITLISTED','PROMOTED','CANCELLED','EVENT_INVALIDATED','ADMIN_CANCELLED') AND OCTET_LENGTH(to_state)=OCTET_LENGTH(TRIM(to_state))),
 ADD CONSTRAINT ck_reg_history_trigger CHECK(trigger_source IS NULL OR (trigger_source IN ('CAPACITY_INCREASE','STUDENT_CANCEL','ADMIN_CANCEL') AND OCTET_LENGTH(trigger_source)=OCTET_LENGTH(TRIM(trigger_source)))),
 ADD CONSTRAINT ck_reg_history_structured_promotion CHECK((executor_type IS NULL AND trigger_source IS NULL) OR(action='PROMOTE' AND executor_type IS NOT NULL AND executor_type='SYSTEM' AND trigger_source IS NOT NULL AND trigger_source IN ('CAPACITY_INCREASE','STUDENT_CANCEL','ADMIN_CANCEL') AND operator_user_id IS NOT NULL));
CREATE TABLE registration_admin_remediation (
 remediation_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
 actor_user_id BIGINT NOT NULL, request_id VARBINARY(128) NOT NULL,
 event_id BIGINT NOT NULL, registration_id BIGINT NOT NULL,
 expected_round BIGINT NOT NULL, expected_version BIGINT NOT NULL, version_after BIGINT NOT NULL,
 from_state VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 to_state VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 abnormal_type VARCHAR(32) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
 reason_normalized TEXT NOT NULL, completed_at DATETIME(3) NOT NULL, cancel_history_id BIGINT NOT NULL,
 UNIQUE KEY uq_admin_remediation_request(actor_user_id,request_id),
 UNIQUE KEY uq_admin_remediation_history(cancel_history_id),
 INDEX ix_admin_remediation_event(event_id,remediation_id),
 CONSTRAINT fk_admin_remediation_actor FOREIGN KEY(actor_user_id) REFERENCES app_user(user_id),
 CONSTRAINT fk_admin_remediation_registration FOREIGN KEY(registration_id) REFERENCES registration_current(registration_id),
 CONSTRAINT fk_admin_remediation_event FOREIGN KEY(event_id) REFERENCES club_event(event_id),
 CONSTRAINT fk_admin_remediation_history FOREIGN KEY(cancel_history_id) REFERENCES registration_history(history_id),
 CONSTRAINT ck_admin_remediation_numbers CHECK(expected_round>0 AND expected_version>0 AND expected_version<9223372036854775807 AND version_after=expected_version+1),
 CONSTRAINT ck_admin_remediation_state CHECK(from_state IN ('EFFECTIVE','PROMOTED','WAITLISTED') AND to_state='ADMIN_CANCELLED'),
 CONSTRAINT ck_admin_remediation_type CHECK(abnormal_type='MANUAL_POLICY_VIOLATION'),
 CONSTRAINT ck_admin_remediation_reason CHECK(CHAR_LENGTH(reason_normalized) BETWEEN 1 AND 1000),
 CONSTRAINT ck_admin_remediation_request CHECK(OCTET_LENGTH(request_id) BETWEEN 1 AND 128)
) ENGINE=InnoDB;
