# 四人接口与数据约定

## 请求与会话

除健康检查和 OAuth 浏览器跳转外，成功响应使用 `{"data":...}`，业务错误使用 `{"code":"...","message":"..."}`。请求体使用 UTF-8 JSON。班级、用户的本地 ID 为正整数，Java 使用 `Long`，MySQL 使用 `BIGINT`。登录后的账号资料包含 `id`、`account`、`displayName`。班级上下文中的 `user` 只含 `id`、`displayName`，匿名时为 `null`。

所有写请求都要携带同一会话的 Cookie 与 `X-CSRF-TOKEN`，包括注册、登录和扫码轮询。`GET /api/auth/csrf` 的 `data.token` 和 `GET /api/classes/context` 的 `data.csrf` 对应同一个 `class.csrf`，两个响应都带 `X-Session-Version`。新页面通过公共请求方法管理令牌，手动联调时应在会话重建后重新获取。

## 账号密码接口

| 请求 | 输入 | 成功结果 |
| --- | --- | --- |
| GET /api/auth/csrf | 无 | 200，`data.token` 和 `data.header` |
| POST /api/auth/register | `account`、`displayName`、`password` | 201，账号资料，保留原会话 |
| POST /api/auth/register-and-login | 同上 | 201，账号资料，重建登录会话。注册页使用此接口 |
| POST /api/auth/login | `account`、`password` | 200，账号资料，重建登录会话 |
| GET /api/auth/me | 无 | 200，当前账号资料。未登录返回 401 |
| POST /api/auth/logout | 无 | 200，`data: true`，销毁会话 |

## 邮箱与密码管理

所有 POST 均需 CSRF 令牌，包括匿名找回密码。下表中的成功状态均为 200。写入成功返回 `{"data":true}`，不会返回验证码、密码摘要或登录凭据。

| 请求 | JSON 字段 | 行为 |
| --- | --- | --- |
| GET /api/auth/email | 无 | 登录后查询 `data.bound` 和 `data.masked`，未绑定时后者为空字符串 |
| POST /api/auth/email/code | `email`、`currentPassword` | 登录后校验当前密码，向目标邮箱发送绑定码 |
| POST /api/auth/email/bind | `email`、`currentPassword`、`code` | 登录后验证归属并绑定，重复绑定返回 409 |
| POST /api/auth/password/change | `currentPassword`、`newPassword` | 登录后修改密码，销毁当前登录会话 |
| POST /api/auth/password/code | `email` | 可匿名请求，已绑定的地址异步发信。未绑定时响应相同 |
| POST /api/auth/password/reset | `email`、`code`、`newPassword` | 验证找回码后重置密码，不自动登录 |

`code` 使用 6 位数字字符串，保留前导零。绑定码与重置码不可互用。新密码沿用注册校验，必须与原密码不同。两种改密方式都会使原会话和旧验证码失效。错误状态包括 400 输入或验证码错误、401 未登录、403 CSRF 失效、429 发送过于频繁、502 `MAIL_FAILED` 绑定邮件发送失败、503 `MAIL_NOT_CONFIGURED` 缺少发件配置或 `DATABASE_UNAVAILABLE` 数据库暂不可用。联调见[账号说明](auth.md)。

## GitHub 登录接口

下表路径均以 `/api/auth/github` 开头。发起授权前应退出已登录账号。每个匿名会话只保留一次有效授权流程。扫码和浏览器授权共享绑定关系。状态流转、配置及故障处理见[账号联调](auth.md)。

| 请求 | 输入 | 成功结果 |
| --- | --- | --- |
| POST /device/start | 无 | 200，`ticketId`、`verificationUri`、`userCode`、`expiresIn`、`interval`、`status` |
| POST /device/poll | JSON 字段 `ticketId` | 200，`status` 和 `interval`。仅 `PENDING` 时继续轮询 |
| POST /device/cancel | JSON 字段 `ticketId` | 200，`data: true`，作废当前扫码票据 |
| GET /authorize | 浏览器直接访问 | 302，跳转 GitHub。服务端保存一次性 `state` 和 PKCE 校验信息 |
| GET /callback | GitHub 返回 `state` 以及 `code` 或 `error` | 302，跳转至工作台、首次绑定页或登录页提示 |
| GET /pending | 无 | 200，`data.login` 为待绑定 GitHub 登录名 |
| POST /bind | `account`、`password` | 200，验证已有账号、绑定并登录，返回本地账号资料 |
| POST /register | `account`、`displayName`、`password` | 201，注册、绑定并登录，返回本地账号资料 |
| POST /cancel | 无 | 200，`data: true`，清除当前会话的授权或待绑定信息 |

`expiresIn` 和 `interval` 的单位均为秒。轮询可能建立登录会话，因此采用 POST。使用请求体传递 `ticketId`，不要将其放入 URL。浏览器 OAuth 跳转用链接打开，公共 `api()` 仅用于同源 JSON 请求。

## 健康检查与本地演示

| 请求 | 成功结果 | 用途 |
| --- | --- | --- |
| GET /api/health | `{"status":"UP"}` | 仅检测 Java 服务 |
| GET /api/demo/classes | `{"data":[{"id":12,"name":"软件工程甲班","description":"软件工程专业 · 甲班","memberCount":2},{"id":13,"name":"软件工程乙班","description":"软件工程专业 · 乙班","memberCount":1}]}` | local 环境查询两条测试班级，不返回邀请码 |

数据库查询失败返回 503 和 `{"code":"DATABASE_UNAVAILABLE","message":"无法读取测试班级，请检查 MySQL、连接配置和建表脚本。"}`。仅启用 local 且未启用 prod 或 production 时提供测试接口。测试查询同时匹配脚本中的班级编号和邀请码，修改邀请码后该条记录不再显示。匹配条件只用于筛选示例数据。正式班级接口按会话逐班校验权限。

## 班级接口

除上下文和本地选择样例身份外，班级接口均要求有效的会话身份。

| HTTP 请求 | 内容与权限 |
| --- | --- |
| GET /api/classes/context | 返回 user、canCreate、samples 和 csrf。user 可为 null，samples 在正式环境为空 |
| GET /api/classes | 本人所在班级的 id、name、description 和 role。仅本班 ADMIN 可以看到 inviteCode |
| GET /api/classes/{id} | 本班成员查询单个班级，字段和邀请码可见性与列表一致 |
| POST /api/classes | 发 `{"name":"软件一班","description":"课程实验"}`。建班资格由服务器配置，201 返回班级和邀请码，创建者自动成为管理员 |
| PATCH /api/classes/{id} | 管理员提交 `name` 和 `description` 中的至少一项。省略或 null 保留原值，空字符串可清空简介。班名 1 至 80 字，简介最多 255 字。成功返回 `{"data":true}` |
| GET /api/classes/{id}/members | 本班成员可读，返回 userId、displayName、role |
| DELETE /api/classes/{id}/members/{userId} | 管理员移除成员。最后一名管理员不能被移除，返回 409 |
| POST /api/demo/identity/{id} | 仅 local 且显式开启 classes.demo-identities 的隔离联调环境。切换后重新读上下文取得新令牌，不能替换登录身份 |

### 我的班级首页

入口为 `/#classes`。首页先读取上下文，登录后读取班级列表，直接用列表中的班级资料展示首个班级，再请求该班名单。切换班级时分别请求详情和名单。成员区的刷新按钮只刷新当前名单，姓名搜索和角色筛选在浏览器完成。

创建班级成功后使用返回的班级资料更新列表。编辑和移除接口返回 `data: true`，页面按已提交的修改更新当前区域。名单刷新失败时保留已有内容。会话失效时清除私有信息，班级权限变化时重新校验访问范围。首页不依赖 `/api/demo/classes`。

### 本地联调

日常使用首页注册和登录，具体见 [账号联调](auth.md)。旧的样例切换接口仅用于独立测试库，需要 local 与 `classes.demo-identities=true` 同时启用，默认关闭。下面的手工示例只适用于已导入样例数据的隔离库。

1. 在 `local` 环境调用 `GET /api/classes/context`，保存响应中的会话 Cookie 和 `data.csrf`。
2. 带上 Cookie 和令牌调用 `POST /api/demo/identity/1` 选择甲班管理员，无需请求体。切换身份后重新请求上下文获取新令牌。
3. 使用同一会话请求 `GET /api/classes/12`。用新令牌提交 `PATCH /api/classes/12`，JSON 请求体为 `{"name":"软件工程实验班"}`。再次查询，班名更新且简介保留。修改会真实写入本地数据库。
4. 切换到样例 4，甲班详情应隐藏邀请码。切换到样例 3，查询甲班成员应返回 403。未选择身份且未登录时访问班级列表返回 401。

### 队友如何接入

- 注入 `com.example.classmgmt.user.CurrentUser` 获取本地用户 ID。密码登录、注册并登录和 GitHub 登录成功后都会重建会话，存入 Long 类型的 `userId`。退出销毁会话。`CLASS_CREATOR_IDS` 只指定建班资格，班内角色始终由 `class_member` 决定。
- 魏建宇与鲍建华可以通过构造函数注入 `com.example.classmgmt.classmanage.service.ClassService`。下表中 A 提供的方法均已实现。按邀请码查询返回 `Optional<Preview>`，为空时提示无效。审批通过后在同一事务内调用 `addMember`，重复加入保留原角色。通知接收人由后端使用 `memberIds(classId)` 获取。
- 每次审核和公告读写都用当前会话身份调用 `isAdmin` 或 `isMember`，避免使用浏览器传入的操作人 ID。移除成员后重新判断。服务之间调用的加人方法不开放为公开 HTTP 接口。

## 全组服务约定

下表供各模块编写和联调 Java 服务，示例 ID 沿用本地测试记录。登录已接入，审批、公告业务由各模块实现。

| 提供方 | 调用方式 | 预期行为与例子 |
| --- | --- | --- |
| B → 全组 | `currentUserId()` | 从会话读取 Long，如 3。未登录返回 401 |
| A → C | `findByInviteCode("A7K29")` | 只返回确认所需的 `{"id":12,"name":"软件工程甲班"}` |
| A → C | `addMember(12L, 3L)` | 在审批事务中加入成员，已存在时不重复添加 |
| A → C、D | `isAdmin(12L, 1L)` 和 `isMember(12L, 1L)` | 都返回 true，管理员也属于本班。针对乙班分别判断 |
| C → D | `queueNotice(12L, 90L)` | 事务内记录待推送任务，提交后发送，重复事件去重 |

### 后续模块的接口草案

入班、审批、公告和推送尚未实现。`queueNotice` 与以下 HTTP 示例供团队约定字段，当前版本不能直接调用。

```http
POST /api/applications
{"inviteCode":"A7K29"}
201 {"data":{"id":81,"classId":12,"status":"PENDING"}}

PATCH /api/applications/81
{"decision":"APPROVED"}
200 {"data":{"id":81,"classId":12,"status":"APPROVED"}}

GET /api/notices?classId=12&page=1&size=10
200 {"data":{"items":[],"total":0}}
```

## 公共前端接入

按下面的顺序加载公共资源，给页面的 `body` 添加 `ui-page` 类。需要表单校验或复制功能时再加载 `ui.js`。

```html
<meta name="_csrf" content="">
<meta name="_csrf_header" content="X-CSRF-TOKEN">
<link rel="stylesheet" href="/webjars/bootstrap/5.3.3/css/bootstrap.min.css">
<link rel="stylesheet" href="/common/ui.css">
<script defer src="/webjars/jquery/3.7.1/jquery.min.js"></script>
<script defer src="/common/api.js"></script>
<script defer src="/common/ui.js"></script>
```

[公共请求方法](../src/main/resources/static/common/api.js) 保留 `api(path, {method, data})`，默认 GET。可使用 `await`、`.done()`、`.fail()` 和 `.always()`。下面的示例仅在管理员主动保存时调用。

```js
function saveDescription(classId, description) {
    return api('/api/classes/' + classId, {method: 'PATCH', data: {description}})
        .done(() => $('#notice').text('班级简介已保存。').prop('hidden', false))
        .fail(xhr => $('#notice').text(xhr.responseJSON.message).prop('hidden', false));
}
```

- 首次写请求按需获取令牌，并发获取共用同一请求。已通过 `api()` 读取班级上下文时直接复用其中的令牌。登录、退出或切换样例身份后清除旧缓存。
- 仅当 403 带有 `X-CSRF-Invalid: true` 且已有会话版本时，公共模块才刷新令牌。版本一致时最多重试一次。若版本变化，前端返回 401 和 `SESSION_CHANGED`，调用方应停止旧操作并清理私有内容。业务权限不足和网络失败均不会自动重放写请求。
- [公共样式](../src/main/resources/static/common/ui.css) 提供 `ui-button`、`ui-panel`、`ui-badge`、`ui-table`、`ui-dialog`、`ui-alert`、`ui-empty`、`ui-skeleton` 等类。按区域显示加载和错误状态，使用 `.text()` 展示用户输入及错误消息。
- 新模块沿用 UTF-8 JSON 约定。参数错误返回 400，未登录返回 401，越权返回 403，业务冲突返回 409。接口变更应在 PR 说明字段和受影响的调用方。
- 当前 `feature-class` 分支的账号、班级、GitHub 登录和邮箱找回使用 00、01、02、07、08、09。整组联调还需补齐 03（学号）、04（入班申请与审批）、05（推送记录）、06（公告和回复）。新表或修正使用独立编号脚本，保留已执行的脚本。分支来源与执行顺序见 [README](../README.md)。
