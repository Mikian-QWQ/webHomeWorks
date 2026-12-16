# webHomeWorks
小组作业而已QAQ

## 班级人员信息管理系统

打开 [班级管理](http://localhost:8080/class/manage.html) 可建班、修改班名和简介、复制邀请码、查看与移除成员。首页保留环境检查。入班申请、管理员审核和消息记录分别位于 `/application/join.html`、`/application/audit.html` 和 `/message/messages.html`，说明见 [接口说明](docs/api.md)、[入班与消息模块](docs/application.md) 和 [部署说明](docs/deploy.md)。登录由徐浩航模块接入，公告由鲍建华模块接入。

**从基础工程升级**　已有库请先用数据库管理账号在项目目录启动 MySQL 客户端。执行 `USE class_management;` 和 `SHOW COLUMNS FROM user_account LIKE 'student_no';`。仅当查询结果为空时，单独执行一行 `SOURCE database/03_student_no.sql`。再执行 `SOURCE database/04_application.sql` 和 `SOURCE database/05_push.sql` 建立入班申请与消息推送表（脚本可重复执行）。本地测试库可接着执行 `SOURCE database/local/02_student_no.sql` 填写虚构学号。保留原有的班级和账号，无需重复创建数据库或导入 01_demo.sql。

**本地演示**　首次进入会选择首个可用样例账号。右上角可以切换测试身份。甲班管理员可建班和编辑，甲班同学只能查看本班，待入班同学看到空列表。新建的班级会出现在“我的班级”。首页只展示两个固定样例。移除操作会真实写入本地数据库，演示时可在确认框选择取消。

工程名为 `class-management`。使用 JDK 17、MySQL 8、Spring Boot 3.5.13、MyBatis Starter 3.0.5、Maven Wrapper 3.3.4 和 Maven 3.9.11。Bootstrap 5.3.3 与 jQuery 3.7.1 通过 WebJars 打包到本地，首次构建需要联网。

### 1. 在 IDEA 打开项目

选择 File → Open，打开含有 `pom.xml` 的文件夹。选择加载 Maven 项目，在 File → Project Structure 中选择 JDK 17。等待依赖下载完成。每人的 MySQL、数据库账号和密码都在自己的电脑上。

### 2. 初始化自己的数据库

第一次使用时，启动 MySQL 8，在项目根目录打开终端，执行 `mysql --default-character-set=utf8mb4 -u root -p`，按提示输入本机管理员密码。已有同名库时先核对用途和数据，避免向旧库导入测试记录。

在全新的本地环境中，看到 `mysql>` 后逐行执行下面的命令。把密码占位文字替换为自己的随机密码。出现错误时先停止，检查出错语句。

```sql
SOURCE database/00_database.sql
USE class_management;
SOURCE database/01_user.sql
SOURCE database/02_class.sql
SOURCE database/03_student_no.sql
SOURCE database/04_application.sql
SOURCE database/05_push.sql
SOURCE database/local/01_demo.sql
SOURCE database/local/02_student_no.sql
SELECT id, name FROM class_info;
CREATE USER 'class_app'@'localhost' IDENTIFIED BY '替换为自己的随机密码';
GRANT SELECT, INSERT, UPDATE, DELETE ON class_management.* TO 'class_app'@'localhost';
EXIT
```

查询应显示编号 12、13 的两个班级。测试脚本仅用于本地空库，请在同一连接里完整执行。用户、班级、成员三张表中只要有一张已有数据，脚本就会跳过全部测试记录。此时请先核对库名和已有数据，不要清空同学的库。重启无需重新建表。使用图形工具时按上述顺序打开并执行各 SQL 文件，建库后先选中 `class_management`。

### 3. 填入本机配置并运行

先打开 `src/main/java/com/example/classmgmt/Application.java`。右键选择 Modify Run Configuration，或在 Run → Edit Configurations 中添加 Application，选择主类 `com.example.classmgmt.Application`。在 Environment variables 里逐项添加下列值。保存为本机配置，关闭共享选项。

| 变量 | 本地示例 |
| --- | --- |
| DB_URL | `jdbc:mysql://localhost:3306/class_management`，端口按本机设置 |
| DB_USER | `class_app` |
| DB_PASSWORD | 上一步自己设定的数据库密码 |
| SPRING_PROFILES_ACTIVE | `local`，开启本地测试班级接口 |
| CLASS_CREATOR_IDS | 可选。用英文逗号分隔允许建班的用户 ID。本地默认 `1,2`，其他环境默认无人可建班 |
| PUSH_CHANNEL | 可选。`SIMULATED`（默认，仅记录渠道受理，供课堂演示）或 `WECOM`（企业微信群机器人） |
| PUSH_WECOM_WEBHOOK_URL | 使用 `WECOM` 时填写机器人地址，只放在本机或服务器环境变量中 |
| PUSH_MAX_ATTEMPTS | 可选。明确失败后的最大尝试次数，默认 3 |
| PUSH_ALLOWED_RECIPIENT_IDS | 可选。真实渠道的测试收件人用户 ID，英文逗号分隔；留空表示不限制 |

点击 Application.main 旁的绿色三角。也可在已经设置这些环境变量和 JAVA_HOME 的终端中执行 `.\mvnw.cmd spring-boot:run`。macOS 或 Linux 使用 `sh mvnw spring-boot:run`。`.env.example` 只列出变量格式，Spring Boot 不会自动加载该文件。

### 4. 检查是否成功

1. 打开 [班级工作台](http://localhost:8080/)，确认甲班 2 人、乙班 1 人。
2. 按 F12，选择网络面板的 Fetch/XHR，再点“刷新数据”。两个请求都应返回 200，检查时间随之更新。
3. [健康检查](http://localhost:8080/api/health) 返回 `{"status":"UP"}` 表示 Java 服务已响应。[测试班级](http://localhost:8080/api/demo/classes) 从数据库读取记录，只有这一步能验证班级查询。

如果 8080 被占用，先停止之前启动的本项目实例。启动日志出现 `'url' must start with "jdbc"` 时检查 DB_URL 是否填在当前运行配置里。班级请求返回 404 时检查 local 配置，返回 503 时核对 MySQL 是否运行、端口、账号及建表顺序。修改配置后重新启动。

只有本机开发时启用 `local`，本机测试身份可以实际修改开发库。默认环境及 `prod`、`production` 环境关闭测试身份和示例班级接口。正式部署前仍需接入登录，禁止将开发库用于线上服务。

### 5. 入班申请、审核与消息推送（C 模块）

本地演示使用四个样例身份：待入班同学（编号 3）提交申请，甲班管理员（编号 1）审核。默认渠道为 `SIMULATED`，审核结果会写入 `push_log` 并在“消息记录”页显示“渠道已受理”；它不会发送到真实手机。需要真实推送时，申请并配置企业微信机器人，把 `PUSH_CHANNEL` 设为 `WECOM`、`PUSH_WECOM_WEBHOOK_URL` 设为机器人地址，并建议用 `PUSH_ALLOWED_RECIPIENT_IDS` 限定测试收件人。真实渠道尚未在本机验证，交付前应补一次真实终端收件记录。

演示顺序：

1. 打开“入班申请”，使用待入班同学身份输入邀请码 `A7K29`，查询到“软件工程甲班”后提交，状态显示“待审核”；再次提交会收到 409 提示。
2. 打开“入班审核”，切换为甲班管理员，先拒绝并填写原因，再让同学重新申请并通过。通过后班级管理页的成员名单增加一人。
3. 打开“消息记录”，待入班同学可看到审核结果；管理员可切换查看本班推送任务的渠道、尝试次数和受理回执。
4. 公告模块发布公告时，在公告保存事务内调用 `PushService.queueNotice(classId, noticeId, title, content)`，消息模块会按班级成员创建提醒任务，并在公告提交后发送。

### 代码和测试

后端包位于 `src/main/java/com/example/classmgmt/`，网页位于 `src/main/resources/static/`。公共请求方法见 `common/api.js`。参阅 [接口约定](docs/api.md)、[入班与消息模块](docs/application.md) 和 [验证记录](docs/test.md)。

在项目根目录执行 `.\mvnw.cmd clean verify` 或 `sh mvnw clean verify`。先停止正在使用目标 JAR 的进程。自动化测试使用独立的 H2 内存库，实际联调另用 MySQL。请勿提交本机密码、密钥或真实学生信息。把凭据保留在运行环境中，避免放入 src/main/resources。发布时务必先 clean，清除旧的构建产物。
