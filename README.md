# webHomeWorks
小组作业而已QAQ

## 班级人员信息管理系统

首页“我的班级”按当前登录身份展示班级和成员。获得建班资格的账号可以手动建班，班级管理员可以修改班名和简介、复制邀请码、移除成员。选中班级后点击“班级公告”，成员可阅读、回复，管理员可发布。详见[公告演示说明](docs/notice-backend.md)。

工程名为 `class-management`。使用 JDK 17、MySQL 8、Spring Boot 3.5.13、MyBatis Starter 3.0.5、Maven Wrapper 3.3.4 和 Maven 3.9.11。Bootstrap 5.3.3 与 jQuery 3.7.1 通过 WebJars 打包到本地，首次构建需要联网。

### 1. 在 IDEA 打开项目

选择 File → Open，打开含有 `pom.xml` 的文件夹。选择加载 Maven 项目，在 File → Project Structure 中选择 JDK 17。等待依赖下载完成。每人的 MySQL、数据库账号和密码都在自己的电脑上。

### 2. 初始化自己的数据库

第一次使用时，启动 MySQL 8，在项目根目录打开终端，执行 `mysql --default-character-set=utf8mb4 -u root -p`，按提示输入本机管理员密码。已有同名库时先核对用途和数据，避免向旧库导入测试记录。

已有基础表的开发库先用管理员选择 `class_management`，检查 `SHOW COLUMNS FROM user_account;`。若缺少 `account` 和 `password_hash` 两列，执行一次 `SOURCE database/07_user_auth.sql`。已有这两列时跳过，勿重复执行。

已有班级表的开发库还需执行 `SOURCE database/06_notice.sql` 创建缺少的公告表，原有公告保留。

在全新的本地环境中，看到 `mysql>` 后逐行执行下面的命令。把密码占位文字替换为自己的随机密码。出现错误时先停止，检查出错语句。

```sql
SOURCE database/00_database.sql
USE class_management;
SOURCE database/01_user.sql
SOURCE database/02_class.sql
SOURCE database/06_notice.sql
SOURCE database/07_user_auth.sql
SHOW TABLES;
CREATE USER 'class_app'@'localhost' IDENTIFIED BY '替换为自己的随机密码';
GRANT SELECT, INSERT, UPDATE, DELETE ON class_management.* TO 'class_app'@'localhost';
EXIT
```

确认存在用户、班级、成员和四张公告相关表。日常开发无需导入 `database/local/01_demo.sql`，已导入的旧样例账号没有登录密码。

### 3. 填入本机配置并运行

先打开 `src/main/java/com/example/classmgmt/Application.java`。右键选择 Modify Run Configuration，或在 Run → Edit Configurations 中添加 Application，选择主类 `com.example.classmgmt.Application`。在 Environment variables 里逐项添加下列值。保存为本机配置，关闭共享选项。

| 变量 | 本地示例 |
| --- | --- |
| DB_URL | `jdbc:mysql://localhost:3306/class_management`，端口按本机设置 |
| DB_USER | `class_app` |
| DB_PASSWORD | 上一步自己设定的数据库密码 |
| SPRING_PROFILES_ACTIVE | `local`，本机开发环境 |
| CLASS_CREATOR_IDS | 可选。允许建班的用户 ID，用英文逗号分隔。默认无人可建班，示例见下文 |

点击 Application.main 旁的绿色三角。也可在已经设置这些环境变量和 JAVA_HOME 的终端中执行 `.\mvnw.cmd spring-boot:run`。macOS 或 Linux 使用 `sh mvnw spring-boot:run`。`.env.example` 只列出变量格式，Spring Boot 不会自动加载该文件。

### 4. 验证注册和班级管理

1. 打开 [我的班级](http://localhost:8080/#classes)，端口按 IDEA 实际设置调整。点击“注册账号”，用刚注册的账号登录后进入工作台。新用户默认没有班级和建班权限。
2. 打开“我的账号”查看用户编号。由项目负责人核对有权建班的账号，把真实编号写入运行配置的 `CLASS_CREATOR_IDS`，如 `5,8`。重启后重新登录，只有这些账号会显示“创建班级”。不要预先授权尚未注册的编号。
3. 点击“创建班级”，填写班名与简介。创建者自动成为班级管理员。复制邀请码，编辑班级后刷新检查结果。已有班级的管理权限取决于成员表中的班内角色。
4. 普通成员可查看名单，无法编辑、移除或查看邀请码。管理员移除成员前需要确认，最后一名管理员不能移除。被移除的成员再次请求该班公告时会收到 403。
5. 若提示无法连接，核对 MySQL、运行端口、数据库变量与 07 脚本。健康检查 `/api/health` 只验证 Java 服务。正式环境不要启用 `local` 或导入样例数据。

### 代码和测试

后端包位于 `src/main/java/com/example/classmgmt/`，网页位于 `src/main/resources/static/`。公共请求方法见 `common/api.js`。参阅 [接口约定](docs/api.md) 和 [验证记录](docs/test.md)。

在项目根目录执行 `.\mvnw.cmd clean verify` 或 `sh mvnw clean verify`。先停止正在使用目标 JAR 的进程。自动化测试使用独立的 H2 内存库，实际联调另用 MySQL。请勿提交本机密码、密钥或真实学生信息。把凭据保留在运行环境中，避免放入 src/main/resources。发布时务必先 clean，清除旧的构建产物。
