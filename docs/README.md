# 项目文档索引

更新：2026-12-22。当前工作入口、功能审计、需求合同和历史记录分开维护。新状态须注明对应代码与工作树、日期、测试范围、真实或 mock 环境及未验证项。

## 当前工作入口

| 用途 | 文档 |
| --- | --- |
| 项目概览、技术栈与本地快速启动 | [仓库 README](../README.md) |
| 当前开发主线与任务顺序 | [三条主线索引](plans/README.md) |
| UI 阶段与证据入口 | [UI 重构计划](plans/01-ui-redesign-plan.md)、[统一执行台账](plans/ui-redesign/execution-ledger.md) |
| 后端和联调范围 | [后端集成计划](plans/02-backend-integration-plan.md) |
| 工作流配置与 CI 验证边界 | [CI 验证说明](CI_VALIDATION.md) |
| 环境、启动、调试与部署限制 | [开发指南](DEVELOPMENT.md)、[本机基础设施](LOCAL_INFRA_STARTUP.md) |
| HTTP 路由和权限索引 | [API 参考](api-reference.md) |
| Flyway、数据库来源和迁移边界 | [数据库治理](database-governance.md) |
| 安全机制与已知边界 | [安全说明](SECURITY.md) |
| 学生、教师和管理员功能入口 | [角色功能说明](system-role-functions.md) |

## 需求和专题参考

[产品约束](../PRODUCT.md)、[设计约束](../DESIGN.md)、[产品需求与验收索引](product/README.md)、[WebSocket](websocket-integration.md)、[公告](announcement-system.md)、[作业提交迁移](ASSIGNMENT_SUBMISSION_MIGRATION.md)及[互评迁移](PEER_REVIEW_MIGRATION.md)。产品 PRD 中尚未实现的 Wiki、多租户或 Atlas 需求保持在需求范围内，不自动算入当前 UI 或后端完成项。

课程资源清单见[公开课程资源](真实公开课程资源清单.md)与[中国公开课程资源](中国公开课程资源清单.md)。账号资料不列入公共入口，分享前需单独核验敏感范围。

## 审计快照与归档

以下报告保留其原始审计范围和结论。它们不是当前运行状态的主入口，出现冲突时先查带日期的主线执行记录，再确认当前源码：

- [2026-09-10 综合审计与恢复限制](DEVELOPMENT_STATUS.md)
- [2026-09-10 功能矩阵快照](FEATURE_MATRIX.md)
- [2026-09-10 架构与业务链快照](project-full-report.md)
- [历史代码审查报告索引](audit/README.md)
- [历史文档归档目录](archive/README.md)
- [授权文档清理记录](maintenance/2026-09-17-document-cleanup.md)
- [误删与恢复记录](maintenance/2026-09-10-markdown-cleanup.md)

不会因相似文件名删除图表、设计稿或历史验收证据。无法恢复或无法判断用途的资料继续保留并标明限制。
