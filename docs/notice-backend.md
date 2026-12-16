# 第二周 · 公告发布、阅读与回复

## 手动演示

1. 启动 MySQL。已初始化的库检查 user_account.student_no 和 notice 表。缺少学号列时执行一次 database/03_student_no.sql，缺少公告表时执行 database/06_notice.sql。保留原有班级和成员。全组建库顺序按编号，单独联调本模块只依赖 01、02、03 和本地样例 database/local/01_demo.sql。
2. IDEA 运行已有的 application 配置，启用 local。打开 http://127.0.0.1:8080/notice/index.html 。两个窗口分别用普通模式和无痕模式，避免共用会话。
3. 普通窗口选甲班管理员，发布一条新公告。无痕窗口选甲班同学，刷新列表，记录未读数。点开新公告，未读减一，再点一次数量保持不变。
4. 打开 F12 → 网络 → Fetch/XHR，回复“收到”。查看 POST 请求的 201 响应。管理员刷新后打开同一条公告，应看到回复。无痕窗口切到乙班管理员，甲班公告应不可见。
5. 当前身份由组长的本地样例会话提供。登录模块接入后从服务端 userId 读取身份。公告和回复已经写入 MySQL，关闭浏览器后重新选择同一身份可复查。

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

基于 feature-class-management 的 71ca5be，使用 ClassService 和 ClassSession。第一周页面保留在 feature-notice-preview 分支，合并时采用本版的 /notice/index.html，避免旧的 local 静态文件覆盖。

目前 queueNotice 只将 class_id 和 notice_id 写入 notice_event，未向外发送消息。C 模块提供正式队列后，应在同一事务中交接未处理事件并填写 handed_off_at，按公告编号去重，提交后再投递。接收人由服务端确认。真实账号、审批入班和消息送达需另做全组联调。

在项目根目录运行 .\mvnw.cmd clean verify。NoticeTests 使用独立 H2 数据库，覆盖重复阅读、回复、按班权限、移除成员、参数校验、分页和事务回滚。
