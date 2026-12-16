(() => {
    const editor = document.querySelector('#editor');
    const confirmDialog = document.querySelector('#confirm');
    let current, editingId, target, busy = false;
    const show = (id, visible) => $(id).prop('hidden', !visible);
    const role = value => value === 'ADMIN' ? '管理员' : '成员';

    function notify(message, error = false) {
        $('#notice').toggleClass('error', error).text(message).prop('hidden', !message);
    }

    async function run(action) {
        if (busy) return;
        busy = true;
        notify('');
        $('dialog p').empty();
        $('button:enabled,select:enabled').addClass('waiting').prop('disabled', true);
        try {
            await action();
        } catch (err) {
            if (!$('#empty').prop('hidden')) $('#empty').text('未能加载班级，请刷新页面重试。');
            const message = err.responseJSON?.message || '请求失败，请检查服务并重新加载页面。';
            if ($('dialog[open]').length) $('dialog[open] p').text(message);
            else notify(message, true);
        } finally {
            $('.waiting').prop('disabled', false).removeClass('waiting');
            busy = false;
        }
    }

    async function switchTo(id) {
        await api('/api/demo/identity/' + id, {method: 'POST'});
        await load();
    }

    async function load(preferred) {
        show('#workspace, #create, #switch', false);
        $('#account, #choices, #members, #code').empty();
        $('#empty').text('正在加载班级…').prop('hidden', false);
        const {data: context} = await api('/api/classes/context');
        $('meta[name="_csrf"]').attr('content', context.csrf);
        if (context.samples.length) {
            const select = $('#identity').empty();
            for (const item of context.samples) select.append(new Option(item.displayName, item.id));
            if (!context.user) return switchTo(context.samples[0].id);
            select.val(context.user.id);
            show('#switch', true);
        } else if (context.user) {
            $('#account').text(context.user.displayName);
        }
        if (!context.user) {
            $('#empty').text('请先登录。若要本地测试，请按 README 初始化测试数据。');
            return;
        }
        show('#create', context.canCreate);
        const {data: classes} = await api('/api/classes');
        if (!classes.length) {
            $('#empty').text(context.canCreate ? '你还没有班级，可以点击“创建班级”。' : '你暂未加入任何班级。入班申请通过后，请刷新页面。');
            return;
        }
        for (const item of classes) {
            $('<button type="button">').text(item.name).attr('data-id', item.id)
                .on('click', () => run(() => selectClass(item))).appendTo('#choices');
        }
        show('#empty', false);
        show('#workspace', true);
        await selectClass(classes.find(item => item.id === preferred) || classes[0]);
    }

    async function selectClass(item) {
        current = item;
        const admin = item.role === 'ADMIN';
        $('#choices button').attr('aria-current', 'false').filter('[data-id="' + item.id + '"]').attr('aria-current', 'true');
        $('#role').text('我的身份 · ' + role(item.role));
        $('#name').text(item.name);
        $('#description').text(item.description || '暂无班级简介');
        $('#code').text(item.inviteCode || '');
        show('#admin, #actions', admin);
        $('#count').empty();
        const rows = $('#members').empty();
        const {data} = await api('/api/classes/' + item.id + '/members');
        $('#count').text(data.length + ' 人');
        const onlyAdmin = data.filter(m => m.role === 'ADMIN').length === 1;
        for (const m of data) {
            const tr = $('<tr>').appendTo(rows);
            for (const value of [m.displayName, m.studentNo || '未登记', role(m.role)]) {
                $('<td>').text(value).appendTo(tr);
            }
            if (!admin) continue;
            const cell = $('<td>').appendTo(tr);
            const locked = onlyAdmin && m.role === 'ADMIN';
            $('<button type="button" class="remove">').prop('disabled', locked)
                .text(locked ? '唯一管理员' : '移除').on('click', () => {
                    target = m;
                    $('#question').text('将“' + m.displayName + '”移出“' + item.name + '”后，该成员将失去本班访问权限。');
                    $('#confirm p').empty();
                    confirmDialog.showModal();
                }).appendTo(cell);
        }
    }

    function openEditor(item) {
        editingId = item?.id;
        $('#title').text(item ? '编辑班级' : '创建班级');
        $('#className').val(item?.name || '');
        $('#summary').val(item?.description || '');
        $('#editor p').empty();
        editor.showModal();
    }

    $('#identity').on('change', function () {
        const id = this.value;
        show('#workspace, #create', false);
        run(() => switchTo(id));
    });
    $('#reload').on('click', () => run(() => load(current.id)));
    $('#create').on('click', () => openEditor());
    $('#edit').on('click', () => openEditor(current));
    $('.cancel').on('click', function () {this.closest('dialog').close();});
    $('#copy').on('click', async () => {
        try {
            await navigator.clipboard.writeText(current.inviteCode);
            notify('邀请码已复制。');
        } catch {
            notify('浏览器未允许复制，请选中邀请码手动复制。', true);
        }
    });
    $('#form').on('submit', event => {
        event.preventDefault();
        run(async () => {
            const name = $('#className').val().trim();
            if (!name) return $('#editor p').text('班级名称不能为空。');
            const path = editingId ? '/api/classes/' + editingId : '/api/classes';
            const {data} = await api(path, {
                method: editingId ? 'PATCH' : 'POST',
                data: {name, description: $('#summary').val().trim()}
            });
            editor.close();
            await load(editingId || data.id);
            notify(editingId ? '班级信息已保存。' : '已创建班级，可以复制邀请码。');
        });
    });
    $('#remove').on('click', () => run(async () => {
        await api('/api/classes/' + current.id + '/members/' + target.userId, {method:'DELETE'});
        confirmDialog.close();
        await load(current.id);
        notify('已移除成员“' + target.displayName + '”。');
    }));
    run(() => load());
})();
