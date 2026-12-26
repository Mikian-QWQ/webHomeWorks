const base = '/api/notices';
const editor = document.querySelector('#editor');
const deletion = document.querySelector('#deletion');
const classroom = () => Number($('#classroom').val());
const isAdmin = () => $('#classroom option:selected').attr('data-role') === 'ADMIN';
const time = value => value.replace('T', ' ').slice(0, 16);
let page = 1;
let unread = false;
let selected = null;
let editingId = null;
let busy = false;

function clearBoard() {
    selected = null;
    editor.close();
    deletion.close();
    editingId = null;
    $('#delete-name').empty();
    $('#workspace,#profile,#logout,#welcome,#detail,#failure').prop('hidden', true);
    $('#items,#classroom,#viewer,#replies,#content,#heading,#author,#published,#count,#total,#who,#destination').empty();
    $('#publish,#respond').each(function () { this.reset(); });
    $('meta[name="_csrf"]').attr('content', '');
}

function showFailure(error) {
    clearBoard();
    if (error.status === 401) {
        $('#who').text('登录已过期');
        $('#welcome').prop('hidden', false);
        return;
    }
    $('#who').text('暂时无法读取班级或公告');
    $('#reason').text(error.responseJSON?.message || (error.status === 404
        ? '当前服务缺少接口，请确认启动的是最新版本。' : '请检查服务连接后重试。'));
    $('#failure').prop('hidden', false);
}

function updateAddress() {
    const query = new URLSearchParams({classId: classroom()});
    if (selected) query.set('noticeId', selected);
    history.replaceState(null, '', '?' + query);
}

// Serialize UI actions so a slow response cannot overwrite another class's data.
async function run(action) {
    if (busy) return;
    busy = true;
    $('#feedback,#publishError,#deleteError').empty();
    $('button,select,input,textarea').prop('disabled', true);
    try {
        await action();
    } catch (error) {
        if (error.status === 401 || error.status === 403) {
            showFailure(error);
        } else {
            const message = error.responseJSON?.message || '请求失败，请检查连接后重试。';
            $(editor.open ? '#publishError' : deletion.open ? '#deleteError' : '#feedback').text(message);
        }
    } finally {
        busy = false;
        $('button,select,input,textarea').prop('disabled', false);
    }
}

async function load() {
    clearBoard();
    $('#loading').prop('hidden', false);
    try {
        const {data: context} = await api('/api/classes/context');
        $('meta[name="_csrf"]').attr('content', context.csrf);
        const viewer = $('#viewer').empty().prop('hidden', !context.samples.length);
        viewer.append(new Option('选择本地测试身份', ''));
        for (const sample of context.samples) viewer.append(new Option(sample.displayName, sample.id));
        viewer.val(context.user?.id ?? '');
        $('#who').text(context.user ? '当前用户 · ' + context.user.displayName :
            (context.samples.length ? '请先选择本地测试身份' : '请先登录后查看公告'));
        if (!context.user && !context.samples.length) {
            $('#welcome').prop('hidden', false);
            return;
        }
        $('#profile,#logout').prop('hidden', !context.user || context.samples.length > 0);
        const classes = context.user ? (await api('/api/classes')).data : [];
        const select = $('#classroom').empty().prop('hidden', !classes.length);
        for (const item of classes) {
            $('<option>').val(item.id).text(item.name).attr('data-role', item.role).appendTo(select);
        }
        $('.board,#refresh').prop('hidden', !classes.length);
        $('#workspace').prop('hidden', false);
        $('#compose').prop('hidden', true);
        if (!classes.length) {
            if (context.user) $('#feedback').text('你还没有加入班级。请返回“我的班级”确认成员资格。');
            return;
        }
        const query = new URLSearchParams(location.search);
        const target = query.get('classId');
        if (target && !classes.some(item => String(item.id) === target)) {
            select.prepend(new Option('请选择你的班级', '')).val('');
            $('.board,#refresh').prop('hidden', true);
            $('#feedback').text('目标班级不可用，请重新选择班级。');
            return;
        }
        if (target) select.val(target);
        await changeClass();
        const id = Number(query.get('noticeId'));
        if (target && Number.isSafeInteger(id) && id > 0) await openNotice(id);
    } catch (error) {
        showFailure(error);
    } finally {
        $('#loading').prop('hidden', true);
    }
}

function changeClass() {
    $('#classroom option[value=""]').remove();
    $('.board,#refresh').prop('hidden', false);
    $('#compose,#manage').prop('hidden', !isAdmin());
    $('#publish')[0].reset();
    return filter(false);
}

function clearSelection() {
    selected = null;
    updateAddress();
    $('#detail').prop('hidden', true);
    $('#heading,#content,#author,#published,#replies,#total').empty();
    $('#comment').val('');
    $('#empty').prop('hidden', false).text('选择一条公告查看详情');
}

function filter(onlyUnread) {
    page = 1;
    unread = onlyUnread;
    clearSelection();
    $('#items').empty();
    $('#pages').prop('hidden', true);
    $('#all').attr('aria-pressed', String(!unread));
    $('#unread').attr('aria-pressed', String(unread));
    return list();
}

async function list() {
    const {data} = await api(base, {data:{classId:classroom(), page, size:10, unread}});
    if (page > 1 && !data.items.length) {
        page--;
        return list();
    }
    $('#count').text(data.unreadCount);
    const items = $('#items').empty();
    if (!data.total) items.text(unread ? '没有未读公告' : '本班还没有公告');
    for (const notice of data.items) {
        const item = $('<button class="item">').attr('aria-current', String(selected === notice.id));
        const title = $('<b>').text(notice.title).appendTo(item);
        if (notice.unread) $('<i>').text('未读').prependTo(title);
        $('<span>').text(notice.author).appendTo(item);
        $('<small>').text(time(notice.time) + ' · ' + notice.replyCount + ' 条回复').appendTo(item);
        item.on('click', () => run(() => openNotice(notice.id))).appendTo(items);
    }
    $('#pages').prop('hidden', data.total <= 10);
    $('#prev').prop('hidden', page === 1);
    $('#next').prop('hidden', page * 10 >= data.total);
    $('#page').text(page + ' / ' + Math.ceil(data.total / 10));
}

function appendReply(reply) {
    const row = $('<div class="reply">').appendTo('#replies');
    $('<b>').text(reply.author).appendTo(row);
    $('<time>').text(time(reply.time)).appendTo(row);
    $('<p>').text(reply.body).appendTo(row);
    $('#total').text($('#replies .reply').length);
}

// 另一个管理员可能已经删除当前公告。
async function requestNotice(id, options) {
    try {
        return (await api(base + '/' + id, options)).data;
    } catch (error) {
        if (error.status !== 404) throw error;
        await refreshAfterRemoval('公告已不存在。');
        return null;
    }
}

async function openNotice(id) {
    const path = base + '/' + id;
    const notice = await requestNotice(id);
    if (!notice) return;
    if (notice.classId !== classroom()) {
        $('#feedback').text('公告不属于当前班级，请从列表重新选择。');
        return;
    }
    const {data:replies} = await api(path + '/replies');
    selected = id;
    updateAddress();
    $('#empty').prop('hidden', true);
    $('#detail').prop('hidden', false);
    $('#heading').text(notice.title).trigger('focus');
    $('#author').text(notice.author);
    $('#published').text(time(notice.time));
    $('#content').text(notice.body);
    $('#comment').val('').trigger('input');
    $('#replies').empty();
    $('#total').text(0);
    for (const reply of replies) appendReply(reply);
    await api(path + '/read', {method:'PUT'});
    await list();
}

$('#retry').on('click', () => run(load));
$('#refresh').on('click', () => run(load));
$('#logout').on('click', () => run(async () => {
    await api('/api/auth/logout', {method:'POST'});
    clearBoard();
    location.replace('/');
}));
window.addEventListener('pageshow', event => {
    if (event.persisted) location.reload();
});
$('dialog').on('cancel', event => { if (busy) event.preventDefault(); });
$('#viewer').on('change', function () {
    if (!this.value) return run(load);
    run(async () => {
        await api('/api/demo/identity/' + this.value, {method:'POST'});
        history.replaceState(null, '', location.pathname);
        await load();
    });
});
$('#classroom').on('change', () => run(changeClass));
$('#all,#unread').on('click', function () { run(() => filter(this.id === 'unread')); });
$('#prev,#next').on('click', function () {
    run(async () => {
        const old = page;
        page += this.id === 'prev' ? -1 : 1;
        try { await list(); } catch (e) { page = old; throw e; }
    });
});
function openEditor(id) {
    if (!isAdmin()) return;
    editingId = id;
    $('#form-title').text(id ? '编辑公告' : '发布公告');
    $('#save').text(id ? '保存修改' : '确认发布');
    $('#destination').text((id ? '所属班级：' : '发布到：') + $('#classroom option:selected').text());
    $('#title').val(id ? $('#heading').text() : '');
    $('#body').val(id ? $('#content').text() : '');
    $('#title,#body').each(function () { this.setCustomValidity(''); });
    $('#publishError').empty();
    editor.showModal();
}

async function refreshAfterRemoval(message) {
    editor.close();
    deletion.close();
    clearSelection();
    $('#items,#count').empty();
    $('#feedback').text(message);
    await list();
}

$('#compose').on('click', () => openEditor(null));
$('#edit').on('click', () => { if (selected) openEditor(selected); });
$('#cancel').on('click', () => editor.close());
$('#remove').on('click', () => {
    if (!isAdmin() || !selected) return;
    $('#delete-name').text($('#heading').text());
    $('#deleteError').empty();
    deletion.showModal();
});
$('#keep').on('click', () => deletion.close());
$('#confirmDelete').on('click', () => run(async () => {
    if (!isAdmin() || !selected || !deletion.open) return;
    if (await requestNotice(selected, {method:'DELETE'})) {
        await refreshAfterRemoval('公告已删除。');
    }
}));
$('#comment').on('input', function () { $('#length').text(this.value.length + ' / 300'); });
$('input,textarea').on('input', function () {
    this.setCustomValidity(this.value.trim() ? '' : '请输入有效内容');
});
$('#publish').on('submit', function (event) {
    event.preventDefault();
    run(async () => {
        if (!isAdmin() || !editor.open) return;
        const data = {title:$('#title').val().trim(), body:$('#body').val().trim()};
        if (editingId) {
            const updated = await requestNotice(editingId, {method:'PUT', data});
            if (!updated) return;
            editor.close();
            $('#heading').text(updated.title).trigger('focus');
            $('#content').text(updated.body);
            await list();
            return;
        }
        const result = await api(base, {method:'POST', data:{...data, classId:classroom()}});
        editor.close();
        this.reset();
        await filter(false);
        await openNotice(result.data.id);
    });
});
$('#respond').on('submit', function (event) {
    event.preventDefault();
    run(async () => {
        const data = {body:$('#comment').val().trim()};
        const result = await api(base + '/' + selected + '/replies', {method:'POST', data});
        appendReply(result.data);
        $('#comment').val('').trigger('input');
        await list();
    });
});
run(load);
