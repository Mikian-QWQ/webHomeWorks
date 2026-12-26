# 班级公告 · 发布、编辑、删除、提醒、阅读与回复

## 手动演示

1. 按 [README 第 3、4 节](../README.md#3-准备数据库)配置数据库和应用。新库按 00 → 01 → 02 → 07 → 03 → 04 → 05 → 06 → 08 → 09 → 10 初始化，00 后选中 class_management。已有公告表先按下节检查外键。
2. 设置 PUSH_CHANNEL=SIMULATED，启动应用。两个独立浏览器窗口（普通和无痕）各注册一个账号。按 README 第 5 节设置超级管理员，或由现有超级管理员给第一个账号授予建班资格。
3. 班长创建班级并复制邀请码。同学在首页点“加入班级”，提交申请。班长在“审批”中通过申请，再从首页进入“公告”，选班并发布。
4. 同学从首页打开“消息记录”，在“我的消息”里核对新公告的标题和内容。模拟渠道显示“渠道已受理”时，真实手机不会收到消息。
5. 同学返回工作台，进入“公告”。第一次打开该公告时未读减一，再次打开不变。回复“收到”，刷新后回复仍在。班长点“刷新公告”也应看到回复。
6. 退出登录后访问原链接，页面提示登录。未入班、主动退班或已被移出的用户无法读写该班公告。超级管理员也必须是本班管理员才能发布，降为普通成员后只能阅读和回复。
7. 用本班管理员账号打开公告，点“编辑公告”，核对回填的标题和正文并保存修改。成员刷新后应看到新内容，原有回复和已读状态不变，消息记录中没有新增提醒。
8. 点“删除公告”，先取消并确认公告仍在，再核对弹窗中的标题并点“确认删除”。列表和未读数更新，详情清空。已删除的旧链接会提示公告不存在。

## 旧版公告表升级

新库使用新版 06 即可。旧版外键会阻止删除账号或解散班级，重复执行建表脚本不会更新已有外键。请先备份、暂停应用写入，在项目根目录启动 MySQL 客户端并检查：

```sql
USE class_management;
SELECT TABLE_NAME, CONSTRAINT_NAME, DELETE_RULE
FROM information_schema.REFERENTIAL_CONSTRAINTS
WHERE CONSTRAINT_SCHEMA = DATABASE()
  AND TABLE_NAME IN ('notice','notice_read','notice_reply','notice_event')
ORDER BY TABLE_NAME, CONSTRAINT_NAME;
```

仅当四张表各有两条旧外键，名称均为对应表名加 `_ibfk_1` 和 `_ibfk_2`，删除规则均为 `NO ACTION` 或 `RESTRICT` 时，在 `mysql>` 执行一次：

```sql
SOURCE database/upgrade/06_notice_delete_rules.sql
```

再次查询：两条作者外键为 `SET NULL`，其余六条为 `CASCADE` 即可。已有这些规则的库无需升级。若数量、名称或规则与新旧两种情况均不符，先核对各表的 `SHOW CREATE TABLE` 结果。

删除账号时清除该账号的阅读记录，公告和回复保留，作者显示“已注销用户”。解散班级时只清除该班的公告、阅读记录、回复和提醒交接记录。退班不删除历史内容，后续新公告不再给已退班用户建提醒任务。

## 跟着一次发布读代码

| 文件 | 做什么 |
| --- | --- |
| static/notice/notice.js | 发布表单发送班级、标题、正文；编辑表单回填并保存标题、正文；删除前二次确认 |
| notice/NoticeController.java | 接收 JSON、校验格式，从 ClassSession 确定用户 |
| notice/NoticeService.java | 检查本班权限，在一个事务中保存公告、发布人已读记录，调用消息服务并记录交接 |
| notice/NoticeMapper.java | MyBatis 执行 SQL，取回数据库生成的主键 |
| database/06_notice.sql | notice 存正文，notice_read 记录谁读过，notice_reply 存回复，notice_event 记录发布事件和交接时间 |

## 接口联调

根路径为 /api/notices。成功结果在 data 内。写请求带 X-CSRF-TOKEN，令牌来自 GET /api/classes/context 的 data.csrf。切换身份后重新取令牌。

| 方法和相对路径 | 参数或响应 |
| --- | --- |
| POST / | classId、title、body。仅管理员可发。标题最多 50 字，正文最多 2000 字，201 返回详情 |
| GET / | classId 必填。page 从 1 开始，size 默认 10，上限 50。unread=true 只看未读。返回 items、total、unreadCount、page、size |
| GET /{id} | 按公告反查所属班级。返回 id、classId、title、body、author、time |
| PUT /{id} | 仅本班管理员。提交完整的 `{"title":"班会改期","body":"改到周六"}`。两项去除首尾空白后均不能为空，长度上限分别为 50 和 2000 字。200 返回更新后的详情 |
| DELETE /{id} | 仅本班管理员，无需请求体。页面二次确认后发送，成功返回 200 和 `{"data":true}`。重复删除返回 404 |
| PUT /{id}/read | 详情加载后显式标记。以公告编号和用户编号为主键，重复请求保留首次阅读时间 |
| GET /{id}/replies | 回复按编号升序返回 |
| POST /{id}/replies | body 最多 300 字。201 返回 id、author、time、body。页面追加服务端结果 |

根路径调用时不加末尾斜杠。参数错误 400，未登录 401，非成员、越权或令牌失效 403，公告不存在 404，数据库不可用 503。

编辑、删除都由服务端按公告编号查出所属班级，并在事务中锁定班级和公告、核对当前会话的班内角色。本班任一管理员都能管理该班公告，原发布人降级后不再拥有管理权限。请求体不能更改所属班级或作者。

编辑只更新标题和正文，保留发布时间、阅读状态、回复和原提醒事件，不触发再次推送。删除时在同一事务里依次清理该公告的阅读、回复、事件和公告本身，兼容旧版非级联外键，无需为这两个操作新增字段。删除账号和解散班级仍按上文升级旧版外键。两种操作均不改写消息模块的历史提醒或回执。

## 提醒交接与验收

NoticeService 在发布事务里调用 PushService.queueNotice(classId, noticeId, title, body)。消息模块按当时在班的成员建立 NOTICE 任务，包含发布人。相同公告、收件人和渠道只建一条任务。消息记录最多保留 500 字正文，完整正文在公告详情中查看。

handed_off_at 表示消息模块已接手。写任务或写事件失败，公告、发布人已读和任务一起回滚。提交后，实际发送、状态和重试由[消息模块](application.md)管理。旧公告的空交接时间保持原样，不自动向当前成员补发。

在项目根目录运行 .\mvnw.cmd clean verify。NoticeLoginTests 使用两个独立会话，经过注册登录、建班、申请、审批，再验证公告发布、消息记录、去重、阅读、回复和移除后的权限。NoticeTests 覆盖重复阅读、回复、班级隔离、校验、分页和事务回滚。测试使用 H2 和模拟渠道，真实企业微信投递需另行验收。
