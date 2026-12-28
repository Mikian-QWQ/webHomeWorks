# 班级人员信息管理系统

班级管理员创建班级、分享邀请码并审批入班申请。同学用邀请码确认班级，提交申请后可以查看审批进度和结果。审批通过后，系统自动将同学加入成员名单。

[项目架构图与文件说明](docs/architecture.html) · [本地运行](#2-运行环境) · [升级已有数据库](#已有数据库) · [设置超级管理员](#设置超级管理员) · [验证入班流程](#5-验证入班流程) · [可选配置](#6-可选配置) · [测试与部署](#7-测试与部署)

## 1. 功能与权限

| 页面 | 可以做什么 |
| --- | --- |
| 我的班级 | 成员可搜索名单、按角色筛选。普通成员可以退出班级，班级管理员可编辑班级、复制邀请码和移除成员 |
| 权限管理 | 超级管理员可管理本地账号、授予或收回建班权限、调整班级管理员、解散班级 |
| 加入班级 | 输入邀请码查询班名、提交申请、查看历史记录。被拒绝后可以重新申请 |
| 审批 | 本班管理员可按状态查看申请、通过或拒绝申请。拒绝时必须填写原因 |
| [公告](docs/notice-backend.md) | 本班管理员发布公告，成员查看未读、阅读、回复并接收提醒 |
| 消息记录 | 同学可查看审批结果，管理员还可查看本班推送任务、尝试次数和渠道回执 |
| 我的账号 | 上传或更换头像、查看用户编号、修改密码。配置邮件服务后，可绑定或解绑邮箱、通过邮箱找回密码 |

默认推送渠道为 `SIMULATED`，可在网页查看消息和模拟回执，不会向外部群聊发送消息。

## 2. 运行环境

准备 **JDK 17**、**MySQL 8**（含 `mysql` 命令行客户端）和浏览器。将 `JAVA_HOME` 指向 JDK 17，启动 MySQL 服务。

项目使用 Spring Boot、MyBatis 和 MySQL。Spring Boot 直接提供 HTML、CSS 和 JavaScript，Bootstrap 和 jQuery 由 WebJars 加载。仓库自带 Maven Wrapper，首次构建需联网下载依赖，无需安装 Maven 或 Node.js。

以下命令都从包含 `pom.xml` 的项目根目录执行。数据库已更新的同学可以直接[启动应用](#4-启动应用)。

## 3. 准备数据库

应用不会自动建表。先从项目根目录连接 MySQL，确保客户端能找到 `database/` 中的脚本。

```sh
mysql -u root -p
```

需要指定主机、端口和字符集时，也可以使用下面的命令。

```sh
mysql --default-character-set=utf8mb4 -h localhost -P 3306 -u root -p
```

看到 `mysql>` 后执行下方查询。返回空结果时按[新数据库](#新数据库)操作，已建库则按[已有数据库](#已有数据库)升级。

```sql
SHOW DATABASES LIKE 'class_management';
```

### 新数据库

在 `mysql>` 下逐行执行。

```sql
SOURCE database/00_database.sql
USE class_management;
SOURCE database/01_user.sql
SOURCE database/02_class.sql
SOURCE database/07_user_auth.sql
SOURCE database/03_student_no.sql
SOURCE database/04_application.sql
SOURCE database/05_push.sql
SOURCE database/06_notice.sql
SOURCE database/08_third_party_auth.sql
SOURCE database/09_account_email.sql
SOURCE database/10_class_creator.sql
```

完成后跳到[应用账号](#应用账号)。正常注册和建班无需导入 `database/local/` 下的演示数据。

### 已有数据库

先备份，再在 `mysql>` 下检查表和字段。如果之前已执行 00、01、02、07、08、09，通常只需按顺序补 03、04、05、06、10，并检查旧版用户表是否缺少头像字段。邮箱解绑复用原有的 `account_email` 表。

```sql
USE class_management;
SHOW TABLES;
SHOW COLUMNS FROM user_account;
```

对照下表，从上面的脚本清单中只执行缺少的项。**03 和 07 会添加字段，不能重复执行。**

| 检查结果 | 需要执行的脚本 |
| --- | --- |
| 缺少 `user_account` | 01，执行后再检查用户表字段 |
| 缺少 `class_info` 或 `class_member` | 02 |
| `account` 和 `password_hash` 都不存在 | 07。若只缺一列，先检查上次迁移的中断原因 |
| 缺少 `user_account.student_no` | 03 |
| 缺少 `user_account.avatar_url` | 用有 ALTER 权限的账号选中当前库后，执行一次 `SOURCE database/upgrade/11_avatar.sql`。新库的 01 已包含此字段 |
| 缺少 `class_application` | 04 |
| 缺少 `push_log` | 05 |
| 尚未建公告表 | 06。已有公告表请先[检查旧版外键](docs/notice-backend.md#旧版公告表升级)，重复执行 06 不会更新外键 |
| 缺少 `third_party_account` | 08 |
| 缺少 `account_email` | 09 |
| 缺少 `class_creator` | 10 |

<details>
<summary>可选：清空本地测试库并重建</summary>

**以下命令会永久删除整个同名库和应用数据库账号。** 仅在确认它们专用于本项目且无需保留数据时执行。随后按新数据库步骤重建并更新 `.env` 中的密码。重建后先清空旧的超级管理员编号，注册并核对新账号后再设置。

```sql
DROP DATABASE IF EXISTS class_management;
DROP USER IF EXISTS 'class_app'@'localhost';
```

</details>

### 应用账号

已有数据库账号且权限齐全时，执行 `EXIT` 退出即可。首次配置时，在 MySQL 8.0.18 及以上版本执行下列命令，保存第一条命令生成的随机密码供应用连接。

```sql
CREATE USER 'class_app'@'localhost' IDENTIFIED BY RANDOM PASSWORD;
GRANT SELECT, INSERT, UPDATE, DELETE ON class_management.* TO 'class_app'@'localhost';
EXIT
```

## 4. 启动应用

首次运行时，在项目根目录把 [.env.example](.env.example) 复制为 `.env`。已有 `.env` 时直接编辑，保留原配置。

```ini
DB_URL=jdbc:mysql://localhost:3306/class_management
DB_USER=class_app
DB_PASSWORD=填入上一步生成的数据库密码
```

使用默认端口和账号时，**只需填写 `DB_PASSWORD`**。每行写一项 `KEY=value`，不用加引号。如果密码中有反斜杠 `\`，请写成 `\\`。

| 启动方式 | 在项目根目录运行 |
| --- | --- |
| Windows PowerShell | `.\mvnw.cmd spring-boot:run` |
| macOS / Linux | `sh mvnw spring-boot:run` |
| IntelliJ IDEA | 选用 JDK 17，直接运行 [Application.java](src/main/java/com/example/classmgmt/Application.java) |

看到 `Started Application` 后打开[班级工作台](http://localhost:8080/)。[健康检查](http://localhost:8080/api/health) 只检查服务状态，注册并重新登录可验证数据库读写。

应用启动时会读取**工作目录**中的 `.env`。IDEA 的工作目录应为项目根目录。修改文件后重启即可。若配置没有生效，检查终端或 IDEA 中是否已设置同名环境变量，它们的优先级更高。

## 5. 验证入班流程

### 设置超级管理员

先[注册账号](http://localhost:8080/user/login.html#register)，在[我的账号](http://localhost:8080/user/profile.html)核对**用户编号**。将一名已注册用户的编号写入 `.env`，然后重启应用。例如要指定 6 号用户，可填写以下内容。

```ini
SUPER_ADMIN_ID=6
```

超级管理员可以直接建班。在“我的班级”点击[权限管理](http://localhost:8080/class/admin.html)，后续授权无需修改配置或重启，相关用户刷新页面即可看到变化。

- **账号管理**列出所有本地注册账号，可按姓名、登录账号或编号搜索。收回建班权限只限制新建班级，已有班级的角色不变。
- **删除账号**需要输入完整登录账号确认，删除后无法恢复。系统会清除该用户的建班权限、成员关系、入班申请、收件记录和邮箱绑定，并解除 GitHub 绑定。班级和其他账号都会保留。
- 超级管理员不能删除自己。若目标用户是某班唯一的管理员，先在“班级管理 → 管理成员”中指定另一名管理员。删除班级创建者时，系统会把班级转交给其余管理员中用户编号最小的一位。
- **班级管理**列出全部班级。点击“管理成员”调整班内角色，每班至少要保留一名管理员。
- **解散班级**仅限超级管理员。核对班级编号并输入完整班名后，系统永久删除该班的成员关系、入班申请、公告及回复和站内消息记录，保留所有账号。已发送到外部群聊的消息无法撤回。

旧版 `CLASS_CREATOR_IDS` 仅在未设置 `SUPER_ADMIN_ID` 时生效。切换后请在网页上重新授权需要建班的人员。授权记录保存在 `class_creator` 表。

### 用两个窗口模拟管理员和同学

1. **管理员**在[我的班级](http://localhost:8080/#classes)点击“创建班级”，保存后复制邀请码。创建者自动成为本班管理员。
2. **同学**在无痕窗口注册第二个账号，打开[加入班级](http://localhost:8080/application/join.html)，输入邀请码，点击“查询班级”，核对班名后提交申请。
3. **管理员**回到普通窗口，在[审批](http://localhost:8080/application/audit.html)中选择班级并通过申请。刷新成员名单，应能看到第二个账号。
4. **同学**在无痕窗口打开[消息记录](http://localhost:8080/message/messages.html)查看结果，回到“我的班级”确认已入班。

普通成员可在“我的班级”选择班级，点击“退出班级”并确认。退出只解除自己的成员关系，保留申请和消息历史。重新入班需再次提交申请。

### 个人头像

在“我的账号”选择不超过 2 MB 的 JPG、PNG 或 WebP 图片。预览居中裁剪效果后点击“保存头像”。头像在账号页、工作台和班级成员名单显示，仅本人及同班同学可访问。未上传或文件缺失时显示姓名首字。

应用在工作目录下自动创建 `uploads/avatars/`，保存 256 × 256 的 PNG 图片，`user_account.avatar_url` 只保存访问路径。更换头像或删除账号后会清理旧图片。Git 忽略 `uploads/`，备份或迁移已有账号时请同时保留该目录和数据库。

## 6. 可选配置

以下配置都可以写在同一个 `.env` 文件中，修改后重启应用。端口默认是 `8080`，可用 `SERVER_PORT` 修改。Git 已忽略 `.env`，请勿在 `.env.example` 中填写真实密码或密钥。

### 6.1 QQ 邮箱与密码找回

为发件邮箱开启 SMTP，设置完整邮箱地址 `QQ_MAIL_ADDRESS` 和独立授权码 `QQ_MAIL_AUTH_CODE`。服务通过 `smtp.qq.com:465` 发信。

用户在“我的账号”绑定邮箱后，即可通过[忘记密码](http://localhost:8080/user/password.html)重置密码。换绑时先用当前密码和原邮箱收到的验证码解绑，再绑定新邮箱。解绑后旧验证码失效，重新绑定前无法通过邮件找回密码。

### 6.2 GitHub 登录

设置 OAuth App 的 `GITHUB_CLIENT_ID` 和 `GITHUB_CLIENT_SECRET`，扫码登录还需开启 Device Flow。浏览器授权的默认回调地址为 `http://localhost:8080/api/auth/github/callback`。使用默认值时省略 `GITHUB_REDIRECT_URI`，自定义时与 OAuth App 登记的地址保持一致。首次授权需绑定已有账号或注册新账号，详见[账号联调](docs/auth.md)。

### 6.3 企业微信群推送

设置 `PUSH_CHANNEL=WECOM` 和 `PUSH_WECOM_WEBHOOK_URL`。联调时可用 `PUSH_ALLOWED_RECIPIENT_IDS` 限定哪些用户的消息会触发推送。机器人会把内容发到对应群聊，群成员都能看到。重试策略和回执说明见[入班审核与消息推送](docs/application.md)。

## 7. 测试与部署

| 任务 | Windows PowerShell | macOS / Linux |
| --- | --- | --- |
| 运行后端测试并打包 | `.\mvnw.cmd clean verify` | `sh mvnw clean verify` |
| 构建成功后运行浏览器回归 | `python e2e/run.py` | `python3 e2e/run.py` |

后端测试使用 H2 内存库，报告位于 `target/surefire-reports/`。浏览器回归另需 Chrome 和 Python，先在虚拟环境中安装 `playwright==1.56.0`。脚本会启动独立测试服务，截图保存到 `.local/after/`。历史结果见[验证记录](docs/test.md)。

- **开发** · [后端源码](src/main/java/com/example/classmgmt/) · [前端页面](src/main/resources/static/) · [数据库脚本](database/) · [接口约定](docs/api.md)
- **部署** · [Linux 部署与回滚](docs/deploy.md) · [systemd 服务](deploy/class-management.service) · [Nginx 配置](deploy/nginx-location.conf)

部署时按本文第 3 节核对完整表结构。应用默认监听 `127.0.0.1:8080`，可由同机 Nginx 提供 HTTPS。生产环境请关闭 `local` 演示模式。
