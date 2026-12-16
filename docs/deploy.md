# 队长部署清单

以下为 Linux、systemd、Nginx 和 MySQL 8 的部署模板。当前只验证了 Windows 本机运行。服务器、域名和 HTTPS 证书需由项目组实际提供。正式登录尚待接入，部署前端和接口不代表已完成登录联调。

## 生成发布包

1. 等待基础工程与班级管理分支分别审核合并，取主分支的已测试版本，记录 `git rev-parse HEAD`。
2. 使用 JDK 17，在 Windows 执行 `.\mvnw.cmd clean verify`，Linux 执行 `sh mvnw clean verify`。确认测试全部通过。
3. 保留上一版，将 target 下的新可执行 JAR 放在服务器的 `/opt/class-management/releases/提交号/app.jar`。让 `/opt/class-management/current` 指向该版本目录。

## 准备服务

- 建立无登录权限的 classapp 系统用户，给它读取 JAR 和目录的权限。核对 `/usr/bin/java -version` 为 17。
- 准备独立数据库。首次运行按 00、选库、01、02、03 顺序初始化；已有数据库先备份，只执行缺少的迁移。不要执行 database/local 里的脚本。应用数据库用户只需目标库的 SELECT、INSERT、UPDATE、DELETE。
- 建立仅 root 可读的 `/etc/class-management.env`，每行设置一个变量。将以下示例中的地址、用户名和密码替换为服务器实际值。CLASS_CREATOR_IDS 填授权建班的用户编号，默认留空。禁止在服务器启用 local。

```ini
DB_URL=jdbc:mysql://127.0.0.1:3306/class_management
DB_USER=class_app
DB_PASSWORD=替换为服务器数据库密码
CLASS_CREATOR_IDS=
SERVER_FORWARD_HEADERS_STRATEGY=framework
SERVER_SERVLET_SESSION_COOKIE_SECURE=true
```

将 [服务文件](../deploy/class-management.service) 放到 `/etc/systemd/system/`。运行 `sudo systemctl daemon-reload` 和 `sudo systemctl enable --now class-management`。后续升级后用 `sudo systemctl restart class-management`。如启动失败，用 `journalctl -u class-management -n 80` 查看原因，分享日志前隐藏敏感信息。

## 验收与回滚

1. 在服务器本机查看 `curl -i http://127.0.0.1:8080/api/health`，应返回 200。确认 `/api/demo/classes` 返回 404。
2. 在实际域名的 HTTPS server 块引用 [Nginx 配置片段](../deploy/nginx-location.conf)，检查证书和转发头。执行 `sudo nginx -t` 成功后再重新加载 Nginx。只将站点 HTTPS 入口对外提供服务。
3. 从另一台设备打开网站。由 B 验证登录和回调，A 验证建班、重启后改名仍保留，C 验证申请和审批，D 验证班内阅读、回复及移除后的访问限制。记录提交号、时间、域名、测试人、通过项与未通过项。
4. 联调失败时暂停新写入。核对数据库与旧包兼容后，将 current 指回上一版本并重启、复测。涉及不兼容迁移时先制定数据恢复方案，保留新写入记录。
