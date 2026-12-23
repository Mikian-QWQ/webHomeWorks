"""From project root after mvnw clean verify, run python e2e/run.py."""
import base64
import os
from pathlib import Path
import secrets
import subprocess
import sys
import zipfile
from playwright.sync_api import sync_playwright, expect

baseline = "--baseline" in sys.argv
out = Path(".local") / ("before" if baseline else "after")
out.mkdir(parents=True, exist_ok=True)
target = Path("target")
repo = Path(os.environ.get("MAVEN_REPO", Path.home() / ".m2/repository"))
h2 = sorted((repo / "com/h2database/h2").glob("*/h2-[0-9]*.jar"))[-1]
with zipfile.ZipFile(next(target.glob("class-management-*.jar"))) as app:
    for entry in app.namelist():
        if entry.startswith("BOOT-INF/lib/") and entry.endswith(".jar"):
            app.extract(entry, target)
cp = os.pathsep.join(["target/classes", "target/BOOT-INF/lib/*", str(h2)])
sql = ",".join("file:" + p.as_posix() for p in sorted(Path("database").glob("0[12789]_*.sql")))
env = {k: v for k, v in os.environ.items() if not k.startswith(("GITHUB_", "DB_", "SPRING_", "QQ_MAIL_"))}
server = subprocess.Popen([
    str(Path(os.environ["JAVA_HOME"]) / "bin/java"), "-Dfile.encoding=UTF-8", "-cp", cp, "e2e/Fixture.java",
    "--server.port=0", "--server.address=127.0.0.1", "--classes.creator-ids=1",
    "--avatars.directory=target/e2e-avatars",
    "--spring.datasource.url=jdbc:h2:mem:browser;MODE=MySQL",
    "--spring.datasource.username=sa", "--spring.datasource.password=",
    "--spring.sql.init.mode=always", "--spring.sql.init.schema-locations=" + sql
], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, env=env,
    text=True, encoding="utf8", errors="replace")


def wait_for(prefix):
    for line in server.stdout:
        if line.startswith(prefix):
            return line.strip()
        if "INFO" not in line:
            print(line.strip())
    raise RuntimeError("Fixture stopped before " + prefix)


def shot(page, name):
    if not baseline:
        for width in (320, 768, 1024):
            page.set_viewport_size(dict(width=width, height=850))
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"), (name, width)
    for width, height in [(1440, 960), (375, 812)]:
        page.set_viewport_size(dict(width=width, height=height))
        if not baseline:
            assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"), name
        if not baseline:
            # Check visible text against its nearest opaque CSS background. Image
            # overlap, focus and interaction states are also reviewed separately.
            violations = page.evaluate("""() => {
                function luminance(rgb) {
                    const [r, g, b] = rgb.match(/[0-9.]+/g).slice(0, 3).map(n => n / 255)
                        .map(c => c <= .04045 ? c / 12.92 : ((c + .055) / 1.055) ** 2.4);
                    return .2126 * r + .7152 * g + .0722 * b;
                }
                const failures = [];
                for (const el of document.body.querySelectorAll('*')) {
                    if (!el.checkVisibility() || el.matches(':disabled') ||
                        ![...el.childNodes].some(n => n.nodeType === 3 && n.textContent.trim())) continue;
                    const style = getComputedStyle(el);
                    let bg = el;
                    while (bg.parentElement && getComputedStyle(bg).backgroundColor === 'rgba(0, 0, 0, 0)')
                        bg = bg.parentElement;
                    const light = luminance(getComputedStyle(bg).backgroundColor);
                    const dark = luminance(style.color);
                    const ratio = (Math.max(light, dark) + .05) / (Math.min(light, dark) + .05);
                    const large = parseFloat(style.fontSize) >= (Number(style.fontWeight) >= 700 ? 18.67 : 24);
                    if (ratio < (large ? 3 : 4.5)) failures.push([el.tagName, el.className, ratio]);
                }
                return failures;
            }""")
            assert not violations, (name, width, violations)
        page.screenshot(path=out / f"{name}-{width}.png", full_page=name not in ("edit", "confirm"), animations="disabled",
                        mask_color="#435f58", mask=[page.locator("#code:visible, #userCode:visible, #githubName:visible")])
    page.set_viewport_size(dict(width=1440, height=960))


def check_passwords(page, url):
    def fixture(command, prefix):
        server.stdin.write(command + "\n")
        server.stdin.flush()
        return wait_for(prefix)

    def receive():
        page.locator("#email").fill("student@example.org")
        page.locator("#sendCode").click()
        expect(page.locator("#sendCode")).to_contain_text("秒")
        code = fixture("receive", "INBOX ").split()[1]
        assert code.isdigit() and len(code) == 6
        page.locator("#mailCode").fill(code)

    current, changed, final = (secrets.token_urlsafe(18) for _ in range(3))
    page.goto(url + "/user/login.html#register")
    page.locator("#name").fill("邮箱联调")
    page.locator("#account").fill("security_test")
    page.locator("#password").fill(current)
    page.locator("#submit").click()
    page.locator("#profile").click()
    page.locator("#bindEmail").click()
    shot(page, "bind-email")
    page.locator("#currentPassword").fill(current)
    receive()
    page.locator("#saveSecurity").click()
    expect(page.locator("#emailState")).to_contain_text("s***@example.org")
    page.locator("#changePassword").click()
    page.locator("#currentPassword").fill(current)
    page.locator("#newPassword").fill(changed)
    page.locator("#confirmPassword").fill(current)
    page.locator("#saveSecurity").click()
    expect(page.locator("#confirmPasswordError")).to_contain_text("不一致")
    page.locator("#confirmPassword").fill(changed)
    page.locator("#saveSecurity").click()
    expect(page.locator("#password")).to_be_visible()
    fixture("advance", "ADVANCED")
    page.locator("#forgot").click()
    shot(page, "reset-password")
    receive()
    page.locator("#newPassword").fill(final)
    page.locator("#confirmPassword").fill(final)
    page.locator("#saveSecurity").click()
    expect(page.locator("#message")).to_contain_text("已重置")
    page.locator("#account").fill("security_test")
    page.locator("#password").fill(final)
    page.locator("#submit").click()
    expect(page.locator("#empty")).to_be_visible()


def run(browser, url):
    failures = []

    def register(account, name):
        context = browser.new_context(permissions=["clipboard-read", "clipboard-write"])
        page = context.new_page()
        page.on("pageerror", lambda exc: failures.append(str(exc)))
        page.set_default_timeout(6000)
        page.goto(url)
        page.wait_for_load_state("networkidle")
        expect(page.locator("#welcome")).to_be_visible()
        if account == "teacher":
            shot(page, "welcome")
        page.locator("#welcome a[href='/user/login.html']").click()
        expect(page.locator("#password")).to_be_visible()
        if account == "teacher":
            shot(page, "login")
        page.locator("#switchMode").click()
        expect(page.locator("#name")).to_be_visible()
        if account == "teacher":
            shot(page, "register")
        password = secrets.token_urlsafe(18)
        if not baseline:
            page.locator("#password").fill("字" * 25)
            expect(page.locator("#passwordError")).to_contain_text("72")
            expect(page.locator("#passwordCount")).to_contain_text("75")
        page.locator("#name").fill(name)
        page.locator("#account").fill(account)
        page.locator("#password").fill(password)
        page.locator("#submit").click()
        if baseline:
            expect(page.locator("#message")).to_contain_text("注册成功")
        else:
            expect(page.locator("#empty")).to_be_visible()
            page.locator("#logout").click()
            page.locator("#welcome a[href='/user/login.html']").click()
        page.locator("#account").fill(account)
        page.locator("#password").fill(password)
        page.locator("#submit").click()
        expect(page.locator("#empty")).to_be_visible()
        return page

    admin = register("teacher", "示例教师")
    if "--accounts" in sys.argv:
        admin.locator("#logout").click()
        expect(admin.locator("#welcome")).to_be_visible()
        return
    if not baseline:
        admin.evaluate("document.querySelector('meta[name=_csrf]').content='stale'")
        admin.locator("#create").click()
        admin.locator("#className").fill("   ")
        admin.locator("#save").click()
        expect(admin.locator("#className")).to_have_attribute("aria-invalid", "true")
        admin.keyboard.press("Escape")
        expect(admin.locator("#create")).to_be_focused()
    requests = []
    admin.on("request", lambda req: requests.append(req.url))
    shot(admin, "empty")
    admin.locator("#create").click()
    admin.locator("#className").fill("软件工程甲班")
    admin.locator("#intro").fill("课程实验小组")
    admin.locator("#save").click()
    expect(admin.locator("#name")).to_have_text("软件工程甲班")
    admin.locator("#edit").click()
    admin.locator("#className").fill("软件工程一班")
    if not baseline:
        admin.keyboard.press("Tab")
        expect(admin.locator("#intro")).to_be_focused()
        admin.keyboard.press("Shift+Tab")
        expect(admin.locator("#className")).to_be_focused()
    shot(admin, "edit")
    admin.locator("#save").click()
    expect(admin.locator("#name")).to_have_text("软件工程一班")
    if not baseline:
        assert not any(path.endswith("/classes/context") for path in requests)
        assert sum(path.endswith("/auth/csrf") for path in requests) == 1
        assert sum(path.endswith("/classes") for path in requests) == 2
    admin.locator("#copy").click()
    expect(admin.locator("#notice")).to_contain_text("已复制")
    assert admin.evaluate("navigator.clipboard.readText()") == admin.locator("#code").inner_text()
    student = register("student", "示例同学")
    expect(student.locator("#create")).to_be_hidden()
    server.stdin.write("join\n")
    server.stdin.flush()
    wait_for("JOINED")
    student.reload()
    expect(student.locator("#members")).to_contain_text("示例教师")
    for sel in ["#invite", "#edit", "#members button"]:
        expect(student.locator(sel)).to_be_hidden()
    assert "inviteCode" not in student.request.get(url + "/api/classes/1").json()["data"]
    shot(student, "member")
    admin.locator("#reload").click()
    expect(admin.locator("#members")).to_contain_text("示例同学")
    expect(admin.locator("#members button:visible")).to_have_count(1)
    shot(admin, "admin")
    if not baseline:
        admin.locator("#search").fill("无匹配")
        expect(admin.locator("#noResults")).to_be_visible()
        admin.locator("#search").fill("")
        admin.locator("#filter").select_option("MEMBER")
        expect(admin.locator("#members")).not_to_contain_text("示例教师")
        admin.locator("#filter").select_option("")
        admin.route("**/api/classes/1/members", lambda route: route.fulfill(
            status=503, json={"code": "DATABASE_UNAVAILABLE", "message": "测试重试"}), times=1)
        admin.locator("#reload").click()
        expect(admin.locator("#memberError")).to_contain_text("测试重试")
        expect(admin.locator("#members")).to_contain_text("示例同学")
        admin.locator("#reload").click()
        expect(admin.locator("#memberError")).to_be_hidden()
    remove = admin.get_by_role("button", name="移除示例同学")
    remove.click()
    admin.keyboard.press("Escape")
    expect(remove).to_be_visible()
    remove.click()
    expect(admin.locator("#confirm .cancel")).to_be_focused()
    shot(admin, "confirm")
    admin.locator("#remove").click()
    expect(admin.locator("#members")).not_to_contain_text("示例同学")
    assert student.request.get(url + "/api/classes/1").status == 403
    if not baseline:
        admin.locator("#profile").click()
        expect(admin.locator("#chooseAvatar")).to_be_visible()
        webp = admin.evaluate("""() => {
            const canvas = document.createElement('canvas');
            const context = canvas.getContext('2d');
            context.fillStyle = '#176654';
            context.fillRect(0, 0, 300, 150);
            return canvas.toDataURL('image/webp').split(',')[1];
        }""")
        photo = {"name": "avatar.webp", "mimeType": "image/webp", "buffer": base64.b64decode(webp)}
        admin.locator("#avatarFile").set_input_files(photo)
        admin.locator("#cancelAvatar").click()
        expect(admin.locator("#saveAvatar")).to_be_hidden()
        admin.locator("#avatarFile").set_input_files(photo)
        admin.locator("#saveAvatar").click()
        expect(admin.locator("#message")).to_contain_text("头像已更新")
        admin.reload()
        expect(admin.locator("#avatar img")).to_be_visible()
        admin.locator("#profilePanel a[href='/#classes']").click()
        expect(admin.locator("#account img")).to_be_visible()
        expect(admin.locator("#members img")).to_be_visible()
        stale = admin.context.new_page()
        stale.goto(url)
        expect(stale.locator("#invite")).to_be_visible()
    admin.locator("#logout").click()
    expect(admin.locator("#welcome")).to_be_visible()
    assert admin.request.get(url + "/api/auth/me").status == 401
    if not baseline:
        # The old tab must never replay logout against the new session.
        stale_events = []
        stale.on("request", lambda req: stale_events.append(req.url))
        admin.goto(url + "/user/login.html#register")
        admin.locator("#name").fill("示例账号")
        admin.locator("#account").fill("switch_user")
        admin.locator("#password").fill(secrets.token_urlsafe(18))
        admin.locator("#submit").click()
        expect(admin.locator("#empty")).to_be_visible()
        stale.locator("#logout").click()
        expect(stale.locator("#welcome")).to_be_visible()
        expect(stale.locator("#code")).to_be_empty()
        assert sum(path.endswith("/auth/logout") for path in stale_events) == 1
        assert admin.request.get(url + "/api/auth/me").json()["data"]["account"] == "switch_user"
        gh = browser.new_page()
        gh.on("pageerror", lambda exc: failures.append(str(exc)))
        gh.set_default_timeout(7500)
        gh.route("**/api/auth/github/device/start", lambda route: route.fulfill(
            status=503, json={"code": "GITHUB_NOT_CONFIGURED", "message": "GitHub 登录暂未配置"}), times=1)
        gh.goto(url + "/user/login.html#github")
        expect(gh.locator("#scanStatus")).to_contain_text("暂未配置")
        gh.locator("#loginLink").click()
        expect(gh.locator("#password")).to_be_visible()
        gh.locator("#scanLink").click()
        expect(gh.locator("#qr")).to_be_visible()
        with gh.expect_response("**/api/auth/github/device/cancel"):
            gh.locator("#loginLink").click()
        assert gh.request.get(url + "/api/auth/me").status == 401
        for status, message in [("DENIED", "取消"), ("EXPIRED", "失效")]:
            gh.route("**/api/auth/github/device/poll", lambda route: route.fulfill(
                json={"data": {"status": status}}), times=1)
            gh.locator("#scanLink").click()
            expect(gh.locator("#scanStatus")).to_contain_text(message)
            gh.locator("#loginLink").click()
            assert gh.request.get(url + "/api/auth/me").status == 401
        gh.locator("#scanLink").click()
        expect(gh.locator("#qr")).to_be_visible()
        shot(gh, "github")
        expect(gh.locator("#githubName")).to_have_text("example")
        shot(gh, "bind")
        gh.locator("#account").fill("teacher")
        gh.locator("#password").fill(secrets.token_urlsafe(18))
        gh.locator("#submit").click()
        expect(gh.locator("#message")).to_contain_text("账号或密码错误")
        gh.locator("#switchMode").click()
        gh.locator("#name").fill("示例新同学")
        gh.locator("#account").fill("github_user")
        gh.locator("#password").fill(secrets.token_urlsafe(18))
        gh.locator("#submit").click()
        expect(gh.locator("#empty")).to_be_visible()
        first = gh.request.get(url + "/api/auth/me").json()["data"]["id"]
        gh.locator("#profile").click()
        expect(gh.locator("#detail")).to_contain_text("github_user")
        shot(gh, "profile")
        gh.locator("#logout").click()
        expect(gh.locator("#password")).to_be_visible()
        gh.locator("#scanLink").click()
        expect(gh.locator("#empty")).to_be_visible()
        assert gh.request.get(url + "/api/auth/me").json()["data"]["id"] == first
        gh.locator("#logout").click()
        expect(gh.locator("#welcome")).to_be_visible()
        gh.goto(url + "/api/auth/github/authorize")
        expect(gh.locator("#empty")).to_be_visible()
        assert gh.request.get(url + "/api/auth/me").json()["data"]["id"] == first
        security = browser.new_page()
        security.on("pageerror", lambda exc: failures.append(str(exc)))
        security.set_default_timeout(6000)
        check_passwords(security, url)
    assert not failures, failures


try:
    origin = "http://127.0.0.1:" + wait_for("READY ").split()[1]
    with sync_playwright() as pw:
        browser = pw.chromium.launch(channel=os.getenv("BROWSER_CHANNEL", "chrome"), headless=True)
        try:
            run(browser, origin)
            print("E2E OK", out)
        finally:
            browser.close()
finally:
    server.stdin.close()
    try:
        server.wait(timeout=8)
    except subprocess.TimeoutExpired:
        server.kill()
        server.wait()
