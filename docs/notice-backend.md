# 班级公告 · 发布、提醒、阅读与回复

## 手动演示

1. 参考 [README](../README.md) 第 3、4、9 节。新库按 00 → 01 → 02 → 07 → 03 → 04 → 05 → 06 → 08 → 09 初始化，00 后选中 class_management。已有库先检查表和列，只补缺项。发布公告依赖 05 的 push_log 和 06 的公告表。
2. 设置数据库连接和 PUSH_CHANNEL=SIMULATED，启动应用。两个独立浏览器窗口（普通和无痕）各注册一个账号。按 README 第 6 节给第一个账号配置建班资格，重启后重新登录。
3. 班长创建班级并复制邀请码。同学在首页点“加入班级”，提交申请。班长在“审批”中通过申请，再从首页进入“公告”，选班并发布。
4. 同学从首页打开“消息记录”，在“我的消息”里核对新公告的标题和内容。模拟渠道显示“渠道已受理”时，真实手机不会收到消息。
5. 同学返回工作台，进入“公告”。第一次打开该公告时未读减一，再次打开不变。回复“收到”，刷新后回复仍在。班长点“刷新公告”也应看到回复。
6. 退出后访问原链接，页面提示登录。外班用户和已被移出的成员无法读写该班公告。

## 跟着一次发布读代码

| 文件 | 做什么 |
| --- | --- |
| static/notice/notice.js | 表单只发班级、标题、正文，公共 api 方法附带会话令牌 |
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
| PUT /{id}/read | 详情加载后显式标记。以公告编号和用户编号为主键，重复请求保留首次阅读时间 |
| GET /{id}/replies | 回复按编号升序返回 |
| POST /{id}/replies | body 最多 300 字。201 返回 id、author、time、body。页面追加服务端结果 |

根路径调用时不加末尾斜杠。参数错误 400，未登录 401，非成员、越权或令牌失效 403，公告不存在 404，数据库不可用 503。

## 提醒交接与验收

NoticeService 在发布事务里调用 PushService.queueNotice(classId, noticeId, title, body)。消息模块按当时在班的成员建立 NOTICE 任务，包含发布人。相同公告、收件人和渠道只建一条任务。消息记录最多保留 500 字正文，完整正文在公告详情中查看。

handed_off_at 表示消息模块已接手。写任务或写事件失败，公告、发布人已读和任务一起回滚。提交后，实际发送、状态和重试由[消息模块](application.md)管理。旧公告的空交接时间保持原样，不自动向当前成员补发。

在项目根目录运行 .\mvnw.cmd clean verify。NoticeLoginTests 使用两个独立会话，经过注册登录、建班、申请、审批，再验证公告发布、消息记录、去重、阅读、回复和移除后的权限。NoticeTests 覆盖重复阅读、回复、班级隔离、校验、分页和事务回滚。测试使用 H2 和模拟渠道，真实企业微信投递需另行验收。
