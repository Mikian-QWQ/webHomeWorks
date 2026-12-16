# 账号联调

在已有 class_management 库用管理员执行一次 `SOURCE database/07_user_auth.sql`。新库先按 README 建表。该脚本独立于 03–06，保留原 ID，旧测试身份没有密码。应用继续用 class_app。当前阶段不需要 SMTP 或扫码密钥。

首页点「我的账号」或打开 /user/login.html，点「去注册」，注册后登录。登录后刷新可看用户编号。接入班级分支后，可回首页打开班级管理。要验证真实身份，请关闭 local 测试身份，按班级模块要求配置 CLASS_CREATOR_IDS 为获授权的实际用户编号。普通注册不会获得建班权限。

## 同源请求样例

在已加载 jQuery 和 /common/api.js 的账号页面执行。每次登录、退出后重新获取令牌。浏览器自动携带会话 Cookie。

```js
async function authPost(path, data) {
    const csrf = await api('/api/auth/csrf');
    document.querySelector('meta[name="_csrf"]').content = csrf.data.token;
    return api('/api/auth/' + path, {method:'POST', data});
}
// 使用调用方表单提供的变量
await authPost('register', {account, displayName, password});
await authPost('login', {account, password});
const {data: user} = await api('/api/auth/me');
await authPost('logout');
```

注册返回 201，登录和 me 返回 200。三者 data 均包含 id、account、displayName。账号 3–32 位字母、数字或下划线，统一小写。密码至少 8 位，最多 72 字节。重复账号 409，未登录调用 me 返回 401，写请求缺失或使用旧 X-CSRF-TOKEN 返回 403。

后端注入 `com.example.classmgmt.user.CurrentUser` 调用 `currentUserId()`，或沿用 ClassSession。会话中的 userId 为 Long，class.csrf 与班级模块共用。角色以 class_member 为准。退出销毁会话。

扫码后续需要确定获批平台、测试账号范围、可访问的回调域名及后台登记的回调地址。应用密钥只在服务器配置。本次未接入扫码和邮件。
