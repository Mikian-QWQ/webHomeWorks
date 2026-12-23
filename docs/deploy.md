# 队长部署清单

以下为 Linux、systemd、Nginx 和 MySQL 8 的部署模板。当前只验证了 Windows 本机运行。服务器、域名和 HTTPS 证书需由项目组实际提供。登录、班级管理、入班审核与消息推送已接入，公告模块上线前仍需联调。

## 生成发布包

1. 等待基础工程与班级管理分支分别审核合并，取主分支的已测试版本，记录 `git rev-parse HEAD`。
2. 使用 JDK 17，在 Windows 执行 `.\mvnw.cmd clean verify`，Linux 执行 `sh mvnw clean verify`。确认测试全部通过。
3. 保留上一版，将 target 下的新可执行 JAR 放在服务器的 `/opt/class-management/releases/提交号/app.jar`。让 `/opt/class-management/current` 指向该版本目录。

## 准备服务

- 建立无登录权限的 classapp 系统用户，给它读取 JAR 和目录的权限。核对 `/usr/bin/java -version` 为 17。
- 准备独立数据库。首次运行按 [README](../README.md#3-准备数据库) 初始化，包括 10_class_creator.sql；已有数据库先备份，只执行缺少的迁移。不要执行 database/local 里的脚本。应用数据库用户只需目标库的 SELECT、INSERT、UPDATE、DELETE。
- 建立仅 root 可读的 `/etc/class-management.env`，每行设置一个变量。将以下示例中的地址、用户名和密码替换为服务器实际值。SUPER_ADMIN_ID 填一名已注册的超级管理员编号，其他用户由其在工作台授权。禁止在服务器启用 local。

```ini
DB_URL=jdbc:mysql://127.0.0.1:3306/class_management
DB_USER=class_app
DB_PASSWORD=替换为服务器数据库密码
SUPER_ADMIN_ID=
PUSH_CHANNEL=SIMULATED
PUSH_WECOM_WEBHOOK_URL=
PUSH_MAX_ATTEMPTS=3
PUSH_RETRY_DELAY_SECONDS=60
PUSH_ALLOWED_RECIPIENT_IDS=
SERVER_FORWARD_HEADERS_STRATEGY=framework
SERVER_SERVLET_SESSION_COOKIE_SECURE=true
```

`PUSH_CHANNEL=SIMULATED` 只记录渠道受理，供联调与课堂演示使用。启用真实推送时改为 `WECOM`，在 `PUSH_WECOM_WEBHOOK_URL` 填入企业微信群机器人地址，并用 `PUSH_ALLOWED_RECIPIENT_IDS` 限定测试收件人；机器人地址只放在该环境文件中，不要提交到仓库。

将 [服务文件](../deploy/class-management.service) 放到 `/etc/systemd/system/`。运行 `sudo systemctl daemon-reload` 和 `sudo systemctl enable --now class-management`。后续升级后用 `sudo systemctl restart class-management`。如启动失败，用 `journalctl -u class-management -n 80` 查看原因，分享日志前隐藏敏感信息。

## 验收与回滚

1. 在服务器本机查看 `curl -i http://127.0.0.1:8080/api/health`，应返回 200。确认 `/api/demo/classes` 返回 404。
2. 在实际域名的 HTTPS server 块引用 [Nginx 配置片段](../deploy/nginx-location.conf)，检查证书和转发头。执行 `sudo nginx -t` 成功后再重新加载 Nginx。只将站点 HTTPS 入口对外提供服务。
3. 从另一台设备打开网站。由 B 验证登录和回调，A 验证建班、重启后改名仍保留，C 验证入班申请、审核通过后成员增加及消息记录，D 验证班内阅读、回复及移除后的访问限制。记录提交号、时间、域名、测试人、通过项与未通过项。
4. 联调失败时暂停新写入。核对数据库与旧包兼容后，将 current 指回上一版本并重启、复测。涉及不兼容迁移时先制定数据恢复方案，保留新写入记录。
