# 账号与 GitHub 登录联调

首次启动请先按 [README](../README.md) 配置 JDK、MySQL 和环境变量。所有接口的请求字段、状态码和响应结构见[接口约定](api.md)。[验证记录](test.md)区分了自动化结果与待完成的真机验收。

## 选择登录方式

| 页面 | 用途 |
| --- | --- |
| [账号登录](http://localhost:8080/user/login.html) | 使用已有本地账号登录，也可进入[忘记密码](http://localhost:8080/user/password.html) |
| [注册账号](http://localhost:8080/user/login.html#register) | 注册成功后直接进入工作台 |
| [GitHub 扫码](http://localhost:8080/user/login.html#github) | 在手机上授权，也可切换到当前浏览器完成授权 |
| `/user/login.html#bind` | 首次授权后验证已有账号，可切换到 `#bind-register` 注册并绑定 |
| [我的账号](http://localhost:8080/user/profile.html) | 查看本地账号和用户编号、上传或更换头像、绑定邮箱、修改密码、退出登录 |

账号使用 3–32 位英文字母、数字或下划线，服务端去除首尾空白后统一为小写。显示名称去除首尾空白后为 1–50 位。密码至少 8 位、最多 72 个 UTF-8 字节，不能全部为空白。密码按原值验证，中文等多字节字符会占用更多字节。旧样例身份没有登录密码。

### 同源请求

在已按[公共前端接入说明](api.md)加载资源的页面中，从表单读取账号和密码。下例调用现有登录接口，调用方负责捕获异常并显示 `error.responseJSON.message`。

```js
async function signIn(form) {
    const data = Object.fromEntries(new FormData(form));
    const {data: user} = await api('/api/auth/login', {method: 'POST', data});
    return user;
}
```

注册页使用 `POST /api/auth/register-and-login`，成功后可直接访问 `GET /api/auth/me`。需要单独测试注册时使用 `POST /api/auth/register`，该接口不会自动登录。两者均返回 201。公共 `api()` 自动处理 CSRF，页面无需在每次写请求前手动获取令牌。

## QQ 邮件与密码找回

按 [README](../README.md) 第 3 节执行 `09_account_email.sql`，第 6.1 节配置 `QQ_MAIL_ADDRESS` 和 `QQ_MAIL_AUTH_CODE`。授权码只供发件服务器使用，前端用户需要输入的是当前应用密码与邮件中的验证码。应用不会自动使用 GitHub 邮箱。

- 绑定前后可查询 `GET /api/auth/email` 检查脱敏状态。每个邮箱和账号一对一，用户必须先完成邮箱验证才能找回密码。
- 发信使用 QQ SMTP，强制 SSL 及服务器证书身份检查。发送绑定码时发现配置错误或投递失败会显示提示。为保护邮箱注册信息，匿名找回统一提示，服务端异步发送。排查时检查授权码、465 出站访问、QQ 邮箱发送限制和收件箱垃圾邮件。
- 验证码有效 5 分钟，同一邮箱间隔 60 秒，最多尝试 5 次。每小时限每邮箱 6 次、每来源 IP 30 次、每实例 200 次。反向代理环境请在可信代理层正确传递客户端地址，避免所有用户共享一个 IP 配额。
- 单实例在内存保存验证码的 HMAC 和计数。重启后重新申请验证码。改密后，密码登录和 GitHub 登录产生的旧会话均在下一次 API 请求时失效，GitHub 绑定关系保留。

## 本地启用 GitHub 登录

07 和 08 的账号功能不依赖 03–06。已执行 03–06 的库可以直接保留原结构和数据。完整建表顺序见 [README](../README.md#3-准备数据库)。

1. 已有库先确认 `user_account` 中存在 `account` 和 `password_hash`。若已完成 07，在项目根目录打开 MySQL 客户端，选择 `class_management` 后执行 `SOURCE database/08_third_party_auth.sql`。使用 `SHOW CREATE TABLE third_party_account;` 核对外键和两个唯一约束。
2. 在 GitHub OAuth App 设置中启用 Device Flow，将 Authorization callback URL 登记为 `http://localhost:8080/api/auth/github/callback`。扫码使用 GitHub 官方设备验证页，浏览器授权使用已登记的回调地址。
3. 在项目根目录的 `.env` 中填写 `GITHUB_CLIENT_ID` 和 `GITHUB_CLIENT_SECRET`，格式见 [.env.example](../.env.example)。使用默认回调时保留 `GITHUB_REDIRECT_URI` 的注释即可。系统环境变量优先于文件中的同名配置。
4. 按 [README](../README.md#4-启动应用) 重启应用。电脑端始终使用 `localhost` 访问，避免切换主机名后丢失会话。普通账号登录不依赖 GitHub 或 `local` 演示身份。

### 手机扫码

电脑打开扫码页后，浏览器发起 `POST /api/auth/github/device/start`。后端把设备授权码保存在匿名 Session。页面使用本地脚本将 `https://github.com/login/device` 编为二维码，另行显示设备验证码。手机扫码后在 GitHub 输入电脑显示的验证码并确认授权。手机无需连接本机服务，也可以直接打开页面上的验证链接。

浏览器按返回的 `interval` 秒数，以 JSON 请求体中的 `ticketId` 调用 `POST /api/auth/github/device/poll`。每次等待上一次请求完成后再调度下一次。验证码有效期由发起响应的 `expiresIn` 给出。

| 轮询状态 | 页面与会话 |
| --- | --- |
| `PENDING` | 保持等待。GitHub 返回 `slow_down` 时，服务端把间隔增加 5 秒，下一次使用最新的 `interval` |
| `EXPIRED` | 停止轮询，重新获取二维码。旧票据失效 |
| `DENIED` | 授权被拒绝，保留账号登录入口 |
| `NEED_BIND` | 停止轮询，显示首次绑定页。此时尚未登录 |
| `LOGGED_IN` | 服务端重建会话，进入 `/#classes` |

切回账号登录会取消当前扫码。每个匿名会话只保留一个有效流程，在另一标签页重新发起授权会替换原流程。票据只能在发起会话内使用，取消、过期或消费后不能重放。

### 同一浏览器授权

点击“在当前浏览器使用 GitHub 授权”，浏览器访问 `GET /api/auth/github/authorize`。服务端生成与当前会话关联的一次性 `state` 和 PKCE S256 校验信息，有效期 10 分钟。GitHub 回调 `GET /api/auth/github/callback` 后，由服务端验证状态和交换授权码。请通过页面入口发起，直接访问回调地址缺少有效状态。

成功后进入工作台或首次绑定页。拒绝授权、状态无效或服务不可用时，浏览器分别返回登录页的 `#denied`、`#expired` 或 `#unavailable`。回调参数、访问令牌和密钥不得写入日志、截图或团队文档。

## 首次绑定与再次登录

- 两种授权方式共用 `third_party_account`。以 `provider = GITHUB` 和 GitHub 数值 ID 的十进制字符串查询本地账号。GitHub 登录名仅用于展示，改名后仍按同一 ID 登录。
- 首次授权时，第三方身份只保存在服务端 Session。待绑定身份有效期 10 分钟，最多提交 5 次绑定请求。浏览器通过 `GET /api/auth/github/pending` 读取展示名称，无需提交 GitHub ID 或目标用户 ID。
- 已有账号通过 `POST /api/auth/github/bind` 验证本地账号密码。新账号通过 `POST /api/auth/github/register` 在同一事务内完成注册和绑定。任一方向发生重复绑定均返回 409，事务回滚。点击取消会调用 `POST /api/auth/github/cancel`。
- 绑定提交成功或识别到已绑定身份后，服务端销毁原会话，创建新会话并写入 Long 类型的 `userId`。退出后再次扫码应登录同一本地账号。数据库只保存身份映射，不保存 GitHub 访问令牌。
- 其他模块注入 `CurrentUser` 并调用 `currentUserId()`。超级管理员由 `SUPER_ADMIN_ID` 指定，其他账号的建班资格通过“权限管理”授予，班内管理权限取决于 `class_member`。GitHub 授权不会额外授予权限。

## 删除本地账号

超级管理员在“我的班级 → 权限管理 → 账号管理”中选中目标账号，点击“删除账号”并输入完整登录账号。删除后，原密码无法再登录，已有会话在下次请求 API 时失效。系统会清除本地保存的邮箱和 GitHub 绑定，外部邮箱和 GitHub 账号不受影响。再次使用该 GitHub 身份授权时，需要重新绑定或注册本地账号。

## 常见问题

| 现象 | 处理方式 |
| --- | --- |
| 503 `GITHUB_NOT_CONFIGURED` | 检查应用进程是否取得两个 GitHub 变量，以及是否误设空回调地址。更新环境后重启 |
| 502 `GITHUB_UNAVAILABLE` | 检查 GitHub 服务、Device Flow 开关及应用到 `github.com`、`api.github.com` 的 HTTPS 连接。可改用账号密码登录 |
| 503 `DATABASE_UNAVAILABLE` | 核对连接的库、08 脚本和应用账号权限 |
| 401 | 登录或绑定时检查本地凭据。访问受限资源时检查是否需要重新登录 |
| 403 | 检查票据是否属于当前会话、是否已取消。只有响应带 `X-CSRF-Invalid: true` 才属于 CSRF 校验失败 |
| 409 | 按提示区分本地账号名占用与身份绑定冲突。已有绑定时使用原账号登录 |
| 410 | 待绑定身份已失效或达到提交次数上限，重新发起授权 |
| 回调返回 `#expired` | 检查主机名、会话 Cookie、授权是否超过 10 分钟，或是否已在其他标签页重新发起 |

## 上线前核对

为正式环境登记独立的 HTTPS 回调地址，并将同一地址配置到 `GITHUB_REDIRECT_URI`。通过部署环境注入密钥，启用 Secure Cookie，保持 HttpOnly 与 SameSite=Lax。反向代理应保留会话 Cookie，并避免记录回调 URL 查询参数。当前授权状态保存在 Session，多实例部署要确保授权全程可访问同一份会话。禁用 `local` 及演示身份，在正式域名复测浏览器回调与手机扫码。
