# 四人接口与数据约定

## 当前已实现

| 请求 | 成功结果 | 用途 |
| --- | --- | --- |
| GET /api/health | `{"status":"UP"}` | 仅检测 Java 服务 |
| GET /api/demo/classes | `{"data":[{"id":12,"name":"软件工程甲班","description":"软件工程专业 · 甲班","memberCount":2},{"id":13,"name":"软件工程乙班","description":"软件工程专业 · 乙班","memberCount":1}]}` | local 环境查询两条测试班级，不返回邀请码 |

数据库查询失败返回 503 和 `{"code":"DATABASE_UNAVAILABLE","message":"无法读取测试班级，请检查 MySQL、连接配置和建表脚本。"}`。仅启用 local 且未启用 prod 或 production 时提供测试接口。测试查询同时匹配脚本中的班级编号和邀请码，修改邀请码后该条记录不再显示。匹配条件只用于筛选示例数据。正式班级接口按会话逐班校验权限。

## 胡明昊提供的班级接口

成功响应包在 `data` 内，错误包含 `code` 和 `message`。除上下文和本地选择样例身份外，均要求有效的会话身份。写请求使用上下文中的 `csrf` 作为 `X-CSRF-TOKEN` 请求头，始终携带同一会话的 Cookie。班级 ID、用户 ID 均为正整数 Long。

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

入口为 `/#classes`。页面先请求 `GET /api/classes/context`，有身份后按会话读取班级、详情和名单。每次切换本地身份后重新获取令牌。首页不依赖诊断接口 `/api/demo/classes`。

### 本地联调

日常使用首页注册和登录，具体见 [账号联调](auth.md)。旧的样例切换接口仅用于独立测试库，需要 local 与 `classes.demo-identities=true` 同时启用，默认关闭。下面的手工示例只适用于已导入样例数据的隔离库。

1. 在 `local` 环境调用 `GET /api/classes/context`，保存响应中的会话 Cookie 和 `data.csrf`。
2. 带上 Cookie 和令牌调用 `POST /api/demo/identity/1` 选择甲班管理员，无需请求体。切换身份后重新请求上下文获取新令牌。
3. 使用同一会话请求 `GET /api/classes/12`。用新令牌提交 `PATCH /api/classes/12`，JSON 请求体为 `{"name":"软件工程实验班"}`。再次查询，班名更新且简介保留。修改会真实写入本地数据库。
4. 切换到样例 4，甲班详情应隐藏邀请码。切换到样例 3，查询甲班成员应返回 403。未选择身份且未登录时访问班级列表返回 401。

### 队友如何接入

- 徐浩航负责登录。注册时沿用 `user_account.id` 与 `display_name`，登录成功后返回 `/#classes`。认证成功后更新会话 ID 并将 Long 型用户编号写入 `session.setAttribute("userId", id)`。退出时销毁会话。服务端的 `CLASS_CREATOR_IDS` 指定有建班资格的用户编号，班内权限单独按 `class_member` 判断。若已有其他会话格式，只需对接 `ClassSession.current()`。登录和班级模块共用会话令牌 `class.csrf`。
- 魏建宇与鲍建华可以通过构造函数注入 `com.example.classmgmt.classmanage.service.ClassService`。下表中 A 提供的方法均已实现。按邀请码查询返回 `Optional<Preview>`，为空时提示无效。审批通过后在同一事务内调用 `addMember`，重复加入保留原角色。通知接收人由后端使用 `memberIds(classId)` 获取。
- 每次审核和公告读写都用当前会话身份调用 `isAdmin` 或 `isMember`，避免使用浏览器传入的操作人 ID。移除成员后重新判断。服务之间调用的加人方法不开放为公开 HTTP 接口。

## 班级公告

在“我的班级”选择班级，点击“班级公告”进入 `/notice/index.html?classId=12`。详情地址附带 `noticeId`，便于刷新时恢复。登录会话、班级角色和写请求令牌与班级模块共用。详见[公告接口与演示步骤](notice-backend.md)。

## 全组服务约定

下表供各模块编写和联调 Java 服务，示例 ID 沿用本地测试记录。登录、班级和公告已接入，审批和消息发送待联调。

| 提供方 | 调用方式 | 预期行为与例子 |
| --- | --- | --- |
| B → 全组 | `currentUserId()` | 从会话读取 Long，如 3。未登录返回 401 |
| A → C | `findByInviteCode("A7K29")` | 只返回确认所需的 `{"id":12,"name":"软件工程甲班"}` |
| A → C | `addMember(12L, 3L)` | 在审批事务中加入成员，已存在时不重复添加 |
| A → C、D | `isAdmin(12L, 1L)` 和 `isMember(12L, 1L)` | 都返回 true，管理员也属于本班。针对乙班分别判断 |
| C → D | `queueNotice(12L, 90L)` | 目前由公告模块在发布事务内写入 notice_event，等待消息模块接手投递 |

入班、审批、查询公告的联调示例如下。实际请求使用前一步返回的编号。

```http
POST /api/applications
{"inviteCode":"A7K29"}
201 {"data":{"id":81,"classId":12,"status":"PENDING"}}

PATCH /api/applications/81
{"decision":"APPROVED"}
200 {"data":{"id":81,"classId":12,"status":"APPROVED"}}

GET /api/notices?classId=12&page=1&size=10
200 {"data":{"items":[],"total":0,"unreadCount":0,"page":1,"size":10}}
```

## 全组通用规则

- 请求和响应使用 UTF-8 JSON。ID 使用数字，MySQL 用 BIGINT，Java 用 Long。错误响应含 code 和 message。参数有误返回 400，无权限返回 403，重复申请返回 409。
- 建表顺序为用户、班级与成员、申请与推送、公告与回复。当前用户表仅包含测试身份，后续由 B 扩展。各人提交编号 SQL，A 统一排序，用新脚本修正已执行的脚本。
- 先加载 jQuery 和 /common/api.js，再调用 `api('/api/classes/context')`。写操作格式为 `api('/api/applications', {method:'POST', data:{inviteCode:'A7K29'}})`。对返回的请求使用 .done 和 .fail，页面用 .text() 显示消息。
- B 负责全组会话和服务端 CSRF 校验。公共请求方法读取名为 _csrf 和 _csrf_header 的 meta 标签，为同源写操作附带已有令牌，默认头为 X-CSRF-TOKEN。
- 修改接口前在 PR 写明新旧字段和受影响的模块，调用方同步修改后再合并。
