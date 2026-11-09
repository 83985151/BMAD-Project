-- 报名存储评审草稿，2026-11-09，C 卢怡庭；未执行，不是 Flyway 迁移。
-- 代码/契约来源：main ba0faeb648a0ad98f344574db965c821f531c501 的
-- docs/design/registration-contract.md §4/5、RegistrationFacts/DecisionPolicy；
-- BR-05/06/07、故事3.1 AC-1/2/3/7。
-- 活动引用来源：origin/pr/9 bf89df1aaf1f1562b48bdf1b40f2ff7696f4ab87 的
-- backend/src/main/resources/db/migration/V3__event_registration_access.sql。
-- 该 PR 的 club_event 不在本分支代码中；本文件不创建替代活动/账号表。
-- 前置条件：真实 app_user（V2）与真实 club_event（PR#9）已经建立。
-- 迁移编号、合并/执行依赖顺序等待 B 确认，本文件未分配编号。
-- 所有表名、状态/动作/意图编码、长度、索引及物理类型均为 C 提案，待评审。
-- 下文显式 RESTRICT 是保留历史的建议，不是已确认的活动/用户删除策略。
-- 正式迁移前须与 B 确认删除策略；不使用 CASCADE 默默清除报名历史。
-- 时间提案：UTC DATETIME(3)，Java Instant 先截断毫秒以下，再显式 UTC 转换。
-- 不设 NOW()/本地时区默认值；JDBC 读取 LocalDateTime 后显式转 UTC Instant。
-- DATETIME(3) 本身不能强制 UTC；输入精度截断与 JDBC/连接配置须真实验证。
-- C 已独立复现 PR#8 9b8f168：9项数据库及3项MVC通过，仅为数据库准备证据。
-- 本草稿未通过数据库语法/迁移/约束实测，不是报名/NFR通过证据。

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

-- 事务服务/JDBC需要落实（本草稿不执行）：
-- 1. 鉴权后开非只读READ_COMMITTED外层事务，先经B服务锁真实club_event，
--    再读取权威时间、当前记录、同请求关联、本轮创建来源及最新占额。
-- 2. 同键异参拒绝；合法同轮/不同标识重复只读；主动取消/跨轮次旧请求过期；
--    活动取消不得回放旧有效成功，未决组合沿用内部待确认结果。
-- 3. 首次INSERT当前记录取JDBC生成键；重报更新同一记录。历史和成功请求关联
--    同事务写入。UPDATE需检查预期round/version及影响行数，失败整体回滚。
-- 4. 仅新入候补分配序号：活动锁内按需初始化游标，读取/递增last_seq，
--    检查BIGINT溢出，与候补/历史/关联一起提交；不同请求重试不递增游标。
--    last_seq不低于所有已分配序号、不得重用旧号是跨表/跨历史约束，
--    本DDL的CHECK不能证明，须由事务实现与真实MySQL测试验证。
-- 5. 人数 COUNT 只含当前EFFECTIVE/PROMOTED；队列只含当前WAITLISTED，
--    ORDER BY wait_seq；动态位置为当前更小序号候补数+1。最终编码定稿后改映射。
-- 6. 不在触发器中实现业务状态机，不以唯一键代替共同活动锁。
--
-- 待确认清单：
-- B：正式迁移编号、PR#9活动结构合并/执行顺序、活动/用户删除与保留策略，
--    共同数据源/事务管理器、锁顺序/超时、UTC写入及JDBC转换。
-- C提案交A评审并按影响与B对齐：表列命名、最终状态/动作编码、requestId的
--    128字节上限及UTF-8比较、轮次/version起始/递增方案、历史/审计来源、索引。
-- 后续验证：真实V1/V2/V3之后升级、约束负例、同用户活动重复、串用户/活动
--    关联拒绝、同轮关联重复、UTC毫秒读写、失败原子回滚、序号分配与重报，
--    并分别验证DDL/数据库权限是否满足历史仅追加和关联长期保留。
