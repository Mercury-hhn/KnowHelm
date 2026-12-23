# Product

> 2026-09-17整理：本文维护产品需求与验收边界；实现状态由功能矩阵维护，实施顺序见[开发计划](docs/plans/2026-09-10-next-development-plan.md)。本次移除重复的历史测试快照，未取消业务或审批要求。

## Register

product

## Users

知航学苑服务六类角色：学习者、教师、知识作者、审核人、知识管理员和组织管理员。

- 学习者需要在课程、资源、测验、复习、学习路径和知识图谱之间快速确认当前进度与下一步动作。
- 教师需要在授权课程范围内查看聚合学习状态、课程结构问题和待干预事项，并完成课程与作业管理。
- 知识与治理角色需要核验来源、引用、版本、冲突、质量和发布状态，同时保留审计与人工决策边界。
- 组织管理员需要管理工作空间、权限、功能开关、证据和发布状态，而不越权读取私有正文。

用户通常在持续学习或重复运营的工作流中使用系统。界面首先服务扫描、比较、定位和执行，不以展示品牌或制造沉浸感为首要目标。

## Product Purpose

知航学苑把课程学习、Wiki 内容、可信检索、知识图谱、AI 辅助、学习状态和治理流程连接为一套可追溯的学习工作台。产品成功意味着用户能够理解信息来源与适用边界，在明确权限和证据支持下完成下一步任务；Three.js、anime.js 和其他技术只在能够改善任务理解、空间连续性或状态反馈时使用。

系统不得把演示数据、本地测试、概率预测或仓库合同描述为真实教学效果、医学诊断、生产发布或独立批准。外部试验、真实辅助技术、3D Gate 5 和 Production Gate 6 继续由独立证据关闭。

## DeepTutor-inspired AI 学习助手

当前助手已有会话、轮次、活动、停止、记忆和保存资产的代码链。本轮完整状态见 [开发状态](docs/DEVELOPMENT_STATUS.md) 与 [功能矩阵](docs/FEATURE_MATRIX.md)。不再使用跨工作树Task百分比作为当前主目录完成度。

DeepTutor 只作为 workflow inspiration：借鉴“输入 -> 拆解 -> 检索计划 -> 证据 -> 回答 -> 下一步”的组织方式，不复制 DeepTutor 品牌、UI、代码、资产、字体或平台范围。

### 实现状态与未关闭验收

当前主目录的实现状态与验证统一见[开发状态](docs/DEVELOPMENT_STATUS.md)和[功能矩阵](docs/FEATURE_MATRIX.md)，不在产品合同中重复维护测试数量、格式告警或“全站无问题”结论。2026-08测试快照原文保存在2026-09-17文档整理备份，历史专项证据见[审计入口](docs/audit/README.md)。

- 当前账号实现为学生、教师、管理员及待选角色PENDING；本文件的知识作者、审核人、组织管理员描述产品需求，不能等同于已实现独立角色。
- Wiki、组织/多租户和3D Atlas需求仍保留，当前主目录实现缺口见功能矩阵；不得由旧工作树报告推断已落地。
- 答案、草稿和记忆必须保持原有授权及用户确认要求；保存默认draft、记忆默认suggestion，确认前不进入active prompt，不允许静默发布。
- 真实AI Provider课程答案质量、NVDA/VoiceOver/移动辅助技术、真实用户试用与学习效果、3D Gate 5、staging/灰度/14天观察/灾备/安全审批/Production Gate 6仍需独立证据。

### 验收标准

- 问题输入、拆解、检索计划、证据、答案、下一步形成闭环。
- 前端只负责呈现与交互，后端只负责授权、持久化、审计与治理。
- 保存与记忆默认是 draft / suggestion，不能静默发布。
- 键盘、200% 文本、forced-colors、reduced-motion 和 60 FPS 门保持可用；loading/empty/error/permission/stopped 状态在无动画时也必须可读。
- MiSans 是首选 UI 字体合同，当前在 Windows Fonts 实际安装并通过字体合同 targeted 10/10；HarmonyOS Sans SC、Source Han Sans SC、PingFang SC、Microsoft YaHei 等仅作 fallback。当前未自托管字体，也不新增字体包。

### 创新点

- 单一可信 Agent Loop，而不是六套互不相通的助手。
- session / turn / activity / source provenance 全程可追溯。
- 当前 Notebook / Question Bank draft 保存、Memory 都必须保持用户确认与范围约束；Assistant `saved-assets` 与 Memory 已在主树闭环。
- Evidence Workbench 让证据和动作保持同屏可见。

### 前后端契约

- 前端负责 rail / composer / evidence / activity / memory 表面和 motion 反馈；保存入口不得绕过当前功能开关和后端支持状态。
- 后端负责 session 状态、turn 排序、能力注册、canonical resolver、持久化和审计；Assistant `saved-assets` 通过 V22 表/服务/API 处理 Notebook 与 Question Bank draft，当前 Grounded Answer 对非空 `save`、`refs` 或 `attachments` 仍明确返回 `UNSUPPORTED_GROUNDED_INPUT`，证据不足返回 `INSUFFICIENT_EVIDENCE`。
- 共享契约只包含 sessionId、turnId、requestId、capability 和来源作用域。
- Assistant chat 会携带 sessionId/turnId；服务端校验会话归属与课程一致性后才写入记忆 usage audit。
- 不允许隐藏发布路径、第二套 Three.js 循环或未注册工具调用。

## Brand Personality

可信、克制、行动导向。

语气应专业但不官僚，清楚说明依据、状态、风险和下一步。视觉应安静、清晰、可长期使用，保持教育产品的人情味，但不通过装饰性插画、夸张文案或过度动效制造“创新感”。

## Anti-references

- 营销落地页式的大面积 Hero、居中口号和重复卖点卡片。
- 紫蓝发光、星空粒子、无语义 3D、装饰性渐变和默认玻璃拟态。
- 同尺寸卡片无限堆叠、卡片嵌套卡片、过大圆角和低信息密度。
- 用小号浅灰文字、颜色单独表达状态，或为了“高级感”牺牲对比度。
- 首次加载时统一编排所有元素、持续循环动画、弹跳/弹性缓动、`transition: all`、layout-shifting motion 以及进入 Three.js RAF 的 DOM 动效。
- 把预测、推荐、AI 输出或本地验证包装成确定事实、真实效果或生产完成。

## Design Principles

1. **下一步先于装饰。** 每个高频页面先呈现当前状态、主要任务和可执行入口，再提供解释与扩展工具。
2. **证据与边界可见。** 可信状态、来源、版本、不确定性、权限和外部门禁必须在需要决策的上下文中可读。
3. **密度服从工作流。** 运营页面适合紧凑扫描，学习页面保留阅读节奏；不用空白或卡片数量模拟层级。
4. **渐进增强而非强制沉浸。** Three.js、anime.js、深色模式和高级交互必须有等价语义入口、低性能降级和可取消路径；anime.js 只用于 action-only、可取消的短反馈，不扩散为第二套全局动画系统。页面通用 CSS/Vue transition 继续复用现有 motion token，并按 transitions.dev / transitions-polish 约束只列出命名属性。
5. **验证决定完成。** 响应式、键盘、200% 文本、forced-colors、reduced-motion、性能和状态周期均需可复现证据，未验证项保持开放。

## Accessibility & Inclusion

- 以 WCAG 2.1 AA 为最低产品目标，正文对比度至少 4.5:1，大号文字至少 3:1。
- 所有核心流程必须可通过键盘完成，交互目标至少 44×44 CSS px，并提供可见焦点。
- 页面必须支持 200% 文本、390/768/1440px 布局、Windows forced-colors、深色模式和不依赖颜色的状态表达。
- 所有动效尊重 `prefers-reduced-motion`；降级路径使用短时透明度反馈或即时状态切换，不隐藏内容。
- Canvas 不作为唯一入口。Three.js 场景必须保留可搜索、可读、可操作的 2D 或语义列表替代方案。
- 字幕、文本替代、错误说明、加载/空/失败状态和中英文本地化属于功能要求。
- 自动化可访问性通过不等于真实辅助技术完成；NVDA、VoiceOver 和真实移动辅助技术证据必须单独记录。
