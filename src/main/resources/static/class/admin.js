(() => {
    const roster = $('#roster')[0];
    const confirm = $('#confirm')[0];
    const base = '/api/admin/';
    const show = (selector, visible) => $(selector).prop('hidden', !visible);
    let adminId, current, pending, records = [], scope = 'users', version = 0;

    function notice(text = '', error = false) {
        $('#notice').text(text).toggleClass('ui-alert-error', error);
        show('#notice', Boolean(text));
    }

    function failure(error, dialog) {
        const message = error.responseJSON?.message || '操作失败，请刷新后重试。';
        if (error.status === 401 || error.status === 403) {
            version++;
            confirm.close();
            roster.close();
            records = [];
            $('#rows,#members').empty();
            show('#panel,#identity', false);
            notice(message, true);
        } else if (dialog) $(dialog).find('[role=alert]').text(message);
        else notice(message, true);
    }

    function ask(title, question, request, success, verification = null) {
        pending = {request, success, verification};
        $('#title').text(title);
        $('#question').text(question);
        show('#verification', !!verification);
        $('#verification label').text(verification?.label || '');
        $('#name').val('').prop('disabled', !verification);
        $('#save').prop('disabled', !!verification).text(verification?.submit || '确认')
            .toggleClass('ui-danger', !!verification).toggleClass('ui-primary', !verification);
        $('#confirm [role=alert]').empty();
        confirm.showModal();
        if (verification) $('#name').trigger('focus');
    }

    $('#name').on('input', () => $('#save').prop('disabled', $('#name').val() !== pending.verification.value));
    $('.cancel').on('click', event => event.currentTarget.closest('dialog').close());
    $('#confirm').on('cancel', event => { if (confirm.dataset.saving) event.preventDefault(); });
    $('#action').on('submit', async event => {
        event.preventDefault();
        if (confirm.dataset.saving || (pending.verification && $('#name').val() !== pending.verification.value)) return;
        confirm.dataset.saving = 'true';
        $('#name').prop('readOnly', true);
        ui.busy('#save', true);
        $('#confirm .cancel').prop('disabled', true);
        try {
            await pending.request();
            confirm.close();
            if (roster.open) await loadMembers();
            else {
                notice(pending.success);
                await load();
            }
        } catch (error) { failure(error, confirm); }
        finally {
            delete confirm.dataset.saving;
            $('#name').prop('readOnly', false);
            ui.busy('#save', false);
            $('#confirm .cancel').prop('disabled', false);
        }
    });

    function entry(parent, title, subtitle, badge) {
        const row = $('<div class="entry">').appendTo(parent);
        const info = $('<div class="person">').appendTo(row);
        $('<strong>').text(title).appendTo(info);
        $('<small>').text(subtitle).appendTo(info);
        $('<span class="ui-badge">').text(badge).appendTo(row);
        return $('<div class="ui-actions">').appendTo(row);
    }

    function button(parent, label, action, warning = false) {
        $('<button type="button" class="ui-button">').text(label).toggleClass('warning', warning)
            .on('click', action).appendTo(parent);
    }

    function userRow(parent, user) {
        const self = user.id === adminId;
        const label = self ? '超级管理员' : user.canCreate ? '可建班' : '普通用户';
        const actions = entry(parent, user.displayName, user.account + ' · 编号 ' + user.id, label);
        if (self) return;
        const title = user.canCreate ? '收回建班权限' : '授予建班权限';
        button(actions, title, () => ask(title,
            '账号 ' + user.account + '（编号 ' + user.id + '）' + (user.canCreate
                ? '将不能再创建班级，已有班级中的角色保持不变。' : '将可以创建班级并管理自己新建的班级。'),
            () => api(base + 'users/' + user.id + '/creation', {method: 'PUT', data: {allowed: !user.canCreate}}),
            '已更新 ' + user.account + ' 的建班权限。'), user.canCreate);
        button(actions, '删除账号', () => ask('删除本地账号',
            '即将永久删除「' + user.account + '」（' + user.displayName + '，编号 ' + user.id + '）。此操作无法撤销。\n\n' +
            '该账号的建班权限、班级成员关系、入班申请、消息和邮箱绑定将被清除。GitHub 仅解除绑定。\n\n' +
            '所有班级都会保留。若该用户是创建者，班级将转交给其余管理员中编号最小的一位。每班须保留至少一名管理员。',
            () => api(base + 'users/' + user.id, {method: 'DELETE', data: {account: $('#name').val()}}),
            '已删除本地账号「' + user.account + '」。',
            {value: user.account, label: '输入登录账号「' + user.account + '」以确认删除', submit: '确认删除'}), true);
    }

    function classRow(parent, item) {
        const actions = entry(parent, item.name, '班级编号 ' + item.id, item.memberCount + ' 人');
        button(actions, '管理成员', () => {
            current = item;
            $('#className').text(item.name + ' · 成员权限');
            roster.showModal();
            loadMembers();
        });
        button(actions, '解散班级', () => ask('解散班级',
            '即将永久解散「' + item.name + '」（编号 ' + item.id + '）。该班的成员关系、入班申请和消息记录将被删除，所有个人账号都会保留。此操作无法撤销。',
            () => api(base + 'classes/' + item.id, {method: 'DELETE', data: {name: $('#name').val()}}),
            '已解散「' + item.name + '」。',
            {value: item.name, label: '输入完整班级名称以确认解散', submit: '确认解散'}), true);
    }

    async function loadMembers() {
        const item = current;
        const url = base + 'classes/' + item.id + '/members';
        $('#members').text('正在加载成员…');
        $('#roster [role=alert]').empty();
        try {
            const {data} = await api(url);
            if (!roster.open || current !== item) return;
            const list = $('#members').empty();
            const admins = data.filter(m => m.role === 'ADMIN').length;
            if (!data.length) list.text('班级已不存在或没有成员，请刷新班级列表。');
            for (const member of data) {
                const admin = member.role === 'ADMIN';
                const sole = admin && admins === 1;
                const actions = entry(list, member.displayName, '用户编号 ' + member.userId,
                    sole ? '唯一管理员' : admin ? '管理员' : '成员');
                if (sole) continue;
                const label = admin ? '设为成员' : '设为管理员';
                button(actions, label, () => ask(label,
                    '确认将「' + item.name + '」的 ' + member.displayName + '（编号 ' + member.userId + '）' + label + '？',
                    () => api(url + '/' + member.userId, {method: 'PUT', data: {role: admin ? 'MEMBER' : 'ADMIN'}})));
            }
        } catch (error) {
            if (current === item) {
                $('#members').empty();
                failure(error, roster);
            }
        }
    }

    function render() {
        const key = $('#search').val().trim().toLowerCase();
        const matches = records.filter(item => [item.id, item.account, item.displayName, item.name]
            .some(value => value != null && String(value).toLowerCase().includes(key)));
        const fragment = document.createDocumentFragment();
        for (const item of matches) (scope === 'users' ? userRow : classRow)(fragment, item);
        $('#rows').empty().append(fragment);
        $('#count').text(matches.length + ' / ' + records.length);
        $('#empty').text(key ? '未找到匹配项，请修改搜索条件。' : '暂无记录。');
        show('#empty', !matches.length);
    }

    async function load() {
        const request = ++version;
        records = [];
        $('#rows,#count').empty();
        show('#empty', false);
        ui.busy('#reload', true);
        try {
            const {data} = await api(base + scope);
            if (version !== request) return;
            records = data;
            render();
        } catch (error) { if (version === request) failure(error); }
        finally { if (version === request) ui.busy('#reload', false); }
    }

    function select(tab) {
        scope = tab;
        const users = tab === 'users';
        notice();
        $('#users').attr('aria-pressed', String(users));
        $('#classes').attr('aria-pressed', String(!users));
        $('#listTitle').text(users ? '注册用户' : '全部班级');
        $('#hint').text(users ? '可调整建班权限或删除本地账号。收回建班权限不影响已有班级，删除账号无法撤销。'
            : '选择班级调整成员角色。解散班级前，请核对班级编号和名称。');
        $('#search').val('').attr('placeholder', users ? '搜索姓名、账号或编号' : '搜索班名或编号');
        load();
    }

    $('#users,#classes').on('click', function () { select(this.id); });
    $('#search').on('input', render);
    $('#reload').on('click', () => { notice(); load(); });
    $(window).on('pageshow', e => { if (e.originalEvent.persisted) location.reload(); });

    api('/api/classes/context').done(({data}) => {
        nav.sync(data);
        nav.bindLogout();
        if (!data.superAdmin) {
            notice(data.user ? '只有超级管理员可以访问此页面。' : '请先登录超级管理员账号。', true);
            return;
        }
        adminId = data.user.id;
        $('#identity').text(data.user.displayName + ' · 超级管理员');
        show('#panel,#identity', true);
        select('users');
    }).fail(error => failure(error));
})();
