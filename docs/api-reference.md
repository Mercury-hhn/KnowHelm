# API 参考（当前源码）

核对日期：2026-09-10。真实服务端未启动，以下是静态 Controller 合同，不是运行时 OpenAPI 导出。

## 约定

- 前端 `src/api/http.js` 默认 baseURL `/api`；拦截器会去掉调用方重复的 `/api/` 前缀，不应误报成 `/api/api`。
- 普通响应为 `ApiResponse<T>`：`code`、`msg`、`data`，成功 `code=0`；业务非零与HTTP状态需分别处理。导出接口可返回文件流，不能统一按JSON处理。
- 前端 Axios 回包的业务数据通常在 `response.data.data`；分页、列表和聚合对象各自遵守对应DTO，不能一律假设 `records`。
- 除显式放行路径外需要 `Authorization: Bearer <token>`。类/方法 `@PreAuthorize` 与 Service 的用户/课程/班级归属共同决定权限；无方法注解不等于匿名放行。
- 后端使用 springdoc 2.6.0；默认端口8080时，预期入口 `/swagger-ui/index.html` 与 `/v3/api-docs`，本轮未访问或验证。需要精确完整DTO时，在授权隔离服务中导出OpenAPI并与源码对照。

## 核心调用合同

| 功能 | Method / Path | 输入/输出要点 | 权限 | 前端调用 |
| --- | --- | --- | --- | --- |
| 密码登录 | POST /api/auth/password/login | PasswordLoginRequest；LoginResponse 含accessToken/refreshToken与过期时间 | 匿名入口，密码/账号状态校验 | authApi.js、Login.vue |
| 刷新 | POST /api/auth/token/refresh | TokenRefreshRequest；新令牌对 | 刷新令牌有效性 | authApi.js、store/auth.js |
| 当前用户 | GET /api/auth/profile | 用户资料 | JWT用户 | store/auth.js |
| 选课 | POST /api/enroll/{courseId} | 路径courseId；成功空data | 当前用户且课程已发布 | CourseDetail.vue |
| 更新进度 | PUT /api/progress | UpdateProgressRequest；courseId/sectionId/progress | 报名且章节属课程 | ResourceStudyDetail.vue |
| 学习会话 | POST /api/study-sessions；PUT /{sessionId}/heartbeat,pause,resume,finish | 请求时间与关联ID；返回session状态 | 用户归属；关联/时间缺口见ISS-07 | hooks/useStudySession.js |
| 测验提交 | PUT /api/quizzes/{id}/submit | 请求体直接为答案Map；QuizAttempt | STUDENT且报名/班级校验 | QuizAttempt.vue |
| 互评提交 | POST /api/peer-review/{taskId}/submit | submissionId/score/comment；PeerReviewResult | 分配到该提交的学生 | student/PeerReviewSubmitPage.vue |
| 助手聊天 | POST /api/ai/assistant/chat | courseId/message/history/sessionId/turnId；answer/sources/evidence/memorySuggestions | STUDENT、报名、会话归属 | assistantApi.js |
| 助手停止 | POST /api/ai/assistant/sessions/{sessionId}/turns/{requestId}/stop | stable requestId；TurnView | 本人会话 | assistantApi.js |
| 保存草稿 | POST /api/ai/assistant/sessions/{sessionId}/saved-assets | Idempotency-Key头 + 保存请求；SavedAssetView | 本人会话/课程/来源；feature开关 | assistantApi.js |
| 记忆状态 | PATCH /api/ai/assistant/memories/{memoryId}/status | `{status}`；建议须走confirm | 当前用户、memory开关 | assistantApi.js |
| 日历事件 | GET/POST /api/calendar/events；DELETE /api/calendar/events/{id} | GET year/month；POST event Map | 当前用户；仅内存存储 | LearningCalendar.vue |
| RAG文件 | POST /api/rag/doc/upload | multipart file/courseId/classId/visibility；documentId/chunkCount/fileUrl/status | 学生仅private；绑定courseId/classId时必须分别已选课/已加入班级；教师有范围校验 | AdminRagPage.vue及RAG入口 |

STOMP经 `/ws` 建连；HTTP握手放行不意味着订阅免鉴权。CONNECT需要JWT，SUBSCRIBE在WebSocketAuthConfig检查订阅对象。真实连接/注销后撤销本轮未验证。

## 全部显式 HTTP 注解索引

以下按核对日静态统计，共 43 个 Controller、303 个 Get/Post/Put/Delete/Patch 映射注解。该统计用于定位源码，不代表所有接口均已端到端验证。HTTP 参数与响应的最终依据为对应 Controller 签名和 DTO。条件 Bean（RAG、邮件等）可能令运行时接口不可用。

### [AiController.java](../learning-backend/src/main/java/com/example/learning/ai/AiController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/ai/assistant/chat` | 第68行 |
| GET | `/api/ai/assistant/features` | 第104行 |
| GET | `/api/ai/assistant/sessions` | 第110行 |
| GET | `/api/ai/assistant/sessions/{sessionId}` | 第116行 |
| GET | `/api/ai/assistant/sessions/{sessionId}/turns` | 第123行 |
| GET | `/api/ai/assistant/sessions/{sessionId}/turns/{requestId}/activities` | 第131行 |
| POST | `/api/ai/assistant/sessions/{sessionId}/turns/{requestId}/stop` | 第141行 |
| POST | `/api/ai/assistant/sessions` | 第150行 |
| PUT | `/api/ai/assistant/sessions/{sessionId}` | 第158行 |
| DELETE | `/api/ai/assistant/sessions/{sessionId}` | 第167行 |
| POST | `/api/ai/assistant/sessions/{sessionId}/saved-assets` | 第174行 |
| GET | `/api/ai/assistant/saved-assets` | 第192行 |
| GET | `/api/ai/assistant/memories` | 第203行 |
| POST | `/api/ai/assistant/memories/suggestions` | 第214行 |
| POST | `/api/ai/assistant/memories/{memoryId}/confirm` | 第222行 |
| PUT | `/api/ai/assistant/memories/{memoryId}` | 第230行 |
| PATCH | `/api/ai/assistant/memories/{memoryId}/status` | 第239行 |
| DELETE | `/api/ai/assistant/memories/{memoryId}` | 第248行 |
| DELETE | `/api/ai/assistant/memories` | 第257行 |
| POST | `/api/ai/quiz/generate` | 第274行 |
| POST | `/api/ai/quiz/mimic` | 第295行 |
| POST | `/api/ai/quiz/validate` | 第309行 |

### [GroundedAnswerController.java](../learning-backend/src/main/java/com/example/learning/ai/controller/GroundedAnswerController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/ai/assistant/grounded-answer` | 第63行 |

### [AuthController.java](../learning-backend/src/main/java/com/example/learning/auth/controller/AuthController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/auth/otp/send` | 第75行 |
| POST | `/api/auth/otp/login` | 第85行 |
| POST | `/api/auth/password/login` | 第98行 |
| POST | `/api/auth/token/refresh` | 第128行 |
| POST | `/api/auth/password/forgot` | 第136行 |
| POST | `/api/auth/password/reset` | 第156行 |
| POST | `/api/auth/logout` | 第183行 |
| POST | `/api/auth/role` | 第208行 |
| PUT | `/api/auth/profile` | 第224行 |
| PUT | `/api/auth/profile/{userId}/nickname` | 第234行 |
| GET | `/api/auth/profile` | 第245行 |

### [AchievementController.java](../learning-backend/src/main/java/com/example/learning/modules/achievement/controller/AchievementController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/achievements/all` | 第40行 |
| GET | `/api/achievements` | 第48行 |
| POST | `/api/achievements/check` | 第56行 |
| POST | `/api/achievements/admin` | 第70行 |
| PUT | `/api/achievements/admin/{id}` | 第76行 |
| DELETE | `/api/achievements/admin/{id}` | 第83行 |

### [AdminBulkImportController.java](../learning-backend/src/main/java/com/example/learning/modules/admin/AdminBulkImportController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/admin/templates/{type}.xlsx` | 第68行 |
| POST | `/api/admin/users/bulk-import` | 第114行 |
| POST | `/api/admin/classes/{classId}/members/bulk-import` | 第149行 |
| POST | `/api/admin/courses/bulk-import` | 第179行 |

### [AdminController.java](../learning-backend/src/main/java/com/example/learning/modules/admin/AdminController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/admin/stats` | 第109行 |
| GET | `/api/admin/dashboard` | 第120行 |
| GET | `/api/admin/users` | 第128行 |
| GET | `/api/admin/logs` | 第161行 |
| GET | `/api/admin/courses` | 第190行 |
| GET | `/api/admin/classes` | 第242行 |
| GET | `/api/admin/settings` | 第267行 |
| PUT | `/api/admin/settings` | 第275行 |
| GET | `/api/admin/notices` | 第285行 |
| POST | `/api/admin/notices` | 第302行 |
| POST | `/api/admin/users` | 第318行 |
| PUT | `/api/admin/users/{id}` | 第334行 |
| PUT | `/api/admin/users/{id}/role` | 第340行 |
| PUT | `/api/admin/users/{id}/status` | 第348行 |
| DELETE | `/api/admin/users/{id}` | 第358行 |
| DELETE | `/api/admin/courses/{id}` | 第365行 |
| DELETE | `/api/admin/classes/{id}` | 第371行 |
| PUT | `/api/admin/notices/{id}` | 第377行 |
| DELETE | `/api/admin/notices/{id}` | 第396行 |

### [AuditController.java](../learning-backend/src/main/java/com/example/learning/modules/audit/AuditController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/admin/audit/activities` | 第40行 |
| GET | `/api/admin/audit/podcasts` | 第54行 |
| POST | `/api/admin/audit/podcasts/{id}/review` | 第65行 |
| GET | `/api/admin/audit/documents` | 第76行 |
| GET | `/api/admin/audit/stats` | 第87行 |

### [CalendarController.java](../learning-backend/src/main/java/com/example/learning/modules/calendar/CalendarController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/calendar/events` | 第24行 |
| POST | `/api/calendar/events` | 第46行 |
| DELETE | `/api/calendar/events/{id}` | 第63行 |

### [ClassActivityLogController.java](../learning-backend/src/main/java/com/example/learning/modules/classroom/controller/ClassActivityLogController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/teach/activity/logs` | 第48行 |

### [ClassroomController.java](../learning-backend/src/main/java/com/example/learning/modules/classroom/controller/ClassroomController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/classes` | 第43行 |
| GET | `/api/classes/teaching` | 第54行 |
| GET | `/api/classes/learning` | 第63行 |
| POST | `/api/classes/join` | 第72行 |
| PUT | `/api/classes/{id}` | 第81行 |
| DELETE | `/api/classes/{id}` | 第93行 |
| GET | `/api/classes/{id}/members` | 第103行 |
| POST | `/api/classes/{classId}/members` | 第113行 |
| DELETE | `/api/classes/{classId}/members/{memberId}` | 第126行 |
| PUT | `/api/classes/{classId}/members/{memberId}/nickname` | 第138行 |

### [CmsController.java](../learning-backend/src/main/java/com/example/learning/modules/cms/controller/CmsController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/courses/{id}/comments` | 第41行 |
| GET | `/api/cms/courses/{id}/comments` | 第53行 |
| POST | `/api/courses/{id}/comments` | 第66行 |
| POST | `/api/cms/courses/{id}/comments` | 第78行 |
| DELETE | `/api/courses/{courseId}/comments/{commentId}` | 第88行 |
| GET | `/api/notices` | 第99行 |
| POST | `/api/notices` | 第108行 |
| GET | `/api/courses/{id}/rating` | 第125行 |
| POST | `/api/courses/{id}/rating` | 第135行 |
| POST | `/api/comments/{commentId}/like` | 第148行 |
| DELETE | `/api/comments/{commentId}/like` | 第157行 |

### [CourseController.java](../learning-backend/src/main/java/com/example/learning/modules/course/controller/CourseController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/courses` | 第73行 |
| GET | `/api/courses/teaching` | 第86行 |
| GET | `/api/courses/{id}` | 第97行 |
| GET | `/api/courses/{id}/sections` | 第120行 |
| POST | `/api/courses` | 第129行 |
| POST | `/api/courses/{id}/clone` | 第144行 |
| POST | `/api/courses/cover` | 第167行 |
| GET | `/api/courses/{id}/ai-profile` | 第183行 |
| PUT | `/api/courses/{id}/ai-profile` | 第193行 |
| DELETE | `/api/courses/{id}/ai-profile` | 第208行 |
| POST | `/api/courses/{id}/ai-profile/sync` | 第219行 |
| PUT | `/api/sections/{id}` | 第231行 |
| DELETE | `/api/sections/{id}` | 第247行 |
| PUT | `/api/courses` | 第260行 |
| DELETE | `/api/courses/{id}` | 第276行 |
| POST | `/api/sections` | 第289行 |
| POST | `/api/resources/upload` | 第305行 |
| POST | `/api/resources/{id}/knowledge/reindex` | 第342行 |
| POST | `/api/resources/{id}/knowledge/transcript` | 第354行 |
| POST | `/api/resources/{id}/knowledge/transcript-file` | 第373行 |
| PUT | `/api/resources/{id}` | 第391行 |
| DELETE | `/api/resources/{id}` | 第407行 |
| GET | `/api/resources` | 第420行 |
| GET | `/api/sections` | 第474行 |

章节编辑 `PUT /api/sections/{id}` 先校验章节当前所属课程的教师归属。可修改标题和排序；`courseId` 可省略或与原课程一致，不允许通过编辑跨课程转移，避免资源、知识资产与章节课程范围不一致。管理员也遵守该关联约束，跨课程迁移尚无独立业务接口。

### [CourseCoverController.java](../learning-backend/src/main/java/com/example/learning/modules/course/controller/CourseCoverController.java)

| Method | Path | 合同 |
| --- | --- | --- |
| POST | `/api/courses/with-cover` | 教师/管理员创建课程并保存封面 |
| PUT | `/api/courses/with-cover` | 课程所属教师/管理员修改课程并替换封面 |

请求为 `multipart/form-data`，包含 `course`（`application/json` 的 Course 对象）与 `file`（非空 PNG/JPEG 文件）。创建忽略传入 ID，修改必须提供 ID；课程名称必填且最多255字，分类使用已有 `tags` 字段。成功返回持久化后的 Course。权限校验先于落盘，课程写入与封面引用在同一事务内完成；回滚补偿新文件，提交后清理旧封面及变体，共享引用继续保留。前端选择图片仅做本地预览，点击保存才上传。已保存原图及 `16x9/4x3/1x1` 变体按原图的课程权限通过 `/files/**` 受控读取。

原 `POST /api/courses/cover` 保留兼容；当前教师课程页使用上述一次保存接口。

### [ExportController.java](../learning-backend/src/main/java/com/example/learning/modules/export/ExportController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/export/student/report` | 第39行 |
| GET | `/api/export/student/analytics` | 第84行 |
| GET | `/api/export/teacher/report` | 第142行 |
| GET | `/api/export/analytics` | 第185行 |

### [KnowledgeGraphController.java](../learning-backend/src/main/java/com/example/learning/modules/knowledge/controller/KnowledgeGraphController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/knowledge-graph/extract` | 第57行 |
| POST | `/api/knowledge-graph/extract/asset` | 第71行 |
| POST | `/api/knowledge-graph/save` | 第98行 |
| GET | `/api/knowledge-graph/data` | 第121行 |
| GET | `/api/knowledge-graph/search` | 第134行 |
| GET | `/api/knowledge-graph/related` | 第149行 |
| POST | `/api/knowledge-graph/qa` | 第179行 |

### [GuidedLearningController.java](../learning-backend/src/main/java/com/example/learning/modules/learn/controller/GuidedLearningController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/guided-learning/knowledge-points` | 第30行 |
| POST | `/api/guided-learning/explanation` | 第42行 |
| POST | `/api/guided-learning/summary` | 第56行 |

### [KnowledgeMasteryController.java](../learning-backend/src/main/java/com/example/learning/modules/learn/controller/KnowledgeMasteryController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/learn/mastery/course/{courseId}` | 第24行 |

### [LearnController.java](../learning-backend/src/main/java/com/example/learning/modules/learn/controller/LearnController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/enroll/{courseId}` | 第41行 |
| DELETE | `/api/enroll/{courseId}` | 第47行 |
| GET | `/api/enroll/{courseId}/status` | 第56行 |
| GET | `/api/enrollments` | 第66行 |
| PUT | `/api/progress` | 第74行 |
| POST | `/api/fav/{courseId}` | 第85行 |
| DELETE | `/api/fav/{courseId}` | 第94行 |
| GET | `/api/learn/video/{resourceId}/progress` | 第105行 |
| POST | `/api/learn/video/{resourceId}/progress` | 第115行 |

### [LearningPathController.java](../learning-backend/src/main/java/com/example/learning/modules/learn/controller/LearningPathController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/learning-paths/course/{courseId}` | 第29行 |
| POST | `/api/learning-paths/course/{courseId}/regenerate` | 第40行 |
| GET | `/api/learning-paths/my` | 第51行 |
| GET | `/api/learning-paths/{pathId}` | 第60行 |
| PUT | `/api/learning-paths/{pathId}/progress` | 第68行 |
| PATCH | `/api/learning-paths/{pathId}/nodes` | 第80行 |

### [StudySessionController.java](../learning-backend/src/main/java/com/example/learning/modules/learn/controller/StudySessionController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/study-sessions` | 第41行 |
| PUT | `/api/study-sessions/{sessionId}/heartbeat` | 第56行 |
| PUT | `/api/study-sessions/{sessionId}/pause` | 第66行 |
| PUT | `/api/study-sessions/{sessionId}/resume` | 第76行 |
| PUT | `/api/study-sessions/{sessionId}/finish` | 第86行 |

### [WrongQuestionController.java](../learning-backend/src/main/java/com/example/learning/modules/learn/controller/WrongQuestionController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/learn/wrong-questions` | 第33行 |
| GET | `/api/learn/wrong-questions/review` | 第45行 |
| POST | `/api/learn/wrong-questions` | 第56行 |
| PUT | `/api/learn/wrong-questions/{id}` | 第74行 |
| DELETE | `/api/learn/wrong-questions/{id}` | 第87行 |
| POST | `/api/learn/wrong-questions/{id}/explain` | 第98行 |
| POST | `/api/learn/wrong-questions/{id}/generate-similar` | 第108行 |
| GET | `/api/learn/wrong-questions/stats` | 第119行 |

### [MessageController.java](../learning-backend/src/main/java/com/example/learning/modules/message/MessageController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/messages` | 第20行 |
| GET | `/api/messages/conversations` | 第27行 |
| GET | `/api/messages/conversation/{peerId}` | 第32行 |
| PUT | `/api/messages/read/{peerId}` | 第41行 |

### [NotificationController.java](../learning-backend/src/main/java/com/example/learning/modules/notification/NotificationController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/notifications/missed` | 第39行 |
| GET | `/api/notifications/history` | 第53行 |
| GET | `/api/notifications/unread-count` | 第65行 |
| PUT | `/api/notifications/{notificationId}/read` | 第82行 |
| PUT | `/api/notifications/read-all` | 第94行 |
| PUT | `/api/notifications/mark-all-read` | 第105行 |
| DELETE | `/api/notifications/clear` | 第114行 |
| DELETE | `/api/notifications/{notificationId}` | 第125行 |

### [PeerReviewController.java](../learning-backend/src/main/java/com/example/learning/modules/peer/PeerReviewController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/assignments/{id}/peer-review/setup` | 第24行 |
| GET | `/api/assignments/{id}/peer-review/my-tasks` | 第42行 |
| GET | `/api/peer-review/my-tasks` | 第48行 |
| POST | `/api/peer-review/{taskId}/submit` | 第54行 |
| GET | `/api/assignments/{id}/peer-review/report` | 第66行 |

### [PodcastController.java](../learning-backend/src/main/java/com/example/learning/modules/podcast/PodcastController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/podcast/generate` | 第37行 |
| POST | `/api/podcast/draft` | 第57行 |
| GET | `/api/podcast/list` | 第79行 |
| GET | `/api/podcast/{id}` | 第91行 |
| DELETE | `/api/podcast/{id}` | 第102行 |
| GET | `/api/podcast/admin/list` | 第114行 |

### [ProfileAdminController.java](../learning-backend/src/main/java/com/example/learning/modules/profile/controller/ProfileAdminController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/admin/profile/refresh/schedule` | 第40行 |
| POST | `/api/admin/profile/refresh/flush` | 第59行 |

### [ProfileController.java](../learning-backend/src/main/java/com/example/learning/modules/profile/controller/ProfileController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/profile/me` | 第30行 |
| GET | `/api/profile/teacher` | 第36行 |
| GET | `/api/profile/teacher/{userId}` | 第42行 |
| GET | `/api/profile/teacher/alerts` | 第47行 |
| POST | `/api/profile/teacher/alerts` | 第53行 |
| POST | `/api/profile/me/refresh` | 第60行 |
| POST | `/api/profile/teacher/refresh` | 第67行 |

### [QuizController.java](../learning-backend/src/main/java/com/example/learning/modules/quiz/QuizController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/quizzes` | 第24行 |
| POST | `/api/quizzes/drafts` | `QuizController.createDraft`：测验及题目一次保存为草稿 |
| POST | `/api/quizzes/{id}/questions` | 第30行 |
| POST | `/api/quizzes/{id}/publish` | 第39行 |
| GET | `/api/quizzes/{id}` | 第45行 |
| GET | `/api/quizzes/course/{courseId}` | 第51行 |
| POST | `/api/quizzes/{id}/start` | 第57行 |
| PUT | `/api/quizzes/{id}/submit` | 第63行 |
| GET | `/api/quizzes/{id}/results` | 第72行 |

`POST /api/quizzes/drafts` 仅教师/管理员可调用，请求为 `{ "quiz": { "courseId": ..., "title": ..., "durationMinutes": ... }, "questions": [...] }`。标题必填且最多255字，题目至少一项；题目字段沿用 `type/content/options/answer/score`，`answer` 可使用既有JSON格式。创建和题目写入在同一事务中，失败全部回滚，成功返回 `DRAFT` 状态的Quiz，需另行人工发布。

两种测验创建接口均核验课程归属；如带 `classId`，班级必须存在且属于当前教师（管理员可跨教师）；如带 `sectionId`，章节必须属于当前课程。当前数据模型未直接关联班级与课程，学生班级访问规则沿用现有合同。

教师出题页按章节生成时保留同课程的来源章节；PDF仿题不虚构章节。单选/判断答案转换为选项字母，填空/简答存为主观题，默认每题10分，均需教师检查。模拟或未确认来源的生成结果在页面仅供预览，不可保存为草稿。单题复核请求使用 `stem` 和文字 `answer`，反馈来自响应的 `message`。

### [KnowledgeAssetController.java](../learning-backend/src/main/java/com/example/learning/modules/rag/controller/KnowledgeAssetController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/knowledge-assets` | 第27行 |

### [RagController.java](../learning-backend/src/main/java/com/example/learning/modules/rag/RagController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/rag/ingest` | 第62行 |
| POST | `/api/rag/doc/upload` | 第86行 |
| POST | `/api/rag/doc/{id}/reindex` | 第115行 |
| DELETE | `/api/rag/doc/{id}` | 第136行 |
| POST | `/api/rag/ingest/raw` | 第152行 |
| POST | `/api/rag/purge` | 第176行 |
| GET | `/api/rag/status` | 第193行 |
| POST | `/api/rag/rebuild` | 第210行 |
| GET | `/api/rag/documents` | 第230行 |
| GET | `/api/rag/search` | 第247行 |

### [RecommendController.java](../learning-backend/src/main/java/com/example/learning/modules/recommend/controller/RecommendController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/recommend/home` | 第40行 |
| POST | `/api/ai/recommend/rerank` | 第52行 |

### [ReportTriggerController.java](../learning-backend/src/main/java/com/example/learning/modules/report/ReportTriggerController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/reports/send-now` | 第32行 |

### [StatsController.java](../learning-backend/src/main/java/com/example/learning/modules/stats/controller/StatsController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/stats/my` | 第97行 |
| GET | `/api/stats/course/{id}` | 第105行 |
| GET | `/api/stats/courses` | 第113行 |
| GET | `/api/stats/student/dashboard` | 第122行 |
| GET | `/api/stats/overview` | 第131行 |
| GET | `/api/stats/teacher/dashboard` | 第148行 |
| GET | `/api/stats/teacher/report` | 第157行 |
| GET | `/api/stats/teacher/report/trends` | 第170行 |
| GET | `/api/stats/teacher/alerts` | 第183行 |
| GET | `/api/stats/teacher/ai-rerank` | 第193行 |
| GET | `/api/stats/teacher/innovation-evaluation` | 第200行 |
| GET | `/api/stats/trends/weekly` | 第213行 |
| GET | `/api/teach/activity` | 第222行 |
| GET | `/api/stats/teacher/sections` | 第233行 |
| GET | `/api/stats/teacher/class-heatmap` | 第245行 |
| GET | `/api/stats/teacher/student-timeline` | 第313行 |
| GET | `/api/stats/teacher/completion-funnel` | 第357行 |

### [TeacherInterventionController.java](../learning-backend/src/main/java/com/example/learning/modules/stats/controller/TeacherInterventionController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/stats/teacher/copilot` | 第32行 |

### [LeaderboardController.java](../learning-backend/src/main/java/com/example/learning/modules/stats/LeaderboardController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/leaderboard/global` | 第31行 |
| GET | `/api/leaderboard/class/{classId}` | 第42行 |
| GET | `/api/leaderboard/course/{courseId}` | 第54行 |
| GET | `/api/stats/heatmap` | 第66行 |
| GET | `/api/stats/knowledge-radar` | 第77行 |

### [SttController.java](../learning-backend/src/main/java/com/example/learning/modules/stt/SttController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/stt/transcribe` | 第35行 |

### [AssignmentAuditController.java](../learning-backend/src/main/java/com/example/learning/modules/work/controller/AssignmentAuditController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| GET | `/api/assignments/{assignmentId}/audits` | 第38行 |

### [AssignmentController.java](../learning-backend/src/main/java/com/example/learning/modules/work/controller/AssignmentController.java)

| Method | Path | 源码定位 |
| --- | --- | --- |
| POST | `/api/assignments` | 第81行 |
| GET | `/api/assignments/{id}` | 第92行 |
| GET | `/api/assignments/{id}/plagiarism-report` | 第111行 |
| POST | `/api/assignments/{id}/plagiarism/recompute` | 第123行 |
| PUT | `/api/assignments/{id}` | 第132行 |
| DELETE | `/api/assignments/{id}` | 第145行 |
| GET | `/api/assignments/teaching` | 第158行 |
| GET | `/api/assignments/learning` | 第174行 |
| POST | `/api/submissions` | 第189行 |
| PUT | `/api/submissions/{id}/score` | 第209行 |
| POST | `/api/ai/grade` | 第229行 |
| GET | `/api/assignments/{id}/submissions/export` | 第256行 |
| GET | `/api/assignments/{id}/submissions` | 第307行 |
| GET | `/api/submissions/pending` | 第321行 |
