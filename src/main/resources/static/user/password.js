(() => {
    const requested = new URLSearchParams(location.search).get('mode');
    const mode = ['bind', 'change', 'unbind'].includes(requested) ? requested : 'reset';
    const unbinding = mode === 'unbind';
    const binding = mode === 'bind';
    const [title, description, path, destination] = {
        unbind: ['解绑邮箱', '解绑后，重新绑定邮箱前将无法通过邮件找回密码。', 'email/unbind', 'profile.html#unbound'],
        bind: ['绑定邮箱', '输入当前登录密码，验证你能收信的邮箱。绑定后可用它找回密码。', 'email/bind', 'profile.html#verified'],
        change: ['修改密码', '新密码至少 8 位，最多 72 字节。修改后所有设备都需要重新登录。', 'password/change', 'login.html#changed'],
        reset: ['重置密码', '请使用在“我的账号”中验证过的邮箱。新密码至少 8 位，最多 72 字节。', 'password/reset', 'login.html#reset']
    }[mode];
    const fields = ui.fields('#security', {
        email: [254, v => v.length <= 254 && v.indexOf('@') <= 64 && !v.includes('..')
            && /^[a-z0-9_%+-]+(?:\.[a-z0-9_%+-]+)*@[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,63}$/i.test(v)
            ? '' : '请填写有效的邮箱地址。'],
        mailCode: [6, v => /^[0-9]{6}$/.test(v) ? '' : '请输入邮件中的 6 位数字。'],
        confirmPassword: [72, v => v && v === $('#newPassword').val() ? '' : '两次输入的密码不一致。']
    });
    const form = $('#security');
    const send = $('#sendCode');
    const save = $('#saveSecurity');
    let timer;
    let busy = false;

    document.title = title + ' · 班级人员信息管理系统';
    $('#title').text(title);
    $('#instructions').text(description);
    save.text(binding ? '验证并绑定' : '确认' + title);
    if (mode !== 'reset') $('#back').attr('href', 'profile.html').text('返回我的账号');
    $('[data-for]').each(function () {
        const hide = !this.dataset.for.split(' ').includes(mode);
        $(this).prop('hidden', hide).find('input,button').prop('disabled', hide);
    });
    fields.reset();
    if (unbinding) {
        api('/api/auth/email').done(({data}) => {
            if (!data.bound) return location.replace('profile.html');
            $('#instructions').text('请输入当前密码，并查收发往 ' + data.masked + ' 的验证码。' + description);
            form.prop('hidden', false);
        }).fail(e => {
            if (e.status === 401) return location.replace('login.html');
            $('#title').text('无法读取绑定邮箱，请刷新后重试。');
        });
    } else form.prop('hidden', false);
    $('#newPassword').on('input', () => {
        if ($('#confirmPassword').val()) $('#confirmPassword').trigger('input');
    });

    function message(text, error = false) {
        $('#message').text(text).toggleClass('ui-alert-error', error).prop('hidden', !text);
    }

    function cooldown() {
        const end = Date.now() + 60000;
        function tick() {
            const left = Math.ceil((end - Date.now()) / 1000);
            send.prop('disabled', left > 0).text(left > 0 ? left + ' 秒后重发' : '重新发送');
            if (left <= 0) clearInterval(timer);
        }
        timer = setInterval(tick, 1000);
        tick();
    }

    async function submit(sending) {
        if (busy || !(sending ? fields.valid('#email,#currentPassword') : fields.valid())) return;
        const data = Object.fromEntries(new FormData(form[0]));
        delete data.confirmPassword;
        if (data.email) data.email = data.email.trim();
        if (sending) delete data.newPassword;
        else if (data.mailCode) data.code = data.mailCode;
        delete data.mailCode;
        const codePath = {bind: 'email/code', unbind: 'email/unbind/code', reset: 'password/code'};
        const url = sending ? codePath[mode] : path;
        busy = true;
        message('');
        const button = sending ? send : save;
        ui.busy(button, true);
        try {
            await api('/api/auth/' + url, {method: 'POST', data});
            if (!sending) {
                form[0].reset();
                location.replace(destination);
                return;
            }
            message(binding || unbinding ? '验证码已发送，5 分钟内有效。' : '如果邮箱已绑定，请查收验证码。验证码 5 分钟内有效。');
            $('#mailCode').val('').trigger('focus');
        } catch (e) {
            if (e.status === 401) return location.replace('login.html');
            message(e.responseJSON.message, true);
            return;
        } finally {
            busy = false;
            ui.busy(button, false);
        }
        cooldown();
    }
    send.on('click', () => submit(true));
    form.on('submit', event => { event.preventDefault(); submit(false); });
    $(window).on('pagehide', () => { clearInterval(timer); form[0].reset(); })
        .on('pageshow', event => { if (event.originalEvent.persisted) location.reload(); });
})();
