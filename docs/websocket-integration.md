# WebSocket集成说明

更新：2026-09-17。本文按现有代码提供定位与授权说明，删除旧文档中不可直接运行的简化客户端/后端样例；没有进行真实连接验收。

## 现有实现

- 后端端点与broker：[WebSocketConfig](../learning-backend/src/main/java/com/example/learning/config/WebSocketConfig.java)。
- CONNECT/SUBSCRIBE授权：[WebSocketAuthConfig](../learning-backend/src/main/java/com/example/learning/config/WebSocketAuthConfig.java)。
- 前端连接、订阅、离线补取与清理：复用[useWebSocket.js](../learning-frontend/src/hooks/useWebSocket.js)，不另建一套连接实现。
- HTTP接口：[API参考](api-reference.md)；Vite开发代理覆盖`/ws`，生产代理配置需随实际部署验收。

## 连接与订阅

HTTP的`/ws`握手放行不表示通知免鉴权。STOMP CONNECT携带`Authorization: Bearer <jwt>`；订阅时继续检查目标对象权限。

| 目标 | 当前使用与校验 |
| --- | --- |
| `/topic/global` | 已认证用户订阅广播 |
| `/user/{userId}/queue/notifications` | 当前前端使用该形式；后端检查路径userId与当前用户一致 |
| `/topic/course/{courseId}` | 后端执行课程范围检查；教师归属、学生选课及管理员分支以授权实现为准 |
| `/topic/class/{classId}` | 后端执行班级范围检查，不因猜到ID获得访问权 |

Spring标准用户队列形式与本项目显式userId路径不能直接互换；应以实际客户端、拦截器与推送实现共同验证，不复制旧架构图假定互通。

## 离线补取与生命周期

`GET /api/notifications/missed?since=ISO_TIME`返回业务响应，客户端按现有HTTP/解包约定处理。重连、去重、退出清理和重订阅逻辑复用现有hook。通知类型、字段及跳转链接以消息模型和真实路由为准，不继续维护另一份易漂移JSON样例。

## 尚需验证

在授权隔离环境中验证有效/过期JWT、跨用户/课程/班级订阅拒绝、断线重连、重复通知、离线补取、退出或权限撤销后的连接行为。订阅校验代码存在不等于令牌撤销和真实送达已经验收通过。
