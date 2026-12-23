(() => {
    const editor = $('#editor')[0];
    const confirm = $('#confirm')[0];
    const fields = ui.fields('#settings');
    const show = (selector, visible) => $(selector).prop('hidden', !visible);
    const admin = item => item?.role === 'ADMIN';
    const role = item => admin(item) ? '管理员' : '成员';
    const state = {user: null, classes: [], current: null, members: [], version: 0, memberRequest: 0};
    const path = id => '/api/classes/' + id;
    let editing, removing;

    let noteTimeout;
    function notify(text = '', error = false) {
        clearTimeout(noteTimeout);
        if (text && !error) noteTimeout = setTimeout(() => notify(), 4500);
        $('#notice').text(text).toggleClass('ui-alert-error', error);
        show('#notice', Boolean(text));
    }

    function empty(title, hint) {
        $('#emptyTitle').text(title);
        $('#hint').text(hint);
        show('#empty', true);
    }

    function clear() {
        state.version++;
        state.current = state.user = null;
        state.classes = [];
        state.members = [];
        editor.close();
        confirm.close();
        show('#workspace,#profile,#logout,#create,#permissions,#empty,#welcome,#invite,#edit,#leave', false);
        $('#choices,#members,#name,#description,#code,#account,#role,#count').empty();
    }

    function handle(error, target, id) {
        const message = error.responseJSON?.message || '操作未完成，请稍后重试。';
        if (error.status === 401 || error.responseJSON?.code === 'SESSION_CHANGED') {
            clear();
            $('#summary').text('请重新登录以查看班级。');
            show('#welcome', true);
            notify(message, true);
        } else if (error.status === 403 && error.getResponseHeader?.('X-CSRF-Invalid') !== 'true') {
            editor.close();
            confirm.close();
            if (id) dropClass(id);
            else show('#create', false);
            notify(message, true);
            load();
        } else if (target) {
            $(target).text(message).prop('hidden', false);
        } else notify(message, true);
    }

    function directory() {
        const hasClasses = state.classes.length > 0;
        show('#workspace', hasClasses);
        show('#empty', !hasClasses);
        if (!hasClasses) {
            empty('暂无班级', state.canCreate ? '点击“创建班级”，建立你的第一个班级。' : '加入班级后，你可以在这里查看成员名单。');
        }
        $('#total').text(state.classes.length);
        const list = $('#choices').empty();
        for (const item of state.classes) {
            $('<button type="button" class="choice">').text(item.name)
                .attr({'data-id': item.id, 'aria-current': String(item.id === state.current?.id)}).appendTo(list);
        }
    }

    function details() {
        const item = state.current;
        if (!item) return;
        $('#name').text(item.name);
        $('#role').text('我的身份 · ' + role(item));
        $('#description').text(item.description || '暂无班级简介');
        $('#code').text(admin(item) ? item.inviteCode : '');
        show('#invite,#edit,#actions', admin(item));
        show('#leave', item.role === 'MEMBER');
        $('#choices .choice').each(function () {
            this.setAttribute('aria-current', String(Number(this.dataset.id) === item.id));
        });
    }

    function roster() {
        const keyword = $('#search').val().trim().toLocaleLowerCase();
        const filter = $('#filter').val();
        const matches = state.members.filter(member => (!filter || member.role === filter)
            && member.displayName.toLocaleLowerCase().includes(keyword));
        const total = state.members.length;
        $('#count').text((keyword || filter ? matches.length + ' / ' : '') + total + ' 人');
        show('#noResults', Boolean(total && !matches.length));
        show('#table', matches.length > 0);
        const fragment = document.createDocumentFragment();
        const soleAdmin = state.members.filter(admin).length === 1;
        for (const member of matches) {
            const row = $('<tr>').appendTo(fragment);
            const name = $('<td>').text(member.displayName).appendTo(row);
            if (ui.avatar) name.prepend(ui.avatar(member));
            if (member.userId === state.user.id) $('<small class="self">我</small>').appendTo(name);
            $('<td>').text(role(member)).appendTo(row);
            if (!admin(state.current)) continue;
            const cell = $('<td>').appendTo(row);
            if (soleAdmin && admin(member)) {
                $('<small class="sole">唯一管理员</small>').appendTo(cell);
            } else {
                $('<button type="button" class="ui-button remove-member">移除</button>')
                    .attr({'aria-label': '移除' + member.displayName, 'data-id': member.userId}).appendTo(cell);
            }
        }
        $('#members').empty().append(fragment);
    }

    function activate(item, members = []) {
        state.version++;
        state.current = item;
        state.members = members;
        $('#search,#filter').val('');
        show('#detailError,#retryDetail,#memberError,#memberLoading', false);
        ui.busy('#reload', false);
        details();
        roster();
        const content = document.querySelector('.workspace .content');
        if (content && !window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
            content.classList.remove('is-switching');
            void content.offsetWidth;
            content.classList.add('is-switching');
            content.addEventListener('animationend', () => content.classList.remove('is-switching'), {once: true});
        }
    }

    async function load() {
        const version = ++state.version;
        show('#loading', !state.user);
        ui.busy('#retry', true);
        try {
            const {data} = await api('/api/classes/context');
            if (version !== state.version) return;
            if (state.user && state.user.id !== data.user?.id) clear();
            state.user = data.user;
            state.canCreate = data.canCreate;
            $('#account').text(state.user?.displayName || '');
            if (state.user && ui.avatar) $('#account').prepend(ui.avatar(state.user));
            show('#profile,#logout', Boolean(state.user));
            show('#welcome', !state.user);
            show('#empty', false);
            show('#create', Boolean(data.canCreate));
            show('#permissions', Boolean(data.superAdmin));
            $('#summary').text(!state.user ? '查看班级信息与成员名单。' : data.canCreate
                ? '管理班级信息、邀请码与成员名单。' : '查看你所在的班级与成员名单。');
            if (!state.user) return;
            const before = state.version;
            const {data: list} = await api('/api/classes');
            if (before !== state.version) return;
            state.classes = list;
            const item = list.find(c => c.id === state.current?.id) || list[0];
            directory();
            if (item) {
                activate(item);
                refresh();
            }
        } catch (error) {
            if (version !== state.version) return;
            if (error.status === 401) handle(error);
            else {
                $('#summary').text('班级信息加载失败。');
                empty('暂时无法读取班级', error.responseJSON?.message || '页面初始化失败，请刷新后重试。');
            }
        } finally {
            show('#loading', false);
            ui.busy('#retry', false);
        }
    }

    async function detail() {
        const item = state.current;
        const version = state.version;
        show('#detailError,#retryDetail', false);
        try {
            const {data} = await api(path(item.id));
            if (version !== state.version) return;
            state.classes = state.classes.map(c => c.id === data.id ? data : c);
            state.current = data;
            $('#choices .choice[aria-current=true]').text(data.name);
            details();
            roster();
        } catch (error) {
            if (version !== state.version) return;
            show('#retryDetail', true);
            handle(error, '#detailError', item.id);
        }
    }

    async function refresh() {
        const item = state.current;
        if (!item) return;
        const request = ++state.memberRequest;
        const valid = () => state.current?.id === item.id && request === state.memberRequest;
        ui.busy('#reload', true);
        show('#memberLoading', !state.members.length);
        show('#memberError', false);
        try {
            const {data} = await api(path(item.id) + '/members');
            if (!valid()) return;
            state.members = data;
            const me = data.find(m => m.userId === state.user.id);
            if (me && me.role !== state.current.role) {
                if (admin(me)) detail();
                else {
                    state.current.role = me.role;
                    delete state.current.inviteCode;
                    details();
                }
            }
            roster();
        } catch (error) {
            if (valid()) handle(error, '#memberError', item.id);
        } finally {
            if (valid()) {
                ui.busy('#reload', false);
                show('#memberLoading', false);
            }
        }
    }

    function dropClass(id) {
        state.classes = state.classes.filter(item => item.id !== id);
        state.version++;
        state.current = null;
        state.members = [];
        $('#members,#code,#name,#description').empty();
        directory();
        if (state.classes.length) {
            activate(state.classes[0]);
            refresh();
        }
    }

    function openEditor(item) {
        editing = item;
        $('#editTitle').text(item ? '编辑班级' : '创建班级');
        $('#save').text(item ? '保存修改' : '确认创建');
        $('#className').val(item?.name || '');
        $('#intro').val(item?.description || '');
        $('#editor [role=alert]').empty();
        fields.reset();
        editor.showModal();
        $(matchMedia('(pointer: coarse)').matches ? '#editTitle' : '#className').trigger('focus');
    }

    async function submit(dialog, button, action) {
        if (dialog.dataset.saving) return;
        dialog.dataset.saving = 'true';
        ui.busy(button, true);
        $(dialog).find('.cancel').prop('disabled', true);
        try {
            await action();
        } catch (error) {
            handle(error, $(dialog).find('[role=alert]'), dialog === editor ? editing?.id : state.current?.id);
        } finally {
            delete dialog.dataset.saving;
            ui.busy(button, false);
            $(dialog).find('.cancel').prop('disabled', false);
        }
    }

    $('#settings').on('submit', event => {
        event.preventDefault();
        if (!fields.valid()) return;
        submit(editor, '#save', async () => {
            const data = {name: $('#className').val().trim(), description: $('#intro').val().trim()};
            if (editing) {
                await api(path(editing.id), {method: 'PATCH', data});
                state.version++;
                Object.assign(state.current, data);
                $('#choices .choice[aria-current=true]').text(data.name);
                details();
            } else {
                const {data: item} = await api('/api/classes', {method: 'POST', data});
                state.classes.unshift(item);
                directory();
                activate(item, [{userId: state.user.id, displayName: state.user.displayName,
                    avatarUrl: state.user.avatarUrl, role: item.role}]);
            }
            editor.close();
            notify(editing ? '班级信息已保存。' : '班级已创建，你已成为本班管理员。');
        });
    });
    function confirmRemoval(member) {
        removing = member;
        $('#removeTitle').text(member ? '确认移除成员？' : '确认退出班级？');
        $('#remove').text(member ? '确认移除' : '确认退出');
        $('#question').text(member
            ? '将“' + member.displayName + '”移出“' + state.current.name + '”后，该成员将失去本班访问权限。'
            : '退出“' + state.current.name + '”后将无法再查看本班名单。重新加入需要再次申请。');
        $('#confirm [role=alert]').empty();
        confirm.showModal();
    }
    $('#leave').on('click', () => confirmRemoval(null));
    $('#members').on('click', '.remove-member', function () {
        const member = state.members.find(m => m.userId === Number(this.dataset.id));
        if (member) confirmRemoval(member);
    });
    $('#remove').on('click', () => submit(confirm, '#remove', async () => {
        const id = state.current.id;
        try {
            const suffix = removing ? '/members/' + removing.userId : '/membership';
            await api(path(id) + suffix, {method: 'DELETE'});
        } catch (error) {
            if (error.status !== 404) throw error;
            confirm.close();
            refresh();
            notify(error.responseJSON.message, true);
            return;
        }
        confirm.close();
        state.memberRequest++;
        ui.busy('#reload', false);
        if (!removing || removing.userId === state.user.id) dropClass(id);
        else {
            state.members = state.members.filter(member => member.userId !== removing.userId);
            roster();
        }
        $(state.current ? '#membersTitle' : '#retry').trigger('focus');
        notify(removing ? '已移除“' + removing.displayName + '”。' : '已退出班级。');
    }));

    $('#choices').on('click', '.choice', function () {
        const item = state.classes.find(c => c.id === Number(this.dataset.id));
        if (!item || item.id === state.current?.id) return;
        notify();
        activate(item);
        detail();
        refresh();
    });
    $('#search').on('input', roster);
    $('#filter').on('change', roster);
    $('#create').on('click', () => openEditor(null));
    $('#edit').on('click', () => openEditor(state.current));
    $('.cancel').on('click', event => event.currentTarget.closest('dialog').close());
    $('.ui-dialog').on('cancel', function (event) { if (this.dataset.saving) event.preventDefault(); });
    $('#retry').on('click', load);
    $('#reload').on('click', () => { notify(); refresh(); });
    $('#retryDetail').on('click', detail);
    $('#copy').on('click', async () => notify(await ui.copy($('#code')[0]) ? '邀请码已复制。' : '已选中邀请码，请手动复制。'));
    $('#logout').on('click', async function () {
        ui.busy(this, true);
        try {
            await api('/api/auth/logout', {method: 'POST'});
            clear();
            location.replace('/');
        } catch (error) { handle(error); }
        finally { ui.busy(this, false); }
    });
    $(window).on('pageshow', e => { if (e.originalEvent.persisted) location.reload(); });
    $(window).on('beforeunload', event => {
        if (editor.open && !editor.dataset.saving &&
            ($('#className').val() !== (editing?.name || '') || $('#intro').val() !== (editing?.description || ''))) {
            event.preventDefault();
            event.originalEvent.returnValue = true;
        }
    });
    load();
})();
