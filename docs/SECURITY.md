# 安全设计文档

本文档记录当前仓库能够由源码和配置核对的安全机制。核对日期为 2026-12-22。默认值可能被部署环境变量覆盖，无法从仓库确认的事项会明确标注。

## 目录

- [认证与授权](#认证与授权)
- [CSRF防护](#csrf防护)
- [XSS防护](#xss防护)
- [文件上传安全](#文件上传安全)
- [速率限制](#速率限制)
- [密码策略](#密码策略)
- [安全审计](#安全审计)
- [已知限制](#已知限制)

---

## 认证与授权

### JWT认证架构

系统使用 **JWT (JSON Web Token)** 进行身份认证，采用无状态设计：

- **Access Token**: 默认有效期为 180 分钟（3 小时），环境变量 `JWT_EXPIRE_MINUTES` 可以覆盖该值
- **Refresh Token**: 默认有效期为 10080 分钟（7 天），环境变量 `REFRESH_TOKEN_EXPIRE_MINUTES` 可以覆盖该值
- 登录和刷新响应包含绝对过期时间 `expiresAt` 与 `refreshExpiresAt`，前端会据此判断过期和提前刷新
- **Token 存储**: 前端优先使用 `sessionStorage`，不可用时才回退到 `localStorage`。旧 `localStorage` 会话会迁移到主存储并移除旧值。当前代码未发现“记住我”改变存储位置的实现
- Refresh Token 刷新时会吊销已使用的令牌。黑名单默认开启，Redis 不可用时存在进程内回退路径

### 授权模型

基于角色的访问控制（RBAC）：

```
ADMIN     - 系统管理员，完全权限
TEACHER   - 教师，课程和作业管理
STUDENT   - 学生，学习和提交作业
PENDING   - 待激活用户，受限访问
```

### 权限验证

- 使用Spring Security的 `@PreAuthorize` 注解进行方法级别权限控制
- 使用 `@CurrentUser` 注解注入当前用户上下文
- 敏感操作额外验证资源所有权（如：只能修改自己创建的课程）

---

## CSRF防护

### 当前 CSRF 请求链

Spring Security 当前显式禁用内置 CSRF 过滤器，并使用 `SessionCreationPolicy.STATELESS`。前端会先从 meta 标签和 `XSRF-TOKEN` cookie 读取 CSRF 值，普通 HTTP 写请求、认证请求和流式助手请求在取得该值时附带 `X-CSRF-TOKEN`。`setCsrfToken`、`getCsrfTokenFromStorage` 和 `clearCsrfToken` 目前只有定义，未发现业务调用，因此不能把 sessionStorage 备用值记录为已接入链路。仓库未发现后端对该自定义 CSRF 值执行统一校验，生产网关是否额外校验仍需核实。

1. **当前令牌不由 Cookie 自动发送**: JWT 由前端存储并手动放入请求头
   - 恶意网站无法直接读取当前站点的浏览器存储
   - 浏览器的同源策略（SOP）阻止跨域JavaScript访问

2. **手动添加Header**: 前端通过 `Authorization: Bearer <token>` 请求头发送Token
   - 跨站请求无法自定义请求头（浏览器会阻止）
   - 即使攻击者诱导用户点击恶意链接，请求也不会携带有效Token

3. **无状态设计**: 后端使用 `SessionCreationPolicy.STATELESS`，当前认证链不依赖服务端 HTTP session

### CSRF防护实例

**攻击场景**:
```html
<!-- 恶意网站 evil.com -->
<form action="https://learning.example.com/api/courses/123" method="POST">
  <input type="hidden" name="name" value="Hacked Course" />
  <input type="submit" value="Click me!" />
</form>
```

**防护机制**:
- 该POST请求不会自动携带 JWT Authorization 头
- 后端验证失败，返回401 Unauthorized
- 攻击失败 ✅

### 注意事项

仍需注意以下风险：

1. **XSS仍然是威胁**: 
   - 如果存在 XSS 漏洞，攻击者可能读取浏览器存储中的令牌
   - 因此必须严格防护XSS（见下节）

2. **Token刷新端点**:
   - `/api/auth/token/refresh` 端点需验证 Refresh Token 的有效性
   - 防止Token重放攻击

3. **管理员操作**:
   - 高风险操作（如删除用户、修改权限）建议二次确认

---

## XSS防护

### 前端防护

1. **输入验证**:
   - 所有用户输入在前端和后端双重验证
   - 限制长度、格式、特殊字符

2. **输出转义**:
   - Vue自动转义HTML（使用 `{{ }}` 语法）
   - 仓库仍存在多个 `v-html` 使用点，部分内容经过 `learning-frontend/src/utils/sanitize.js` 和 DOMPurify 处理。本次未对每个入口完成逐项审计

3. **DOMPurify**:
   - 使用 `DOMPurify` 库清理Markdown生成的HTML
   - 白名单策略：只允许安全的标签和属性

4. **CSP (Content Security Policy)**:
   - 本次静态核对未在应用安全配置中确认统一的 CSP 响应头，部署层是否提供 CSP 需要单独核实

### 后端防护

1. **参数验证**:
   - 使用 `@Valid` 和 `@Validated` 注解验证请求参数
   - 自定义验证器检查特殊字符和SQL注入特征

2. **SQL注入防护**:
   - 使用MyBatis的 `#{}` 参数绑定（预编译）
   - 避免字符串拼接SQL

3. **响应转义**:
   - JSON序列化自动转义特殊字符
   - 文件下载时设置正确的 `Content-Type`

---

## 文件上传安全

### 验证机制

1. **文件类型白名单**:
   `FileStorageService` 按扩展名限制视频、音频、文档、图片和压缩包，并在配置了映射时校验 MIME 类型。完整集合以当前源码为准。

2. **文件大小限制**:
   - `spring.servlet.multipart.max-file-size` 默认 200MB，可由 `MAX_FILE_SIZE` 覆盖
   - `spring.servlet.multipart.max-request-size` 默认 200MB，可由 `MAX_REQUEST_SIZE` 覆盖
   - 头像和特定业务接口可能有更小限制，不能由全局配置推断

3. **文件名清理**:
   - 路径通过规范化并限制在存储根目录内
   - 使用UUID重命名，防止文件名冲突和注入攻击

4. **病毒扫描**:
   - 本次静态核对未在上传服务中确认 ClamAV 或其他病毒扫描器的调用，是否由部署层提供需要单独核实

### 存储隔离

- 文件默认写入 `storage.local-path`，按业务命名空间和日期组织
- 配置存在 `/files/` 公开前缀和 `STORAGE_PUBLIC_ENABLED` 开关，文件可见性取决于应用和部署配置
- 受保护文件控制器会按用户、课程或管理员身份检查归属，公开映射和各业务端点仍需结合目标部署核对

---

## 速率限制

### 全局限制

当前代码使用 Redis 记录失败次数和发送间隔，Redis 不可用时回退到进程内计数：

- **密码登录** 账号连续失败 5 次锁定 15 分钟，单 IP 连续失败 20 次锁定 15 分钟
- **OTP 验证** receiver 连续失败 5 次锁定 15 分钟，单 IP 连续失败 20 次锁定 15 分钟
- **OTP 发送** 同一 receiver 默认间隔 60 秒，同一 IP 默认间隔 30 秒
- 本次未确认独立的注册或密码重置小时级限制，密码找回复用 OTP 基础设施

### 已知问题

OTP 验证当前已经同时按 receiver 和 IP 记录失败并锁定。Redis 回退到进程内计数时，多实例之间的限流一致性仍需在目标环境验证。

---

## 密码策略

### 当前策略

- 长度为 8 至 64 个字符
- 必须同时包含字母和数字
- 不允许包含空白字符
- 使用BCrypt哈希（加盐+多轮迭代）
- 不存储明文密码

### 改进计划

本次静态核对未发现 12 位长度、特殊字符、常见弱密码字典或密码历史校验的实现。若这些要求属于产品政策，需要另行实现和验收。

---

## 安全审计

### 日志记录

当前已从源码确认的安全事件包括密码登录、OTP 登录和部分 OTP 验证成功/失败记录。日志字段和覆盖范围以 `AuditService` 及各调用点为准，不能把本段当作所有敏感 API 已完整审计的清单。

### 改进计划

审计服务已在密码登录、OTP 登录及部分 OTP 验证路径记录成功和失败事件。令牌刷新、角色变更、权限修改、敏感数据导出及所有 403 事件的覆盖率，本次未完成完整核验。

### 日志格式

```
[SECURITY][EVENT_TYPE] user=<userId> ip=<ip> action=<action> resource=<resourceId> result=<success|failure> reason=<optional>
```

示例：
```
[SECURITY][ROLE_CHANGE] user=1 ip=192.168.1.100 action=update_role target_user=5 from=STUDENT to=TEACHER result=success
[SECURITY][PASSWORD_RESET] user=10 ip=203.0.113.50 action=request_reset result=success
[SECURITY][ACCESS_DENIED] user=3 ip=198.51.100.20 action=delete_course resource=course_42 result=failure reason=not_owner
```

---

## 已知限制

### 1. Token存储在浏览器存储

**风险**: XSS 可能读取浏览器存储中的令牌

**缓解措施**:
- 严格XSS防护（见上文）
- Access Token 默认有效期为 180 分钟，实际值可由环境变量覆盖
- 实施令牌黑名单机制，当前配置默认开启

**未来规划（未实现）**:
- 迁移到 httpOnly Cookie + CSRF Token，需要前端和后端重构并重新验收

### 2. 文件事务与清理边界

当前源码已包含事务回滚清理监听器、文档文件清理队列和定时孤立文件扫描。它们分别处理回滚文件、提交后异步清理和无引用文件回收。生产级强杀、跨实例调度、远端存储以及全部上传业务的恢复行为，本次未运行故障演练，仍需在目标环境核实。

### 3. IDOR漏洞修复（已完成）

**SECURITY-05**: 课程管理中的信息泄露

**问题**: 错误消息允许枚举课程ID（404 vs 403）

**修复**: 统一返回404"课程不存在或无权访问" ✅

### 4. AI评分输入验证（已完成）

**SECURITY-06**: rubric未验证直接传给AI

**风险**: Prompt注入、DoS攻击

**修复**: 
- 限制rubric长度（最大2000字符） ✅
- 清理特殊字符 ✅
- 添加超时机制 ✅

---

## 漏洞报告

如果您发现安全漏洞，请发送邮件至：

**security@example.com**

请勿公开披露，我们将在24小时内响应。

---

## 更新日志

- **2026-10-06**: 初始版本，说明JWT + Stateless防御CSRF的原理
- **2026-10-06**: 记录已修复的SECURITY-05和SECURITY-06漏洞
- **2026-10-06**: 记录待复核的安全问题清单
- **本轮静态核对**: 按当前认证配置、令牌存储逻辑、文件存储配置、登录和 OTP 限流器及密码策略修正过时数值，并标注未由代码确认的部署或覆盖范围

---

## 参考资料

- [OWASP Top 10](https://owasp.org/www-project-top-ten/)
- [JWT Security Best Practices](https://www.rfc-editor.org/rfc/rfc8725)
- [OWASP CSRF Prevention Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Cross-Site_Request_Forgery_Prevention_Cheat_Sheet.html)
