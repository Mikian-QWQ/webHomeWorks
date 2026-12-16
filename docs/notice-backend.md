# 第二周 · 公告发布、阅读与回复

## 手动演示

1. 按 [README](../README.md) 启动 MySQL，确认已执行 01、02、06、07 脚本。07 只执行一次。旧版测试身份没有登录密码。
2. IDEA 运行 application，打开 http://127.0.0.1:8080/ ，端口以启动日志为准。普通窗口和无痕窗口分别登录同一个班的管理员和普通成员。新注册账号默认没有班级，需要事先准备成员关系。
3. 在“我的班级”选中目标班，点“班级公告”。管理员发布一条新公告。同学点“刷新公告”，记录未读数。打开新公告，未读减一，再点一次数量保持不变。
4. 打开 F12 → 网络 → Fetch/XHR，回复“收到”。查看 POST 请求的 201 响应。管理员刷新原来的详情页，页面会重新打开该公告并显示回复。
5. 退出后访问原链接，页面提示登录。外班用户和已被移出的成员无法读写该班公告。正式登录后身份取自服务端会话，默认没有测试身份选择器。

## 跟着一次发布读代码

| 文件 | 做什么 |
| --- | --- |
| static/notice/notice.js | 表单只发班级、标题、正文，公共 api 方法附带会话令牌 |
| notice/NoticeController.java | 接收 JSON、校验格式，从 ClassSession 确定用户 |
| notice/NoticeService.java | 检查本班权限，在一个事务中保存公告、发布人已读记录、提醒事件 |
| notice/NoticeMapper.java | MyBatis 执行 SQL，取回数据库生成的主键 |
| database/06_notice.sql | notice 存正文，notice_read 记录谁读过，notice_reply 存回复，notice_event 暂存发布事件 |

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

## 待组内联调

已对接主分支的注册、登录、退出、ClassService 和 ClassSession。NoticeLoginTests 使用两个注册账号，调用 ClassService.addMember 模拟审批通过后的入班步骤，验证权限变化。实际审批页面和推送渠道仍需等对应模块接入。

目前 queueNotice 只将 class_id 和 notice_id 写入 notice_event，未向外发送消息。C 模块提供正式队列后，应在同一事务中交接未处理事件并填写 handed_off_at，按公告编号去重，提交后再投递。接收人由服务端确认。

在项目根目录运行 .\mvnw.cmd clean verify。NoticeTests 使用独立 H2 数据库，覆盖重复阅读、回复、按班权限、移除成员、参数校验、分页和事务回滚。
