# 入班审核与消息推送（魏建宇 / C 模块）

## 1. 范围

本模块对应分工表第 11 节：同学申请加入班级、管理员审核、审核结果通知，以及供公告模块复用的消息推送服务。页面位于：

- `/application/join.html`：输入邀请码、确认班名、提交申请、查看自己的申请进度。
- `/application/audit.html`：管理员按班级查看待审核、已通过、未通过的申请，执行通过或拒绝。
- `/message/messages.html`：查看自己的消息，管理员可查看本班推送任务、尝试次数与回执。

首页导航已加入三个入口。页面先加载 jQuery、`/common/api.js` 和 `/common/session.js`；`session.js` 调用 A 提供的 `/api/classes/context` 取得当前用户和 CSRF 令牌，并把令牌写入 `meta[name="_csrf"]`，写请求再由公共 `api()` 方法附带。正式环境由 B 的登录模块把用户编号写入 `session.userId`，页面无需改请求方式。

## 2. 数据表

执行顺序：`00_database.sql` → `01_user.sql` → `02_class.sql` → `07_user_auth.sql` → `03_student_no.sql` → `04_application.sql` → `05_push.sql`，最后按需导入 `database/local/` 的测试数据。

### class_application

| 字段 | 说明 |
| --- | --- |
| id | BIGINT 主键 |
| class_id / applicant_id | 班级和申请人，外键指向 class_info、user_account |
| status | PENDING / APPROVED / REJECTED |
| pending_key | 待审核时为 `classId:userId`，审核后置 NULL；唯一约束保证同一班级同一申请人只有一条待审核记录 |
| reviewer_id / decision_reason / reviewed_at | 审核人、原因、审核时间 |
| created_at | 申请时间 |

被拒绝或已通过后 `pending_key` 变为 NULL，因此可以重新申请，历史记录仍保留。同一申请人在不同班级、不同时间可以有多条记录。

### push_log

| 字段 | 说明 |
| --- | --- |
| event_type / event_id | APPLICATION_RESULT 或 NOTICE 及对应业务编号 |
| class_id | 便于管理员按班级查询推送记录 |
| recipient_id / channel | 收件人和渠道；渠道由服务端配置决定 |
| title / content | 推送内容，长度分别限制为 120 / 500 字 |
| status / attempts | 发送状态和已尝试次数 |
| dedupe_key | 事件、事件编号、收件人、渠道组合的唯一键，防止重复建任务 |
| receipt / last_error | 渠道回执或最近错误 |
| next_attempt_at | 明确失败后的下次重试时间 |

审核通过或拒绝时，状态更新、审批通过后的加人、创建推送任务在同一事务内。事务提交后由 `afterCommit` 回调发送。为避免在已提交事务的连接上继续写库，发送逻辑通过 `PushTransaction` 的 `REQUIRES_NEW` 独立事务执行。

## 3. 审核流程与一致性

1. 同学提交申请：服务端从会话取申请人，按邀请码查班级；若已经是成员返回 409 `ALREADY_MEMBER`，已有待审核申请返回 409 `PENDING_EXISTS`。数据库的 `pending_key` 唯一约束兜底并发重复提交。
2. 管理员审核：只根据申请记录中的 `classId` 调用 `ClassService.isAdmin` 校验，不能由浏览器传入操作人或班级。只允许 PENDING → APPROVED / REJECTED。
3. 通过：条件更新申请状态成功后，在同一事务内调用 A 的 `addMember`，再写入 APPLICATION_RESULT 推送任务。任一步失败整个事务回滚。重复点击同一结果返回当前记录，不重复加人、不重复建任务；与当前结果冲突返回 409 `ALREADY_REVIEWED`。
4. 拒绝：必须填写原因（最多 255 字），不调用 `addMember`；允许拒绝后重新申请。
5. 发送：默认模拟渠道立即产生受理回执；明确失败按配置重试，最多 `PUSH_MAX_ATTEMPTS` 次；连接超时等结果未知的情况标记 UNKNOWN，不自动重发。定时任务会恢复超过 5 分钟仍为 SENDING 的任务为 UNKNOWN。

## 4. 推送渠道

- `SIMULATED`（默认）：只写日志并返回 `sim-{taskId}` 回执，用于开发、自动化测试和课堂演示，**不代表真实手机收到消息**。
- `WECOM`：企业微信群机器人。通过 `PUSH_WECOM_WEBHOOK_URL` 配置地址；HTTP 200 且 errcode=0 视为渠道受理，HTTP 4xx/5xx 视为明确失败，连接异常视为结果未知。机器人地址只放在本机或服务器环境变量中，不要提交。

公告模块调用：

```java
// 在公告保存事务内调用
pushService.queueNotice(classId, noticeId, title, content);
```

会按 `ClassService.memberIds(classId)` 给当前在班成员各建一条 NOTICE 任务，重复调用不会重复创建。

真实渠道验收尚未完成：本地没有获批的企业微信机器人地址，因此当前只能证明“审核流程正常、任务入队与去重、渠道调用结果记录、重试与未知状态处理”。交付前需要准备真实机器人和测试收件人，执行一次真实发送并保留脱敏的终端收件记录和 push_log 记录，按课程要求标记为“已验证”或“待验证”。

## 5. 本地演示步骤

1. 按 README 执行 `00`、`01`、`02`、`07`、`03`、`04`、`05` 建表，启动应用并选择 `local`。
2. 在首页注册管理员和普通同学两个账号；查看管理员用户编号，写入 `CLASS_CREATOR_IDS` 后重启并登录。
3. 管理员在“我的班级”创建班级并复制邀请码。普通同学进入“入班申请”，输入邀请码，确认班名后提交；再次提交应提示已有待审申请。
4. 管理员进入“入班审核”，先拒绝并填写原因；同学重新申请后通过。通过后“我的班级”的成员名单增加一人。
5. 同学在“消息记录”看到审核结果；管理员可切换查看本班推送任务的渠道、尝试次数和受理回执。默认 `SIMULATED` 渠道只记录受理，不会真实送达。

自动化测试覆盖：无效邀请码、未登录、重复申请、已是成员、跨班管理员无权审核、缺 CSRF、通过后加人、幂等重复审核、拒绝原因必填与重新申请、成员写入失败时整单回滚、公告提醒按成员去重、明确失败重试上限、结果未知不自动重发、静态页面可访问。

## 6. 与其他模块的约定

- 依赖 A 的 `ClassService`：`findByInviteCode`、`addMember`、`isAdmin`、`isMember`、`memberIds`。本模块已与 A 的班级管理、B 的登录模块合并，共用会话与 CSRF。
- 与 D 共用 `PushService`：公告模块无需直接操作 `push_log`，只调用 `queueNotice`。
- B 登录后把用户编号写入 `session.userId`，本模块直接复用；登录、退出后页面重新读取 `/api/classes/context` 即可。若 B 调整 CSRF 或会话格式，按 A 的接口说明同步调整 `ClassSession` 和 `/common/session.js`。
- 当前 `local` 的样例身份由 A 的 `ClassSession` 提供，需同时设置 `CLASSES_DEMO_IDENTITIES=true` 才启用，正式环境不启用。
