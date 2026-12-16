(() => {
    const editor = document.querySelector('#editor');
    const confirmation = document.querySelector('#confirm');
    const show = (selector, visible) => $(selector).prop('hidden', !visible);
    const isAdmin = item => item.role === 'ADMIN';
    const role = item => isAdmin(item) ? '管理员' : '成员';
    let user, current, editing, removing, busy = false;

    function notify(message = '', error = false) {
        $('#notice').text(message).toggleClass('error', error).prop('hidden', !message);
    }

    function clearClasses() {
        current = null;
        show('#workspace, #create, #edit, #invite, #empty, #welcome', false);
        $('#choices, #members, #name, #description, #code, #summary, #role, #count').empty();
    }

    function empty(title, hint) {
        $('#emptyTitle').text(title);
        $('#hint').text(hint);
        show('#empty', true);
    }

    async function run(action) {
        if (busy) return;
        busy = true;
        notify();
        $('dialog [role=alert]').empty();
        $('button').prop('disabled', true);
        try {
            await action();
        } catch (err) {
            const message = err.responseJSON?.message || '操作未完成，请检查网络并刷新。';
            // A stale tab must not keep showing another account's member list or invite code.
            if (err.status === 401 || err.status === 403 || !$('dialog[open]').length) {
                editor.close();
                confirmation.close();
                clearClasses();
                $('#account').empty();
                show('#profile, #logout', false);
                empty('请重新加载班级', message);
            } else {
                $('dialog[open] [role=alert]').text(message);
            }
        } finally {
            busy = false;
            $('button').prop('disabled', false);
        }
    }

    async function load(preferred) {
        const {data} = await api('/api/classes/context');
        clearClasses();
        user = data.user;
        $('meta[name="_csrf"]').attr('content', data.csrf);
        $('#account').text(user?.displayName || '');
        show('#profile, #logout', Boolean(user));
        if (!user) {
            $('#summary').text('查看班级信息与成员名单。');
            show('#welcome', true);
            return;
        }
        const {data: list} = await api('/api/classes');
        show('#create', data.canCreate);
        $('#summary').text(data.canCreate ? '管理班级信息、邀请码与成员名单。' : '查看你所在的班级与成员名单。');
        if (!list.length) {
            empty('暂无班级', data.canCreate ? '点击“创建班级”，开始建立你的第一个班级。' : '加入班级后，你可以在这里查看班级信息。');
            return;
        }
        $('#total').text(list.length);
        for (const item of list) {
            $('<button type="button">').text(item.name).attr('data-id', item.id)
                .on('click', () => run(() => select(item.id))).appendTo('#choices');
        }
        await select(list.find(item => item.id === preferred)?.id ?? list[0].id);
        show('#workspace', true);
    }

    async function select(id) {
        const path = '/api/classes/' + id;
        const [{data: item}, {data: members}] = await Promise.all([api(path), api(path + '/members')]);
        current = item;
        $('#choices button').each(function () {
            this.setAttribute('aria-current', String(this.dataset.id === String(id)));
        });
        $('#role').text('我的身份 · ' + role(item));
        $('#name').text(item.name);
        $('#notices').attr('href', '/notice/index.html?classId=' + item.id);
        $('#description').text(item.description || '暂无班级简介');
        $('#code').text(isAdmin(item) ? item.inviteCode : '');
        show('#invite, #edit, #actions', isAdmin(item));
        $('#count').text(members.length + ' 人');
        const rows = $('#members').empty();
        const admins = members.filter(isAdmin).length;
        for (const member of members) {
            const row = $('<tr>').appendTo(rows);
            const name = $('<td>').text(member.displayName).appendTo(row);
            if (member.userId === user.id) $('<small>').text('我').appendTo(name);
            $('<td>').text(role(member)).appendTo(row);
            if (!isAdmin(item)) continue;
            const cell = $('<td>').appendTo(row);
            if (admins === 1 && isAdmin(member)) {
                $('<small>').text('唯一管理员').appendTo(cell);
                continue;
            }
            $('<button type="button">').text('移除').attr('aria-label', '移除' + member.displayName)
                .on('click', () => {
                    removing = member;
                    $('#question').text('将“' + member.displayName + '”移出“' + item.name + '”后，该成员将失去本班访问权限。');
                    $('#confirm [role=alert]').empty();
                    confirmation.showModal();
                }).appendTo(cell);
        }
    }

    function openEditor(item) {
        editing = item;
        $('#editTitle').text(item ? '编辑班级' : '创建班级');
        $('#save').text(item ? '保存修改' : '确认创建');
        $('#className').val(item?.name || '');
        $('#intro').val(item?.description || '');
        $('#editor [role=alert]').empty();
        editor.showModal();
    }

    $('#create').on('click', () => openEditor(null));
    $('#edit').on('click', () => openEditor(current));
    $('.cancel').on('click', event => event.currentTarget.closest('dialog').close());
    $('dialog').on('cancel', event => { if (busy) event.preventDefault(); });
    $('#retry').on('click', () => run(() => load()));
    $('#reload').on('click', () => run(() => load(current.id)));
    $('#settings').on('submit', event => {
        event.preventDefault();
        const name = $('#className').val().trim();
        if (!name) {
            $('#editor [role=alert]').text('请填写班级名称。');
            $('#className').trigger('focus');
            return;
        }
        run(async () => {
            const data = {name, description: $('#intro').val().trim()};
            const result = editing
                ? await api('/api/classes/' + editing.id, {method: 'PATCH', data})
                : await api('/api/classes', {method: 'POST', data});
            editor.close();
            await load(editing?.id ?? result.data.id);
            notify(editing ? '班级信息已保存。' : '班级已创建，你已成为本班管理员。');
        });
    });
    $('#remove').on('click', () => run(async () => {
        const id = current.id;
        await api('/api/classes/' + id + '/members/' + removing.userId, {method: 'DELETE'});
        confirmation.close();
        await load(id);
        notify('已移除“' + removing.displayName + '”。');
    }));
    $('#copy').on('click', async () => {
        try {
            await navigator.clipboard.writeText(current.inviteCode);
            notify('邀请码已复制。');
        } catch {
            window.getSelection().selectAllChildren(document.querySelector('#code'));
            notify('已选中邀请码，请手动复制。');
        }
    });

    $('#logout').on('click', () => run(async () => {
        await api('/api/auth/logout', {method: 'POST'});
        location.replace('/');
    }));
    // A restored page must not display the previous user's private data.
    window.addEventListener('pageshow', event => {
        if (event.persisted) location.reload();
    });
    run(() => load());
})();
