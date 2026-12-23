# CI运行条件与验收边界

更新：2026-12-22。本文件说明工作流接线与分批验证边界，不代表远端 CI 已通过。各次运行记录的工作树、源码版本和范围必须分别阅读。

2026-10-30 增量核验：当前指定工作树迁移目录为 V0–V31 共32份；新建独立 PG15/pgvector 集群 `127.0.0.1:55438`、空库 `learning_be_20261030`，由 Spring/Flyway 实际执行全部32份，导出历史经 `tools/check-flyway-history.py --mode fresh` 比对通过。未改历史迁移；下文 V0–V28 等为当时记录。当前 HEAD 的 GitHub workflow runs 查询为空，未推送未提交候选；本地结果不是远端PG16 CI。BE-01/02 的当前命令、结果与缺口统一见 [后端主计划](plans/02-backend-integration-plan.md)。

## 前端

`npm run test:responsive` 保留为真实运行审计，需要显式核对 `AUDIT_APP_BASE`、`AUDIT_API_BASE`、可访问前后端、API 代理、角色账号与路由样例。它与由 page.route 提供 mock 响应的 Playwright 用例分开记录；本地 mock 结果不替代真实运行审计。

- `frontend-quality`运行已有单测、类型/i18n检查、生产构建，以及工作流明确列出的mock浏览器用例；2026-10-04追加`admin-settings-lifecycle.spec.js`与`assistant-memory-edit.spec.js`，覆盖失败草稿/局部保存/迟到响应与主题恢复。未运行全套浏览器审计。
- `npm ci`之后通过项目锁定的Playwright安装Chromium及CI系统依赖。现有Playwright配置自行构建临时目录并启动独占回环preview服务，无需共享5173端口或后端账号。
- 用例沿用已有API拦截和测试身份，不能作为真实接口、账号权限或全站响应式验收。失败保留trace、截图/视频、HTML报告；`retries: 0`下使用`retain-on-failure`，避免`on-first-retry`从不产生trace。
- 此mock套件单独设置`serviceWorkers: block`，防止生产SW接管请求后绕开page.route；PWA专用套件仍保留SW行为。2026-09-26本地运行9/9通过，远端Linux runner与浏览器安装尚待CI执行。
- 原`npm run test:responsive`仍保留为真实运行审计：需要明确的`AUDIT_APP_BASE`、`AUDIT_API_BASE`、健康前后端、可用API代理以及`route-audit-matrix.cjs`定义的角色账号和相应数据。准备这些条件后才运行；本地和mock CI不替代该验收门。

## 后端与迁移

- 每个matrix job使用runner自身的独立PostgreSQL/Redis服务容器，不读主库配置或真实AI密钥。Java版本保持17。
- `fresh`不导入schema快照，由应用Flyway执行仓库内全部版本迁移，再由已有测试bootstrap导入demo fixture；当前为V0–V28。
- `snapshot`仅在空的隔离数据库导入派生参考`schema-all.sql`，psql启用ON_ERROR_STOP。快照覆盖V0核心但遗漏V3/V4表，不能声明基线7；CI通过测试专用`TEST_DB_BASELINE_VERSION=0`执行V1–V28。两lane的`test-data.sql`均由现有`TestDataBootstrap`在Flyway之后导入，否则种子查询尚未创建的测验表会失败。未修改生产默认基线或历史SQL；此快照不是历史生产库，不能称为真实存量升级演练。
- 两条路径均执行既有授权/Token/schema smoke类，并导出Flyway历史，由`tools/check-flyway-history.py`对比实际迁移文件，拒绝遗漏、重复、失败和意外版本。日志与Surefire结果分lane保留。
- 自建fixture的业务生命周期步骤与demo smoke顺序执行，`TEST_BOOTSTRAP_DEMO_DATA=false`；现已纳入管理员设置并发/服务边界、日历PG、学习计时PG、助手确认HTTP与原有助手/测验PG用例。定向本地结果见开发计划，不代表远端fresh/snapshot两lane执行通过。
- 2026-10-04本地WSL已有PostgreSQL15.15、pgvector0.8.1与Redis，独立临时实例完成fresh全部28个迁移、历史校验与作业/发布/互评21项验证；snapshot基线0后执行V1–V27及历史校验通过，作业/发布/互评/schema守卫24项通过。snapshot种子暴露网站首页引用阻断文件清理，修正后组合27项文件回归共51/51通过，证据见计划。未执行CI的PG16容器或远端GitHub Actions；备份恢复、历史生产升级、重启幂等及真实账号/Provider验收仍开放。

本地仅检查配置/校验器：`python -m unittest discover -s tools -p test_check_flyway_history.py`。该命令验证校验器的边界，不连接数据库或证明SQL迁移成功。

V28作业单学生提交约束已在上述两库执行，各6项作业生命周期验证通过；[升级说明](ASSIGNMENT_SUBMISSION_MIGRATION.md)记录重复数据只读盘点、锁等待与向前撤回边界。实际最新历史由校验器对比迁移文件，不固定版本数量。

2026-11-06 本地定向验收更新见[BE-01/02计划](plans/02-backend-integration-plan.md)与[统一UI台账](plans/ui-redesign/execution-ledger.md)：本地前端全量质量门曾于11-05以工作树版本114文件/848测试通过；这不能替代GitHub Actions/PG16 runner。本次有未提交代码，远端无候选CI对象；不推送以制造结果。

2026-11-07 本地23轮更新：`frontend-integrated-20261107-23/verification.json`记录HEAD `1b436a55`+未提交工作树hash、117文件940测试通过；lint 0错误/159警告、i18n19文件、路由清单、生产构建与diffcheck退出0。typecheck仅当前`tsconfig.app.json`列入的课程pilot文件，不能外推全部JS/Vue类型覆盖。format仍为28个历史文件失败，未降低阈值；后续活动日期弹层修复另列定向增量。该批仅本地验证，远端候选CI状态不变。

2026-11-08 增量分层：成长三页新增加载/500恢复36/36 mock Chromium，局部lint/format和独占构建通过；真实文档链79/79、完整Chromium原生PDF渲染44/44、浏览器认证Range32/32分批使用owned PG55438/Redis56380及合成资料，精确清理均通过。Range为既有认证客户端主动诊断，原始206/416与字节对应，不声称播放器流式分片。原生PDF初始化与Range URL/空体假设的脚本失败保留；上述结果不是远端CI、真实Embedding、其他浏览器或物理设备验收。23轮之后的活动页、助手及新增浏览器规格按增量证据记账，不能把历史940称作当前又一次全量运行。详见[后端原计划](plans/02-backend-integration-plan.md)及[统一台账](plans/ui-redesign/execution-ledger.md)。

助手增量最终为`assistant-viewport-gap-20261108/run-07`：组件57/57、mock Chromium浏览器9/9、局部lint（0错误/1既有warning）、format、独占构建与diffcheck退出0，独立复核三文件hash与执行副本一致。两种主题覆盖已有会话和空会话首次发送的自然Tab→缩屏→发送/停止，保留真实复现的前序红灯。发送/停止业务函数未变；LSP实际跳过，没有全量类型检查或真机软键盘通过声明。

存量document ACL增量为`be04-document-acl-20261108-03.log`：真实socket/JWT/PG 60/60，32次文件GET覆盖private/course/class/未知visibility/匿名并重复请求。SQL仅建FAILED/0chunk的合成存量文档；业务账号/课程/班级经HTTP创建，十类数据和四精确文件最终清零，独立只读复核通过。该批不涉及上传或Embedding成功索引；raw HTTP与业务code分层记录，详情及01/02夹具失败保留在BE-04原计划。

图表最终增量为`touch-tooltip-20261108/run-10`：11/11 mock Chromium，包含原9项和触摸2项；同产品Dashboard组件16/16、局部lint/format/独占构建通过，修复强调名称和200%提示裁切，保留完整名称及字号翻倍断言。最终源码与执行副本一致，产品hash来自运行中观测加最终比对、spec有前后hash，不夸大来源记录。当前另跑typecheck（课程pilot）及i18n19文件exit0；迁移清单按已有头像/WebSocket变化重新生成并检查通过，62路由不变。历史940仍按23轮原版本记账，28文件格式及远端CI缺口不因此关闭。

2026-11-08 最终25轮：`node .local/teaching-core/frontend-integrated-20261108-25.cjs` 实际完成119文件993/993，lint 0错误/159既有warning、typecheck（既有课程pilot）、i18n19文件、62路由、独占生产build与diffcheck exit0，前后全量源码hash一致。format exit1仍是原28文件，与23轮名单逐项相同，证据目录的 `format-baseline-comparison.json` 记录delta空；24轮新增13处浏览器全局名lint错误已修为 `window.*`，保留失败日志。此处更新当前全量证据，不抹去此前各批运行版本。

同日阶段环境核对：`.local/teaching-core/phase-exit-audit-20261108/environment.json` 的 `adb devices` exit 0 但设备数为0；隔离 Playwright 目录仅含 Chromium，未发现运行中的读屏进程。该环境记录不构成真机软键盘、读屏或 Firefox/WebKit 验收；Windows Narrator 可执行文件存在但没有实际播报证据。远端候选 CI 与28个历史 format 文件仍按上方记录开放。

六类教学写入另列：后端32（真实PG/socket与单测分别记录）、最终定向128、mock Chromium22、真实UI/HTTP/PG53分层通过；V33采用前向迁移，现有owned库34条Flyway历史只读核验通过，不称本次fresh安装/生产升级。实际恢复仅当前标签页，透明桥丢已提交响应后真实reload只GET原key；合成资料/文件/独立候选清理完整。来源与完整命令见[P4原计划](plans/ui-redesign/p4-teacher-workflows.md)、[后端计划](plans/02-backend-integration-plan.md)及[统一台账](plans/ui-redesign/execution-ledger.md)。远端未提交候选CI、Provider、物理设备与其他浏览器仍未验，没有推送或发布。

25轮后课程header局部样式增量：`node .local/teaching-core/course-header-20261108/run.cjs 06 final`退出0，13/13 mock浏览器（新6/原7）、21/21组件、局部lint/format/独占生产build通过；`audit.cjs 06`核script不变、模板仅专属class改名、源漂移0、204个对比度样本与12组水平几何通过、42848释放、diffcheck0。恢复面板forced-colors另跑`write-recovery-forced-20261108/run.cjs 03`，2/2及局部门通过、42850释放，组件/journal与真实53项版本相同。以上为有界增量，保留25轮993及28格式文件的原始版本口径，不宣称本轮重跑完整前后端/真实六链或远端CI。

图谱反序并发最终门：`wsl -d Ubuntu -- python3 /mnt/d/biyesheji/xuexitong/.local/teaching-core/graph-order-20261108/run.py`退出0，**50/50、0skip**，413主源/154测试源编译。4真实mapper/独立PG事务/Redis、6完整Spring+PG/Redis+JWT/MockMvc、36服务unit、4授权unit，非socket HTTP。原40P01红灯与最终两反序首次成功/0重试分别保存，`graph-order-20261108/final-verification.json`索引源码hash和清理。原6项在空metadata克隆的独占schema禁Flyway运行，不属于fresh迁移验证，也未修改历史迁移；五schema和本批Redis票据已清理、public业务数据/序列未写、共享JVM/PG/Redis未重启。运行源码稳定，不自动触发远端CI。

图谱新版本独立运行增量：`node .local/teaching-core/runtime/graph-order-http-20261108/run.cjs --allow-owned-runtime`，`graph-order-http-20261108-03.log`exit0、70/70。662文件冻结候选96734/18146，真实socket/JWT/PG/Redis及教师密码UI抽取预览/人工保存/刷新；外部ChatModel为合成桩、无EmbeddingModel，不证明外部AI。前端2源与7harness双hash稳定，六类记录/六张票据精确清零、5173/42788释放；候选停止另见`runtime/graph-order-http-20261108/stop-verification.json`。不把HTTP并发当锁竞争、不将helper43请求当全部UI请求、不与02旧脚本70项相加，前序报名路径脚本失败保留。源版本、命令与分层详见P4原计划。
