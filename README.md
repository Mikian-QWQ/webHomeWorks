# 班级人员信息管理系统

这份指南适用于包含 `database/09_account_email.sql` 的版本。**第一次在 Windows 上搭建，按第 1–6 节操作**，完成后可以注册、登录、创建和管理班级。第 6.1 节启用 QQ 邮箱找回密码，第 7 节启用 GitHub 扫码登录。两项服务均可选，未配置时仍可注册、登录和修改密码。

| 你的情况 | 从哪里开始 |
| --- | --- |
| 新电脑，拿到源码 ZIP 或仓库副本 | 第 1 节检查文件和环境 |
| 之前建过 `class_management` 库 | 第 2 节检查已有库，按第 3B 节升级 |
| 已经搭建好，今天只想重新运行 | 确认 MySQL 正在运行，再执行第 4 节 |
| 使用 IntelliJ IDEA | 建库后按第 4A 节保存本机配置，之后直接点运行 |
| 使用 macOS / Linux 终端 | 第 2、3 节建库后，按第 8 节启动 |
| 要联调学号、审批、推送或公告 | 第 9 节核对 03–06 脚本和对应模块 |

## 1. 准备源码和工具

### 1.1 找到项目根目录

- **拿到 ZIP**：完整解压到本机可写目录。不要在压缩包预览窗口中运行。进入能同时看到 `pom.xml`、`mvnw.cmd`、`src` 和 `database` 的那一层，在资源管理器地址栏输入 `powershell` 并回车。
- **从 GitHub 获取**：在[项目仓库](https://github.com/Mikian-QWQ/webHomeWorks)中选择已发布本版代码的分支或提交，再用 **Code → Download ZIP**。若拿到的是同学发来的未发布版本，直接用对方提供的完整源码包。远程仓库不包含他人本地尚未提交的文件。

在刚打开的 PowerShell 中检查文件。后文的项目命令均从这个目录运行。

```powershell
$required = @(
    'pom.xml', 'mvnw.cmd', '.mvn/wrapper/maven-wrapper.properties',
    'database/00_database.sql', 'database/01_user.sql', 'database/02_class.sql',
    'database/07_user_auth.sql', 'database/08_third_party_auth.sql', 'database/09_account_email.sql',
    'src/main/java/com/example/classmgmt/user/GithubAuthController.java',
    'src/main/java/com/example/classmgmt/user/PasswordController.java',
    'src/main/resources/static/user/password.html', 'src/main/resources/static/user/password.js',
    'src/main/resources/static/index.html', 'src/main/resources/static/vendor/qrcodegen.js'
)
$missing = $required | Where-Object { -not (Test-Path -LiteralPath $_) }
if ($missing) { throw "缺少文件，请检查目录或源码版本：$($missing -join ', ')" }
Write-Host '项目文件检查通过'
```

若只有 08 或 GitHub 相关文件缺失，请获取包含这些文件的版本。复制单个 SQL 文件无法补齐后端和网页代码。

### 1.2 安装并检查环境

| 工具 | 安装时要做什么 |
| --- | --- |
| [JDK 17](https://adoptium.net/temurin/releases/?version=17) | 安装 JDK，启用安装器中的 `JAVA_HOME` 和 PATH 选项。项目需要 `javac` |
| [MySQL Community Server 8](https://dev.mysql.com/downloads/mysql/) | 推荐 8.4 LTS。安装服务端和 `mysql` 命令行客户端，记下管理员密码和端口，默认 3306。Windows 上建议注册并启动 MySQL 服务 |
| 浏览器 | 使用近期版本的 Chrome、Edge 或 Firefox。Chrome 也是自动化浏览器测试的默认选择 |

项目自带 Maven Wrapper。首次构建需联网访问 Maven Central，下载 Maven 3.9.11 和项目依赖。无需单独安装 Maven、Node.js、npm 或前端开发服务器。Python 只用于第 10 节的浏览器测试。

安装完工具后重新打开项目根目录的 PowerShell，执行以下检查。

```powershell
$env:JAVA_HOME
& "$env:JAVA_HOME\bin\java.exe" -version
& "$env:JAVA_HOME\bin\javac.exe" -version
mysql --version
.\mvnw.cmd -v
```

Java、javac 和 Maven 显示的 Java 版本都应为 17，MySQL 客户端应为 8.x。若命令找不到或电脑装了多套 Java，可在当前终端临时指定实际安装路径，再重新检查。

```powershell
$env:JAVA_HOME = Read-Host '输入 JDK 17 的安装目录，不包含 bin，不加引号'
$mysqlBin = Read-Host '输入 MySQL Server 的 bin 目录，不加引号'
$env:Path = "$env:JAVA_HOME\bin;$mysqlBin;$env:Path"
```

## 2. 连接 MySQL，判断是否需要建库

在项目根目录的 **PowerShell** 中执行。若 MySQL 端口不是 3306，请同步修改后文的连接命令和 JDBC 地址。

```powershell
mysql --default-character-set=utf8mb4 -h localhost -P 3306 -u root -p
```

按提示输入 MySQL 管理员密码，看到 `mysql>` 后，在 **MySQL 客户端** 里执行下面两句。这里的 `root` 只用于建库、升级和授权。

```sql
SELECT VERSION();
SHOW DATABASES LIKE 'class_management';
```

- 显示 `Empty set`，执行 **3A**。
- 已有 `class_management`，确认是本项目的库，备份重要数据后执行 **3B**。若同名库属于其他项目，请先改用独立的 MySQL 实例。

## 3. 初始化数据库并准备应用账号

项目关闭了自动建表。下面的 `SOURCE` 是 MySQL 客户端命令，每行单独执行，路径相对于启动 `mysql` 时的目录。遇到 `ERROR` 先停下来，按第 11 节排查。

### 3A. 全新数据库

在 `mysql>` 下依次执行。

```sql
SOURCE database/00_database.sql
USE class_management;
SOURCE database/01_user.sql
SOURCE database/02_class.sql
SOURCE database/07_user_auth.sql
SOURCE database/08_third_party_auth.sql
SOURCE database/09_account_email.sql
```

以上是本版的完整启动脚本。03–06 属于其他模块，账号和班级功能不依赖它们。整组联调见第 9 节。新库直接继续 **3C**，不要再运行 3B。

### 3B. 已有开发库

在 `mysql>` 下先检查已有结构。

```sql
USE class_management;
SHOW TABLES;
SHOW COLUMNS FROM user_account;
```

| 检查结果 | 操作 |
| --- | --- |
| 缺少 `user_account` | 先执行 `SOURCE database/01_user.sql`，再检查用户字段 |
| 缺少 `class_info` 或 `class_member` | 执行 `SOURCE database/02_class.sql` |
| `account` 和 `password_hash` 两列都不存在 | 执行一次 `SOURCE database/07_user_auth.sql` |
| 这两列都已存在 | 跳过 07。若只存在其中一列，先检查上次迁移为何中断，避免重复添加字段 |
| 缺少 `third_party_account` | 完成 07 后执行 `SOURCE database/08_third_party_auth.sql` |
| 缺少 `account_email` | 完成 07 后执行 `SOURCE database/09_account_email.sql` |

已经启用 GitHub 登录的开发库通常只需补 09。保留旧用户、学号和其他模块的表。日常开发不需要导入 `database/local/01_demo.sql`，其中的演示身份没有登录密码。

### 3C. 核对表和应用账号

新库和已有库都执行下面的检查。

```sql
USE class_management;
SHOW TABLES;
SHOW COLUMNS FROM user_account;
SHOW CREATE TABLE third_party_account;
SHOW CREATE TABLE account_email;
SELECT User, Host FROM mysql.user WHERE User = 'class_app';
```

应至少有 `user_account`、`class_info`、`class_member`、`third_party_account`、`account_email` 五张表。用户表应有 `account` 和 `password_hash`。第三方绑定表应有指向用户表的外键，以及 `(provider, provider_user_id)`、`(user_id, provider)` 两个唯一约束。邮箱表中的用户编号和邮箱地址各自唯一。

若没有 `class_app@localhost`，在 MySQL 8.0.18 及以上执行下面一条命令。**立即将结果中 generated password 一列保存到本机密码管理器**，第 4 节会用到。已有该账号时沿用原密码，跳过创建语句。

```sql
CREATE USER 'class_app'@'localhost' IDENTIFIED BY RANDOM PASSWORD;
```

授予本项目库所需权限并退出。

```sql
GRANT SELECT, INSERT, UPDATE, DELETE ON class_management.* TO 'class_app'@'localhost';
SHOW GRANTS FOR 'class_app'@'localhost';
EXIT
```

回到 **PowerShell**，用刚才的应用账号验证连接。输入的是 `class_app` 的数据库密码。能看到五张项目表后再启动应用。

```powershell
mysql -h localhost -P 3306 -u class_app -p -D class_management -e "SHOW TABLES;"
```

## 4. 配置并启动应用

建库后**任选一种方式**。使用 IntelliJ IDEA 时按 4A 操作，完成后直接进入第 5 节，无需在 PowerShell 里再设一遍变量或启动第二个服务。

**首次启动只需要前三项数据库配置。** 新库还没有用户，先跳过建班授权，注册后按第 6 节添加自己的用户编号。暂时没有 GitHub 凭据也可以注册和使用密码登录。[.env.example](.env.example) 只列出变量说明，项目不会自动加载 `.env`。

| 环境变量 | 本地配置值 | 何时设置 |
| --- | --- | --- |
| `DB_URL` | `jdbc:mysql://localhost:3306/class_management` | 必填，3306 按 MySQL 实际端口调整 |
| `DB_USER` | `class_app` | 必填 |
| `DB_PASSWORD` | 第 3C 节保存的 `class_app` 数据库密码 | 必填 |
| `CLASS_CREATOR_IDS` | “我的账号”中的用户编号，多个用英文逗号分隔 | 建班时需要。例如 `1,2` 仅允许编号 1 和 2 的用户建班，请按实际授权填写 |
| `GITHUB_CLIENT_ID` | GitHub OAuth App 的 Client ID | 启用扫码或浏览器授权时必填 |
| `GITHUB_CLIENT_SECRET` | 同一个 OAuth App 的 Client Secret | 启用扫码或浏览器授权时必填 |
| `GITHUB_REDIRECT_URI` | `http://localhost:8080/api/auth/github/callback` | 默认地址可省略，不能填空字符串 |
| `SERVER_PORT` | `8080` | 默认端口可省略 |
| `SPRING_PROFILES_ACTIVE` | `local` | 仅在本机需要演示接口时设置，正式环境禁用 `local` |
| `QQ_MAIL_ADDRESS` | 已开启 SMTP 的完整 QQ 发件邮箱地址 | 启用邮箱验证和密码找回时必填 |
| `QQ_MAIL_AUTH_CODE` | 发件邮箱生成的独立 SMTP 授权码 | 与上一项一起设置，切勿填 QQ 登录密码 |

如果修改 `SERVER_PORT`，请把下文浏览器地址中的 `8080` 换成新端口。启用 GitHub 登录时，还要让 `GITHUB_REDIRECT_URI` 与 GitHub 后台登记的回调地址完全一致。

### 4A. IntelliJ IDEA（保存配置，以后直接运行）

1. 选择 **File → Open**，打开包含 `pom.xml` 的项目根目录，按提示加载 Maven 项目，等待依赖下载完成。在 **File → Project Structure → Project** 将 SDK 设为 JDK 17。
2. 选择 **Run → Edit Configurations…（运行 → 编辑配置）**。若已有 `Application` 配置，选中它即可。否则点击 **+ → Application（应用程序）**，按下表填写。

   | 配置项 | 填写内容 |
   | --- | --- |
   | Name | `班级管理-本地`，也可自定义 |
   | JRE / Java | JDK 17 或已设为 17 的 Project SDK |
   | Main class | `com.example.classmgmt.Application` |
   | Use classpath of module | 选择包含主类的 `class-management` 模块 |
   | Working directory | `$PROJECT_DIR$`，即含 `pom.xml` 的目录 |

3. 找到 **Environment variables（环境变量）**。如果看不到，点击 **Modify options（修改选项）→ Environment variables**。点击输入框右侧的编辑按钮，用 **+** 逐行添加第 4 节表格中的变量。左侧填变量名，右侧填实际值，无需引号或 `$env:` 前缀。不需要的可选项直接跳过。

4. 点击 **OK → Apply → OK**，保持 **Store as project file（存储为项目文件）** 未勾选。密码和密钥只留在本机，不要分享运行配置或截图。
5. 在 **View → Tool Windows → Maven** 中展开 **class-management → Lifecycle**，双击 **clean**。完成后在右上角选中刚保存的配置，点击绿色 **Run ▶**，也可点击 **Debug** 调试。
6. 在 **Run** 窗口看到 `Started Application` 后，打开 [http://localhost:8080/](http://localhost:8080/)。停止时点击红色 **Stop ■**。下次运行可复用这份配置。修改变量后，停止旧进程，重复第 5 步让配置生效。

### 4B. Windows PowerShell（当前终端生效）

在项目根目录的 PowerShell 中复制执行整段命令。数据库密码和 Client Secret 均隐藏输入。**第一次启动新库时，用户编号直接按回车。** 如果还没有配置 GitHub OAuth App，Client ID 也按回车跳过。只有明确输入 `y` 才会启用 `local` 演示接口。

```powershell
# 数据库连接（必填）
$env:DB_URL = 'jdbc:mysql://localhost:3306/class_management'
$env:DB_USER = 'class_app'
$env:DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host '输入 class_app 的数据库密码' -AsSecureString)).Password

# 应用端口和本地联调模式
$env:SERVER_PORT = '8080'
$env:SPRING_PROFILES_ACTIVE = $null
if ((Read-Host '需要启用本机演示接口吗？输入 y 启用，回车跳过') -eq 'y') {
    $env:SPRING_PROFILES_ACTIVE = 'local'
}

# 建班权限（可选）
$env:CLASS_CREATOR_IDS = Read-Host '输入获准建班的用户编号，多个用英文逗号分隔，新库按回车跳过'

# GitHub 扫码登录和浏览器授权（可选）
$env:GITHUB_REDIRECT_URI = "http://localhost:$($env:SERVER_PORT)/api/auth/github/callback"
$env:GITHUB_CLIENT_SECRET = $null
$env:GITHUB_CLIENT_ID = Read-Host '输入 GitHub OAuth App 的 Client ID，回车跳过 GitHub 登录'
if (-not [string]::IsNullOrWhiteSpace($env:GITHUB_CLIENT_ID)) {
    $env:GITHUB_CLIENT_SECRET = [System.Net.NetworkCredential]::new('', (Read-Host '输入 GitHub OAuth App 的 Client Secret' -AsSecureString)).Password
}

# QQ 邮箱发信（可选，授权码获取方式见第 6.1 节）
$env:QQ_MAIL_AUTH_CODE = $null
$env:QQ_MAIL_ADDRESS = Read-Host '输入完整的 QQ 发件邮箱地址，回车跳过邮件功能'
if (-not [string]::IsNullOrWhiteSpace($env:QQ_MAIL_ADDRESS)) {
    $env:QQ_MAIL_AUTH_CODE = [System.Net.NetworkCredential]::new('', (Read-Host '输入 QQ 邮箱 SMTP 授权码' -AsSecureString)).Password
}

# 清理旧文件、构建并启动
.\mvnw.cmd clean verify
if ($LASTEXITCODE -ne 0) { throw '构建失败，请先检查上方 Maven 错误' }
& "$env:JAVA_HOME\bin\java.exe" -jar .\target\class-management-0.0.1-SNAPSHOT.jar
```

看到 `BUILD SUCCESS` 表示构建完成。随后出现 `Started Application` 表示应用已启动。保留该终端，用浏览器打开 [http://localhost:8080/](http://localhost:8080/)。前端由 Spring Boot 提供，直接双击 `index.html` 无法使用接口。

- **停止**：在运行服务的终端按 `Ctrl+C`。
- **再次运行**：同一终端的变量仍有效，停掉旧服务后可执行 `.\mvnw.cmd clean spring-boot:run`。新开终端需重新配置环境变量。先 clean 可清除 `target/` 中的过期页面。
- **配置保存**：PowerShell 的 `$env:` 赋值只对当前进程及其子进程有效。另一个终端里的变量不会自动同步到已打开的 IDEA。

## 5. 验证页面、数据库和登录

1. 打开[健康检查](http://localhost:8080/api/health)，应返回 `{"status":"UP"}`。它仅检查 Java 服务，接下来用注册和登录验证数据库。
2. 打开[注册页](http://localhost:8080/user/login.html#register)，填写显示名称、账号和密码，点击“注册并进入工作台”。账号允许 3–32 位英文字母、数字或下划线，密码至少 8 位、最多 72 个 UTF-8 字节。
3. 新账号应进入[我的班级](http://localhost:8080/#classes)，看到“暂无班级”。进入[我的账号](http://localhost:8080/user/profile.html)，记下**用户编号**。
4. 退出后用刚注册的账号密码重新登录。网页账号由你自行注册，与 MySQL 的 `root`、`class_app` 分开使用。

## 6. 让第一个账号可以创建班级

默认没有账号可以建班。请使用第 5 节“我的账号”里显示的**用户编号**，不要填账号名或学号。如果第 4 节已配置该编号，可直接验证建班功能。

**IDEA 用户**：打开第 4A 节保存的运行配置，在 **Environment variables** 中新增 `CLASS_CREATOR_IDS`，值填已核准的用户编号，多个编号用英文逗号分隔。保留原来的三个数据库变量，保存并重启应用。

**PowerShell 用户**：在运行应用的终端按 `Ctrl+C`，保留第 4 节已设置的数据库变量，执行下面的命令。

```powershell
$env:CLASS_CREATOR_IDS = Read-Host '输入刚才核准的用户编号，多个编号用英文逗号分隔'
.\mvnw.cmd clean verify
if ($LASTEXITCODE -ne 0) { throw '构建失败，请检查上方 Maven 错误' }
& "$env:JAVA_HOME\bin\java.exe" -jar .\target\class-management-0.0.1-SNAPSHOT.jar
```

重新登录后，点击“创建班级”，填写名称和简介。创建者自动成为本班管理员。编辑班级、复制邀请码，再刷新浏览器检查数据是否保留。成员区支持按姓名搜索和按角色筛选，宽度不超过 768px 时显示为卡片。

`CLASS_CREATOR_IDS` 只控制建班资格，请勿预先授权尚未注册的编号。班内角色由 `class_member` 决定，普通成员看不到邀请码和管理按钮，最后一名管理员不能移除。当前版本尚未开放加入班级、审批和公告。要验证多人名单、移除与权限隔离，可以运行第 10 节的独立浏览器测试。

### 6.1 使用 QQ 邮箱找回密码（可选）

1. 已有库先按 3B 补 `09_account_email.sql`。首次升级需要联网运行一次 `.\mvnw.cmd clean verify`，下载 Spring Boot 邮件依赖。
2. 发件人登录 [QQ 邮箱网页版](https://mail.qq.com/)，在设置中找到“账号与安全”或“账户”下的 POP3/IMAP/SMTP 服务，按指引开启 SMTP 并生成授权码。只有部署应用的人需要配置发件箱。用户可以绑定自己的 QQ 邮箱或其他可收信邮箱。
3. 在 IDEA 的运行配置中增加 `QQ_MAIL_ADDRESS` 和 `QQ_MAIL_AUTH_CODE`，或按 4B 在 PowerShell 输入。重启应用。发件服务器为 `smtp.qq.com`，使用 SSL 和 TCP 465 端口。正式部署通过服务管理器注入凭据，确保服务器允许出站访问该端口。
4. 登录后打开[我的账号](http://localhost:8080/user/profile.html)，选择“绑定邮箱”，输入当前密码和收件地址，发送验证码并完成验证。每个账号只绑定一个邮箱，当前版本不支持自助换绑。
5. 退出登录，点击[忘记密码](http://localhost:8080/user/password.html)，用已绑定邮箱接收 6 位验证码，填写新密码并确认。验证码 5 分钟有效，60 秒后可重发，连续输错 5 次失效。成功后所有设备都要重新登录。

知道当前密码时可直接在“我的账号”选择“修改密码”。忘记密码且未绑定邮箱时，无法通过邮件找回。验证码和限流记录保存在单实例内存中，应用重启后需重新申请。请勿在多实例间直接分流，扩容前先实现共享验证码和限流存储。

## 7. 启用 GitHub 登录（可选）

### 7.1 配置 OAuth App

在 [GitHub Developer settings](https://github.com/settings/developers) 选择已有 OAuth App，或通过 **New OAuth App** 创建应用。设置并保存以下内容。

| 设置 | 本地值 |
| --- | --- |
| Application name | 自选，例如班级管理本地联调 |
| Homepage URL | `http://localhost:8080/` |
| Authorization callback URL | `http://localhost:8080/api/auth/github/callback` |
| Enable Device Flow | 勾选 |

准备好应用的 Client ID 和 Client Secret。已有密钥时沿用本机保存的值。**不要把密钥写进源码、截图、聊天、日志或共享运行配置。**

### 7.2 在应用进程中设置变量

第 4 节已配置 GitHub 凭据和正确回调地址的用户可直接进入第 7.3 节。

**IDEA 用户**：在第 4A 节的同一份运行配置里，分别新增 `GITHUB_CLIENT_ID` 和 `GITHUB_CLIENT_SECRET`，值填写第 7.1 节对应的凭据。使用默认 8080 端口时省略 `GITHUB_REDIRECT_URI`，不要添加空值。保存并重启后，直接进入第 7.3 节。

**PowerShell 用户**：在第 4B 节的终端停止应用，执行下面的命令。回调地址沿用第 4B 节配置的端口。

```powershell
$env:GITHUB_CLIENT_ID = Read-Host '输入 GitHub OAuth App 的 Client ID'
$env:GITHUB_CLIENT_SECRET = [System.Net.NetworkCredential]::new('', (Read-Host '输入 Client Secret' -AsSecureString)).Password
$env:GITHUB_REDIRECT_URI = "http://localhost:$($env:SERVER_PORT)/api/auth/github/callback"
.\mvnw.cmd clean spring-boot:run
```

### 7.3 真机验证

1. 在电脑打开 [GitHub 扫码登录](http://localhost:8080/user/login.html#github)。用手机扫码，确认进入 GitHub 官方设备验证页，在手机上输入电脑显示的验证码并授权。手机和电脑都需要能访问 GitHub，手机无需访问电脑的 localhost。
2. 第一次授权后，在电脑验证已有本地账号密码，或选择注册新账号并绑定。系统按 GitHub 数值 ID 识别身份，一个 GitHub 身份与一个本地账号一对一绑定。
3. 记录“我的账号”里的本地用户编号。退出后再次扫码，应直接进入同一账号。另可点击“在当前浏览器使用 GitHub 授权”测试 OAuth 回调，全程使用 `localhost`，不要中途换成 `127.0.0.1`。
4. 取消或过期后可重新获取二维码。绑定冲突返回 409。配置缺失时可继续使用[普通登录](http://localhost:8080/user/login.html)。更多状态和故障处理见[账号联调](docs/auth.md)。

## 8. macOS、Linux 和服务器部署

### macOS / Linux（Bash）

安装 JDK 17 和 MySQL 8，设置 `JAVA_HOME`，在根目录执行 `sh mvnw -v` 检查 Java 版本。第 2、3 节的 MySQL 命令相同。以下命令对应第 4 节的 11 项配置，仅供本地启动。可选项按回车跳过。

```bash
export DB_URL='jdbc:mysql://localhost:3306/class_management'
export DB_USER='class_app'
read -r -s -p '输入 class_app 的数据库密码：' DB_PASSWORD
printf '\n'
export DB_PASSWORD
export SERVER_PORT='8080'
unset SPRING_PROFILES_ACTIVE
read -r -p '启用本机演示接口？输入 y 启用，回车跳过：' enable_local
if [ "$enable_local" = 'y' ]; then
    export SPRING_PROFILES_ACTIVE='local'
fi
read -r -p '获准建班的用户编号，多个用英文逗号分隔，新库按回车跳过：' CLASS_CREATOR_IDS
export CLASS_CREATOR_IDS
export GITHUB_REDIRECT_URI="http://localhost:$SERVER_PORT/api/auth/github/callback"
unset GITHUB_CLIENT_SECRET
read -r -p 'GitHub OAuth App 的 Client ID，回车跳过 GitHub 登录：' GITHUB_CLIENT_ID
export GITHUB_CLIENT_ID
if [ -n "$GITHUB_CLIENT_ID" ]; then
    read -r -s -p '输入 GitHub OAuth App 的 Client Secret：' GITHUB_CLIENT_SECRET
    printf '\n'
    export GITHUB_CLIENT_SECRET
fi
unset QQ_MAIL_AUTH_CODE
read -r -p '完整的 QQ 发件邮箱地址，回车跳过邮件功能：' QQ_MAIL_ADDRESS
export QQ_MAIL_ADDRESS
if [ -n "$QQ_MAIL_ADDRESS" ]; then
    read -r -s -p '输入 QQ 邮箱 SMTP 授权码：' QQ_MAIL_AUTH_CODE
    printf '\n'
    export QQ_MAIL_AUTH_CODE
fi
sh mvnw clean verify && "$JAVA_HOME/bin/java" -jar target/class-management-0.0.1-SNAPSHOT.jar
```

首次跳过建班授权的用户按第 5 节注册，停止服务后在同一终端执行 `read -r -p '输入用户编号：' CLASS_CREATOR_IDS` 和 `export CLASS_CREATOR_IDS`，重新执行上面最后一行。GitHub 应用设置与真机验证见第 7 节。

### 服务器部署

使用独立数据库和最小权限应用账号。先完成迁移，执行 `sh mvnw clean verify`，将生成的可执行 JAR 部署到装有 Java 17 的服务器。由服务管理器注入环境变量，在 JAR 所在目录执行 `java -jar class-management-0.0.1-SNAPSHOT.jar`。数据库在另一台机器时，将 JDBC 地址与 MySQL 应用账号允许连接的来源主机一并调整。

应用默认监听 `127.0.0.1:8080`，可由同机反向代理提供 HTTPS。正式环境建议单独注册 OAuth App，将 `GITHUB_REDIRECT_URI` 和 GitHub 后台的回调地址都设为 `https://你的域名/api/auth/github/callback`。启用 `SERVER_SERVLET_SESSION_COOKIE_SECURE=true`，保留 HttpOnly 和 SameSite=Lax。代理日志应避免记录回调查询参数。多实例运行需保证授权流程访问同一份会话。上线后重新验证普通登录、扫码和浏览器回调。

## 9. 整组联调和 03–06 脚本

**03–06 仍然需要。** 第 3 节覆盖本版源码。等团队模块和对应脚本合入后，再启用下面的功能。单独建表不会开放页面或接口。

| 脚本 | 功能 | 已知来源分支 |
| --- | --- | --- |
| `03_student_no.sql` | 用户学号 | `feature-audit` |
| `04_application.sql` | 入班申请和审批 | `feature-audit` |
| `05_push.sql` | 推送记录 | `feature-audit` |
| `06_notice.sql` | 公告、已读、回复和发布事件 | `feature-notice-backend` |

整合版从空库开始时，可按 `00 → 01 → 02 → 07 → 03 → 04 → 05 → 06 → 08 → 09` 执行，00 后先执行 `USE class_management;`。已经按第 3 节建库的同学无需重建或重复执行 07、08、09。在 MySQL 中先检查已有结构。

```sql
USE class_management;
SHOW COLUMNS FROM user_account LIKE 'student_no';
SHOW TABLES;
```

只在对应文件已合入、目标结构缺少时执行下面相应的行。已有 `student_no` 必须跳过 03，重复执行会报列名冲突。已有模块的表和数据应予保留。

```sql
SOURCE database/03_student_no.sql
SOURCE database/04_application.sql
SOURCE database/05_push.sql
SOURCE database/06_notice.sql
```

## 10. 测试与开发入口

Maven 使用隔离的 H2 内存库、模拟收件箱和 GitHub 测试替身，无需真实的 QQ 授权码或 GitHub 密钥。首次成功构建并缓存 Maven 和依赖后，可执行 `.\mvnw.cmd -o clean verify` 验证离线构建。测试报告在 `target/surefire-reports/`。

### 浏览器回归（可选）

安装 Python 3.12 和 Chrome。停止占用目标 JAR 的进程，在项目根目录的 PowerShell 中执行。前两行只需在首次准备虚拟环境时运行，环境保存在 Git 忽略的 `.local/`。

```powershell
python -m venv .local\e2e-venv
.\.local\e2e-venv\Scripts\python.exe -m pip install playwright==1.56.0
.\mvnw.cmd clean verify
if ($LASTEXITCODE -ne 0) { throw '请先修复构建错误' }
.\.local\e2e-venv\Scripts\python.exe e2e\run.py
```

脚本会在随机本机端口启动独立测试服务，自动准备测试账号和成员关系，结束后关闭。成功时输出 `E2E OK`，截图位于 `.local/after/`。若 Maven 使用非默认本地仓库，将 `MAVEN_REPO` 指向含 H2 的仓库目录。可用 `BROWSER_CHANNEL` 指定已安装的 Chromium 浏览器通道。

本次版本已通过 52 项后端测试和 Playwright 模拟回归。QQ 邮箱真实收发、真实手机扫码和线上 OAuth 回调仍需另行验收。

### 源码导航

| 位置 | 内容 |
| --- | --- |
| [pom.xml](pom.xml) | Spring Boot 3.5.13、MyBatis Starter 3.0.5、Java 17、MySQL 8，Bootstrap 5.3.3 和 jQuery 3.7.1 由 WebJars 提供 |
| [后端入口](src/main/java/com/example/classmgmt/Application.java) | `user` 处理认证，`classmanage` 处理班级和成员权限 |
| [工作台](src/main/resources/static/index.html) / [账号页](src/main/resources/static/user/login.html) | 纯静态 HTML、CSS 和 JavaScript，扫码使用本地 [Nayuki QR Code Generator](src/main/resources/static/vendor/qrcodegen.js) |
| [接口约定](docs/api.md) | `api()`、CSRF、公共组件、账号和班级接口，以及其他模块的接入约定 |
| [账号联调](docs/auth.md) | 扫码状态、绑定、会话与回调故障排查 |
| [验证记录](docs/test.md) | 构建、浏览器、数据库检查结果和真机验收清单 |

## 11. 启动问题速查

| 现象 | 先检查什么 |
| --- | --- |
| 找不到 `mvnw.cmd`、`pom.xml` 或 Wrapper 配置 | 回到第 1 节确认项目根目录，重新解压完整源码包，保留隐藏目录 `.mvn` |
| `JAVA_HOME` 无效、提示版本不支持 | 指向 JDK 17 根目录，确认其中有 `bin\javac.exe`。执行 `.\mvnw.cmd -v` 核对实际版本 |
| Maven 首次下载失败 | 确认能访问 `repo.maven.apache.org`，检查代理和证书。首次下载不要加 `-o` |
| 找不到 `mysql` 命令 | 把 MySQL Server 的 `bin` 目录加入 PATH。只有 Workbench 时还需安装 MySQL Server 和命令行客户端 |
| MySQL 报 2003 或连接被拒绝 | 检查 Windows 服务中 MySQL 是否启动，核对主机与端口。可用 `Test-NetConnection localhost -Port 3306` 验证 TCP 连接 |
| `Failed to open file` | 退出 MySQL，从含 `database` 的项目根目录重新进入客户端。缺少 03–06 时先看第 9 节 |
| 1045 拒绝访问、1049 未知库 | 用第 3C 节的命令直接验证应用账号，检查密码、授权来源和库名 |
| 1060 重复列、1396 创建账号失败 | 检查已有列或账号，跳过已完成步骤，避免删除现有数据 |
| 页面能打开但注册失败 | 确认 `DB_URL`、`DB_USER`、`DB_PASSWORD` 对当前进程有效，检查 07 的两列。健康检查不检测 MySQL |
| 8080 被占用 | 停止重复启动的本项目实例，或设置 `$env:SERVER_PORT = '8081'` 后重启。同步调整浏览器地址和两处 OAuth 回调配置 |
| 仍显示旧界面 | 先停止应用，再 clean 构建，从新的 JAR 启动，浏览器强制刷新 |
| GitHub 登录不可用或授权过期 | 检查两个凭据变量、Device Flow 开关、回调地址、08 表和同一浏览器会话。重新授权时只保留一个扫码页 |
| 无法绑定邮箱或收不到验证码 | 检查 09 表、QQ 发件地址、SMTP 授权码、465 端口和垃圾邮件。找回密码仅向已验证的邮箱发信，刚绑定后请等待满 60 秒再申请 |

请勿将个人密码、密钥、令牌、真实学生信息或含敏感信息的截图提交到 Git。
