(() => {
    const fields = ui.fields('#credentials');
    const github = '/api/auth/github/';
    const post = (path, data) => api(path, {method: 'POST', data});
    const show = (selector, visible) => $(selector).prop('hidden', !visible);
    const state = {mode: '', version: 0, ticket: null, timer: null, countdown: null, sending: false};
    const errors = {
        expired: '授权已失效，请重新扫码。',
        denied: '已取消 GitHub 授权，可重新扫码或使用账号登录。',
        unavailable: 'GitHub 登录暂不可用，请使用账号密码登录。'
    };

    function message(value = '', error = false) {
        $('#message').text(value).toggleClass('ui-alert-error', error);
        show('#message', Boolean(value));
    }

    function stopScan(cancel) {
        clearTimeout(state.timer);
        clearInterval(state.countdown);
        if (cancel && state.ticket) post(github + 'device/cancel', {ticketId: state.ticket}).fail(() => {});
        state.ticket = null;
        show('#device', false);
        $('#userCode,#countdown,#copyStatus').empty();
    }

    function qr(uri) {
        if (uri !== 'https://github.com/login/device') throw new Error('验证地址无效');
        const matrix = qrcodegen.QrCode.encodeText(uri, qrcodegen.QrCode.Ecc.MEDIUM);
        const canvas = $('#qr')[0];
        const size = matrix.size + 8;
        canvas.width = canvas.height = size * 6;
        const ctx = canvas.getContext('2d');
        ctx.fillStyle = '#fff';
        ctx.fillRect(0, 0, canvas.width, canvas.height);
        ctx.fillStyle = '#000';
        for (let y = 0; y < matrix.size; y++)
            for (let x = 0; x < matrix.size; x++)
                if (matrix.getModule(x, y)) ctx.fillRect((x + 4) * 6, (y + 4) * 6, 6, 6);
    }

    function finish(text) {
        stopScan(false);
        $('#scanStatus').text(text);
        show('#restart', true);
    }

    async function scan(version) {
        let interval;
        show('#restart', false);
        $('#scanStatus').text('正在获取二维码…');
        try {
            const {data} = await post(github + 'device/start');
            if (version !== state.version) return;
            state.ticket = data.ticketId;
            interval = data.interval;
            qr(data.verificationUri);
            $('#verification').attr('href', data.verificationUri);
            $('#userCode').text(data.userCode);
            show('#device', true);
            $('#scanStatus').text('等待授权');
            const end = Date.now() + data.expiresIn * 1000;
            const tick = () => {
                const left = Math.max(0, Math.ceil((end - Date.now()) / 1000));
                $('#countdown').text(Math.floor(left / 60) + ':' + String(left % 60).padStart(2, '0'));
                if (!left) finish(errors.expired);
            };
            state.countdown = setInterval(tick, 1000);
            tick();
            async function poll() {
                if (version !== state.version || !state.ticket) return;
                try {
                    const {data: result} = await post(github + 'device/poll', {ticketId: data.ticketId});
                    if (version !== state.version || !state.ticket) return;
                    if (result.status === 'PENDING') {
                        $('#scanStatus').text('等待授权');
                        interval = result.interval;
                        state.timer = setTimeout(poll, interval * 1000);
                    } else if (result.status === 'NEED_BIND') {
                        stopScan(false);
                        location.replace('#bind');
                    } else if (result.status === 'LOGGED_IN') {
                        stopScan(false);
                        location.replace('/#classes');
                    } else finish(result.status === 'DENIED' ? errors.denied : errors.expired);
                } catch (e) {
                    if (version !== state.version || !state.ticket) return;
                    if (e.status === 502 || e.status === 0) {
                        $('#scanStatus').text('连接中断，正在重试…');
                        state.timer = setTimeout(poll, Math.max(interval, 10) * 1000);
                    } else finish(e.responseJSON.message);
                }
            }
            state.timer = setTimeout(poll, data.interval * 1000);
        } catch (e) {
            if (version === state.version) finish(e.responseJSON?.message || '二维码生成失败，请重试。');
        }
    }

    async function render() {
        const version = ++state.version;
        const hash = location.hash.slice(1);
        const mode = ['register', 'github', 'bind', 'bind-register'].includes(hash) ? hash : 'login';
        const registration = mode.endsWith('register');
        const binding = mode.startsWith('bind');
        if (state.mode.startsWith('bind') && !binding) post(github + 'cancel').fail(() => {});
        stopScan(true);
        state.mode = mode;
        const notice = {changed: '密码已修改，请使用新密码登录。', reset: '密码已重置，请使用新密码登录。'}[hash];
        message(notice || errors[hash], Boolean(errors[hash]));
        const title = {login: '登录班级工作台', register: '创建账号', github: '登录班级工作台',
            bind: '关联已有账号', 'bind-register': '注册并绑定账号'}[mode];
        $('#title').text(title);
        if (version > 1 && !$('.auth-modes a').is(':focus')) $('#title').trigger('focus');
        document.title = title + ' · 班级人员信息管理系统';
        show('.auth-modes', !registration && !binding);
        $('.auth-modes a').removeAttr('aria-current');
        $(mode === 'github' ? '#scanLink' : '#loginLink').attr('aria-current', 'page');
        show('#credentials,.bind-info', false);
        show('#cancelBind', binding);
        show('#scan', mode === 'github');
        $('#password').val('').attr('autocomplete', registration ? 'new-password' : 'current-password');
        if (mode === 'github') return scan(version);
        if (binding) {
            try {
                const {data} = await api(github + 'pending');
                if (version !== state.version) return;
                $('#githubName').text(data.login);
                show('.bind-info', true);
            } catch (e) {
                if (version === state.version) message(e.responseJSON.message, true);
                return;
            }
        }
        show('#credentials', true);
        show('#nameBox', registration);
        $('#name').prop('disabled', !registration);
        show('#forgot', mode === 'login');
        $('#submit').text({register: '注册并进入工作台', login: '登录', bind: '确认绑定并登录',
            'bind-register': '注册并绑定'}[mode]);
        $('#switchMode').attr('href', binding ? (registration ? '#bind' : '#bind-register')
            : (registration ? '#login' : '#register')).text(binding
            ? (registration ? '验证已有本地账号' : '注册新本地账号')
            : (registration ? '已有账号？去登录' : '还没有账号？去注册'));
        fields.reset();
    }

    function avatarEditor(profile) {
        if (typeof ui.avatar !== 'function') {
            show('.avatar-controls', false);
            $('#avatarHint').text('头像组件未更新，请按 Ctrl + F5 刷新页面。');
            return;
        }
        const choose = $('#chooseAvatar');
        let pending;
        function reset() {
            pending = null;
            $('#avatar').empty().append(ui.avatar(profile));
            choose.find('span').text(profile.avatarUrl ? '更换头像' : '上传头像');
            show('#chooseAvatar', true);
            show('#saveAvatar,#cancelAvatar', false);
        }
        reset();
        choose.on('click', () => $('#avatarFile')[0].click());
        $('#avatarFile').on('change', async function () {
            const file = this.files[0];
            this.value = '';
            if (!file) return;
            if (file.size > 2 * 1024 * 1024) return message('图片大小不能超过 2 MB。', true);
            if (!['image/jpeg', 'image/png', 'image/webp'].includes(file.type))
                return message('请选择 JPG、PNG 或 WebP 图片。', true);
            ui.busy(choose, true);
            let bitmap;
            try {
                bitmap = await createImageBitmap(file);
                const canvas = document.createElement('canvas');
                canvas.width = canvas.height = 256;
                const {width, height} = bitmap;
                const side = Math.min(width, height);
                canvas.getContext('2d').drawImage(bitmap, (width - side) / 2, (height - side) / 2,
                    side, side, 0, 0, 256, 256);
                pending = await new Promise(resolve => canvas.toBlob(resolve, 'image/png'));
                if (!pending) throw new Error();
                $('#avatar .ui-avatar').empty().append(canvas);
                show('#chooseAvatar', false);
                show('#saveAvatar,#cancelAvatar', true);
                message('请确认头像预览，保存后同班同学可见。');
                $('#saveAvatar').trigger('focus');
            } catch {
                message('无法读取这张图片，请重新选择。', true);
            } finally {
                bitmap?.close();
                ui.busy(choose, false);
            }
        });
        $('#cancelAvatar').on('click', () => {
            reset();
            message();
            choose.trigger('focus');
        });
        $('#saveAvatar').on('click', async function () {
            if (!pending) return;
            const form = new FormData();
            form.append('file', pending, 'avatar.png');
            ui.busy(this, true);
            $('#cancelAvatar').prop('disabled', true);
            try {
                const {data} = await post('/api/auth/avatar', form);
                profile.avatarUrl = data.avatarUrl;
                reset();
                message('头像已更新。');
                choose.trigger('focus');
            } catch (e) {
                message(e.responseJSON?.message || '头像保存失败，请重试。', true);
            } finally {
                ui.busy(this, false);
                $('#cancelAvatar').prop('disabled', false);
            }
        });
    }

    async function init() {
        show('#retry', false);
        try {
            const {data} = await api('/api/auth/me');
            if (!$('#profilePanel').length) return location.replace('/user/profile.html');
            await api('/api/auth/csrf');
            avatarEditor(data);
            $('#title').text(data.displayName);
            $('#detail').text('账号 ' + data.account).append($('<span>').text('用户编号 ' + data.id));
            show('#profilePanel', true);
            message('');
            api('/api/auth/email').done(({data: email}) => {
                $('#emailState').text(email.bound ? '已验证 · ' + email.masked : '尚未绑定找回密码的邮箱');
                show('#bindEmail', !email.bound);
                show('#unbindEmail', email.bound);
                if (email.bound && location.hash === '#verified') message('邮箱已验证，可用于找回密码。');
                if (!email.bound && location.hash === '#unbound') message('邮箱已解绑。绑定新邮箱后才能通过邮件找回密码。');
            }).fail(e => $('#emailState').text(e.responseJSON.message));
            api('/api/auth/github/binding').done(({data: githubBinding}) => {
                $('#githubState').text(githubBinding.bound ? '已绑定 GitHub · ' + githubBinding.login : '尚未绑定 GitHub');
                show('#unbindGithub', githubBinding.bound);
            }).fail(e => $('#githubState').text(e.responseJSON?.message || '无法读取 GitHub 绑定状态'));
        } catch (e) {
            if (e.status === 401) {
                if ($('#profilePanel').length) return location.replace('/user/login.html');
                return render();
            }
            message(e.responseJSON?.message || '账号页面加载失败，请刷新后重试。', true);
            show('#retry', true);
        }
    }

    $('#credentials').on('submit', async function (event) {
        event.preventDefault();
        if (state.sending || !fields.valid()) return;
        const path = {login: 'login', register: 'register-and-login', bind: 'github/bind',
            'bind-register': 'github/register'}[state.mode];
        state.sending = true;
        ui.busy('#submit', true);
        message();
        try {
            await post('/api/auth/' + path, Object.fromEntries(new FormData(this)));
            location.replace('/#classes');
        } catch (e) {
            message(e.responseJSON.message, true);
            if (e.status === 409 && e.responseJSON.message.includes('被使用')) {
                $('#account').attr('aria-invalid', 'true').trigger('focus');
                $('#accountError').text(e.responseJSON.message);
            }
            if (e.status === 410) show('#credentials', false);
        } finally {
            state.sending = false;
            ui.busy('#submit', false);
        }
    });
    $('#logout').on('click', async function () {
        ui.busy(this, true);
        try {
            await post('/api/auth/logout');
            location.replace('/user/login.html');
        } catch (e) { message(e.responseJSON.message, true); }
        finally { ui.busy(this, false); }
    });
    $('#unbindGithub').on('click', async function () {
        if (!confirm('确定解除当前账号与 GitHub 的绑定吗？解除后仍可使用账号密码登录。')) return;
        ui.busy(this, true);
        try {
            await post('/api/auth/github/unbind');
            $('#githubState').text('尚未绑定 GitHub');
            show('#unbindGithub', false);
            message('GitHub 已解绑。');
        } catch (e) { message(e.responseJSON?.message || 'GitHub 解绑失败，请重试。', true); }
        finally { ui.busy(this, false); }
    });
    $('#copyCode').on('click', async () => {
        $('#copyStatus').text(await ui.copy($('#userCode')[0]) ? '已复制' : '已选中，请手动复制。');
    });
    $('.ui-skip').on('click', event => {
        event.preventDefault();
        $('#main').trigger('focus');
    });
    $('#retry').on('click', init);
    $('#restart').on('click', render);
    $('#oauth').on('click', () => { state.version++; stopScan(false); });
    $(window).on('hashchange', () => { if ($('#credentials').length && location.hash !== '#main') render(); })
        .on('pagehide', () => { state.version++; stopScan(false); $('#password').val(''); })
        .on('pageshow', e => { if (e.originalEvent.persisted) location.reload(); else init(); });
})();
