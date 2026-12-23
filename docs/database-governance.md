# 数据库结构与迁移治理

核对日期：2026-09-10。仅检查仓库SQL、实体和Mapper；未连接或修改真实数据库，未执行Flyway迁移。

2026-10-30 限定增量：当前工作树 V0–V31 共32份，已在本轮全新隔离 PG15/pgvector 空库由应用 Flyway 执行并通过真实历史比对；下方 V0–V22、日历内存等属于2026-09-10静态历史，不代表当前状态。没有连接主库，没有更改历史迁移；V31 首页标记表保留但 Dashboard 不再读写，作业完成来自 submission。完整证据与仍开放的 snapshot/生产升级/恢复边界见 [BE-01/02 当前记录](plans/02-backend-integration-plan.md)。

2026-11-08 教学写入增量：新增前向 `V33__teaching_write_receipts.sql`，不修改已有迁移。`teaching_write_receipt` 以 `(actor_id, request_key)` 为主键，保存操作、请求 SHA-256、结果类型/ID及创建时间；actor 外键随合成账号删除级联，结果 ID 刻意不设业务对象外键，避免删除结果后旧请求身份可再次创建。业务结果与收据同事务，重放重新检查当前对象权限。新增15项真实PG集成及既有上传/封面等合计32项通过，具体分层见[后端主计划](plans/02-backend-integration-plan.md)。

同日只读执行 `.local/teaching-core/teaching-write-backend-20261108/verify-existing-history.sh`，现有 owned PG55438 / `learning_core_20261030` 的 V0–V33 共34条历史完整、无baseline/失败、脚本名逐项一致，检查器exit0。`--mode fresh` 在此次只选择“含V0、无baseline”的历史形状；没有重新建空库、执行迁移或运行远端CI。已有检查器不比较CRC checksum，导出的checksum元数据不冒充新一次Flyway validate；V33源文件与打包资源hash一致。证据为同目录 `existing-history-verification.json`、两份历史CSV及检查日志，生产升级/快照恢复仍开放。

## 真实来源与初始化边界

运行主库为PostgreSQL，使用pgvector，Spring datasource是PostgreSQL驱动。MyBatis-Plus实体/Mapper与部分JdbcTemplate构成数据层；Redis承担令牌撤销、OTP限流/缓存和其他缓存用途。

运行迁移目录为 `learning-backend/src/main/resources/db/migration`，已有 **V0–V22共23个版本文件**，包含V0 bootstrap。旧文档“尚无完整baseline”的说法不能继续直接使用；V0存在仍不证明所有空库/存量库路径已通过。

- 空库：应用启动时Flyway可尝试按序运行V0–V22；需要vector扩展权限。这个流程本轮未执行。
- 已有表且无Flyway历史：main baseline-version=0，test=7；必须先核验现有结构并选择正确接入方案，不能直接按任一默认值升级生产库。
- Compose/CI会执行 `db/schema-all.sql` 和 `db/test-data.sql` 引导，再由应用管理迁移。这是另一条初始化路径，需与纯Flyway分别验收。
- `db/schema-all.sql`、`src/main/resources/db/schema-complete.sql` 是派生快照；`db/schema.sql`、`src/test/resources/schema.sql` 是旧参考。不能用快照覆盖已有数据库。
- `SchemaUpgradeRunner`默认关闭；其注释“未接入Flyway前”属于历史兼容说明，不能视为当前主迁移机制。

## 核对结论

- CREATE TABLE静态索引共57个不同表名；显式@TableName均有迁移建表来源。
- 这只证明“表名有出处”，**不证明Entity/DTO的全部字段类型、真实库索引、实际外键均一致**。实际库需要只读schema导出和升级测试。
- document在V5与V18重复CREATE IF NOT EXISTS，字段长度、非空与删除策略不同；V18不会自动改写V5创建的表。
- document_chunk和document_chunk_embedding未发现主Java源码引用；DocumentRagService和qa_chunk属于当前RAG主路径。保留表不直接计为已实现业务。
- 日历事件没有对应表，CalendarController只使用内存HashMap；这是已确认持久化缺口。
- V20记忆有scope/status CHECK与来源SET NULL；user_id/course_id未全部由数据库外键约束，服务授权和清理一致性仍需验证。
- V22资产有用户幂等键/duplicate hash唯一索引与来源删除触发器；source_session_id/turn_id保留快照关联，不因没有来源外键就自动认定缺陷。

## 核心关系

users → course.teacher_id；course → section/resource/enroll；classroom → class_member；assignment → submission/assignment_audit；quiz → quiz_question/quiz_attempt；peer_review_task → assignment/result；document → qa_chunk的来源标识；assistant session → message/turn → activity，memory/usage与saved_asset保留相应来源及作用域。

## 表与核心字段索引

字段摘自第一份CREATE语句，后续ALTER见迁移原文。此表是源码定位，不是实时数据库schema。类型、默认值、主外键与索引的最终定义以全部版本合成结果为准。

| 表 | 关键字段（最多12个） | 建表来源 | 显式实体或使用路径 |
| --- | --- | --- | --- |
| `users` | id, email, phone, username, password_hash, role, nickname, avatar, created_at | V0__bootstrap_core_schema.sql | User.java |
| `admin_user_status` | user_id, enabled, updated_at | V0__bootstrap_core_schema.sql | AdminUserStatus.java |
| `course` | id, title, description, cover, tags, teacher_id, status, view_count, enroll_count, created_at | V0__bootstrap_core_schema.sql | Course.java |
| `section` | id, course_id, title, sort, created_at | V0__bootstrap_core_schema.sql | Section.java |
| `resource` | id, course_id, section_id, type, url, size, created_at | V0__bootstrap_core_schema.sql | Resource.java |
| `classroom` | id, name, code, description, teacher_id, created_at | V0__bootstrap_core_schema.sql | Classroom.java |
| `class_member` | id, class_id, user_id, role, joined_at | V0__bootstrap_core_schema.sql | ClassMember.java |
| `enroll` | id, user_id, course_id, created_at | V0__bootstrap_core_schema.sql | Enroll.java |
| `favorite` | id, user_id, course_id, created_at | V0__bootstrap_core_schema.sql | Favorite.java |
| `progress` | id, user_id, course_id, section_id, progress, last_learn_at | V0__bootstrap_core_schema.sql | Progress.java |
| `study_session` | id, user_id, course_id, section_id, resource_id, source, status, start_at, end_at, duration_seconds, created_at, updated_at | V0__bootstrap_core_schema.sql | StudySession.java |
| `assignment` | id, course_id, class_id, title, description, deadline, created_at | V0__bootstrap_core_schema.sql | Assignment.java |
| `submission` | id, assignment_id, user_id, content, attachment, score, ai_comment, created_at, graded_at | V0__bootstrap_core_schema.sql | Submission.java |
| `notice` | id, title, content, created_at, created_by | V0__bootstrap_core_schema.sql | Notice.java |
| `comment` | id, course_id, user_id, content, created_at | V0__bootstrap_core_schema.sql | Comment.java |
| `course_rating` | id, course_id, user_id, score, created_at, updated_at | V0__bootstrap_core_schema.sql | CourseRating.java |
| `course_ai_profile` | id, course_id, enabled, persona_name, persona_description, tone, expertise_level, friendliness_level, citation_preference, knowledge_outline, response_guidelines, sample_questions | V0__bootstrap_core_schema.sql | CourseAiProfile.java |
| `ai_rerank_metric` | id, teacher_id, scene, status, candidate_count, returned_count, adopted, created_at | V0__bootstrap_core_schema.sql | AiRerankMetric.java |
| `assignment_audit` | id, assignment_id, submission_id, operator_id, action, source, before_score, after_score, before_state, after_state, message, ai_used | V0__bootstrap_core_schema.sql | AssignmentAudit.java |
| `class_activity_log` | id, class_id, course_id, user_id, activity_type, title, summary, payload, importance, occurred_at, created_at | V0__bootstrap_core_schema.sql | ClassActivityLog.java |
| `teacher_profile` | id, user_id, total_classes, total_learners, avg_grading_delay_hours, active_classrooms_30d, ai_review_sessions, response_median_minutes, satisfaction_score, last_active_at, teaching_style, focus_tags | V0__bootstrap_core_schema.sql | TeacherProfile.java |
| `user_profile` | id, user_id, total_study_seconds, completed_courses, weekly_study_seconds, monthly_study_seconds, active_days_7d, active_days_30d, completion_rate, consistency_score, streak_days, last_active_at | V0__bootstrap_core_schema.sql | UserProfile.java |
| `learning_path` | id, user_id, course_id, path_type, path_data, total_points, completed_points, ai_reason, ai_confidence, status, started_at, completed_at | V0__bootstrap_core_schema.sql | LearningPath.java |
| `learning_path_progress` | id, path_id, knowledge_point_id, section_id, status, score, time_spent_seconds, completed_at, created_at, version | V0__bootstrap_core_schema.sql；V32__learning_path_progress_version.sql新增version | LearningPathProgress.java |
| `comment_like` | id, comment_id, user_id, created_at | V1__fix_audit_and_comment_like.sql | CommentLike.java |
| `admin_settings` | id, platform_name, description, contact_email, allow_registration, enable_ai, maintenance_mode, updated_at, updated_by | V3__add_admin_settings.sql | AdminSettings.java |
| `ai_assistant_session` | id, user_id, course_id, title, created_at, updated_at | V4__add_ai_assistant_sessions.sql | AssistantSession.java |
| `ai_assistant_message` | id, session_id, role, content, created_at | V4__add_ai_assistant_sessions.sql | AssistantSessionMessage.java |
| `document` | id, user_id, course_id, class_id, visibility, file_name, file_type, file_url, file_path, status, chunk_count, upload_time | V5__add_rag_and_knowledge_runtime.sql, V18__add_demo_runtime_tables.sql | JdbcTemplate/直接SQL |
| `qa_chunk` | id, source, owner_id, course_id, class_id, visibility, content, embedding, meta, created_at, updated_at | V5__add_rag_and_knowledge_runtime.sql | JdbcTemplate/直接SQL |
| `knowledge_point` | id, section_id, course_id, name, description, difficulty, prerequisites, estimated_minutes, tags, sort, created_at | V5__add_rag_and_knowledge_runtime.sql | KnowledgePoint.java |
| `knowledge_entity` | id, course_id, section_id, resource_id, name, type, description, importance, embedding, embedding_vector, created_at, updated_at | V5__add_rag_and_knowledge_runtime.sql | KnowledgeEntity.java |
| `knowledge_relation` | id, source_id, target_id, relation_type, strength, created_at | V5__add_rag_and_knowledge_runtime.sql | KnowledgeRelation.java |
| `direct_message` | id, sender_id, receiver_id, content, is_read, created_at | V9__direct_message.sql | DirectMessage.java |
| `peer_review_task` | id, assignment_id, peer_count, rubric, max_score, status, created_by, created_at | V10__peer_review.sql | PeerReviewTask.java |
| `peer_review_assignment` | id, task_id, reviewer_id, submission_id | V10__peer_review.sql | PeerReviewAssignment.java |
| `peer_review_result` | id, task_id, reviewer_id, submission_id, score, comment, submitted_at | V10__peer_review.sql | PeerReviewResult.java |
| `quiz` | id, course_id, class_id, title, description, duration_minutes, start_at, end_at, status, shuffle_questions, created_by, created_at | V11__quiz.sql | Quiz.java |
| `quiz_question` | id, quiz_id, type, content, options, answer, score, sort | V11__quiz.sql | QuizQuestion.java |
| `quiz_attempt` | id, quiz_id, user_id, answers, score, status, started_at, submitted_at | V11__quiz.sql | QuizAttempt.java |
| `knowledge_mastery` | id, user_id, course_id, section_id, knowledge_point_id, mastery_score, study_seconds, correct_count, wrong_count, review_count, last_source, last_event_at | V12__add_knowledge_mastery.sql | KnowledgeMastery.java |
| `knowledge_mastery_event` | id, user_id, course_id, section_id, knowledge_point_id, source_type, source_id, delta_score, payload, event_time, created_at | V12__add_knowledge_mastery.sql | KnowledgeMasteryEvent.java |
| `innovation_metric_event` | id, teacher_id, user_id, course_id, feature_key, event_type, created_at | V14__add_innovation_metric_event.sql | InnovationMetricEvent.java |
| `knowledge_asset` | id, owner_id, course_id, class_id, section_id, resource_id, podcast_id, asset_kind, title, content_type, source_url, file_path | V15__add_multimodal_knowledge_asset.sql | KnowledgeAsset.java |
| `notification` | id, user_id, type, title, content, link, is_read, created_at, read_at | V17__add_notification_table.sql | Notification.java |
| `podcast` | id, user_id, course_id, section_id, title, script, audio_url, status, duration_seconds, review_comment, reviewed_at, created_at | V18__add_demo_runtime_tables.sql | JdbcTemplate/直接SQL |
| `achievement` | id, code, name, description, icon, category, threshold, rarity, points | V18__add_demo_runtime_tables.sql | Achievement.java |
| `user_achievement` | id, user_id, achievement_id, progress, unlocked, unlocked_at | V18__add_demo_runtime_tables.sql | UserAchievement.java |
| `wrong_question` | id, user_id, course_id, assignment_id, question_content, correct_answer, user_answer, explanation, mastered, review_count, created_at, last_reviewed_at | V18__add_demo_runtime_tables.sql | WrongQuestion.java |
| `video_progress` | id, user_id, resource_id, course_id, play_position, duration, completed, updated_at | V18__add_demo_runtime_tables.sql | VideoProgress.java |
| `document_chunk` | id, document_id, chunk_index, page_no, content | V18__add_demo_runtime_tables.sql | 兼容保留，主Java未发现引用 |
| `document_chunk_embedding` | id, chunk_id, embedding, subject, grade, tags | V18__add_demo_runtime_tables.sql | 兼容保留，主Java未发现引用 |
| `ai_assistant_memory` | id, user_id, course_id, scope_type, status, content, source_session_id, source_message_id, source_turn_id, use_count, last_used_at, created_at | V20__add_ai_assistant_memory.sql | AssistantMemory.java |
| `ai_assistant_memory_usage` | id, memory_id, user_id, course_id, session_id, turn_id, activity_type, used_at | V20__add_ai_assistant_memory.sql | AssistantMemoryUsage.java |
| `ai_assistant_turn` | id, session_id, request_id, status, question, answer, result_payload, failure_code, created_at, updated_at, completed_at | V21__add_ai_assistant_turn_activity.sql | AssistantTurn.java |
| `ai_assistant_activity` | id, turn_id, sequence, attempt, type, status, summary, duration_ms, source_count, failure_code, created_at, updated_at | V21__add_ai_assistant_turn_activity.sql | AssistantActivity.java |
| `ai_assistant_saved_asset` | id, user_id, course_id, source_session_id, source_turn_id, source_request_id, source_capability, kind, status, title, selected_text, source_deleted | V22__add_assistant_saved_assets.sql | AssistantSavedAsset.java |

## Redis与状态存储

`TokenService`使用 `jwt:blacklist:`；`RedisOtpStore`使用 `otp:`、`otp:rate:` 和 `otp:rate-ip:`，并设置TTL。实际TTL由配置和代码决定。本轮未读取真实Redis键值。内存降级不等于多实例一致性保证。

## 后续验证

1. 只读导出目标测试库schema/version与迁移历史，对照57表和实体字段。
2. 在明确可销毁的隔离库演练空库与存量升级，记录版本、DDL差异、失败回滚。
3. 检查关键唯一约束、外键、删除链与JSONB/向量类型；验证assistant CAS、幂等和删除保留。
4. 生产变更必须遵守备份、迁移审批和回滚边界；本轮没有获得数据库写入授权，未执行这些步骤。

2026-11-06 数据库治理合同本轮未更改；BE-02 Dashboard与BE-06真实Redis/昵称故障链使用owned `learning_core_20261030` 隔离库及合成账号，并逐项执行回读与恢复。具体命令、快照身份和范围见[后端主计划](plans/02-backend-integration-plan.md)及[执行台账](plans/ui-redesign/execution-ledger.md)。未操作主库，生产升级/快照恢复和远端PG16仍未验。
