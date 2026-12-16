const base = '/api/notices';
const dialog = document.querySelector('dialog');
const classroom = () => Number($('#classroom').val());
const time = value => value.replace('T', ' ').slice(0, 16);
let page = 1;
let unread = false;
let selected = null;
let busy = false;

// Serialize UI actions so a slow response cannot overwrite another class's data.
async function run(action) {
    if (busy) return;
    busy = true;
    $('#feedback,#publishError').empty();
    $('button,select,input,textarea').prop('disabled', true);
    try {
        await action();
    } catch (error) {
        const message = error.responseJSON?.message || '请求失败，请检查连接后重试。';
        $(dialog.open ? '#publishError' : '#feedback').text(message);
        if (error.status === 401 || error.status === 403) {
            $('#detail').prop('hidden', true);
            $('#items').empty();
        }
    } finally {
        busy = false;
        $('button,select,input,textarea').prop('disabled', false);
    }
}

async function load() {
    $('#loading').prop('hidden', false);
    $('#failure,#workspace').prop('hidden', true);
    try {
        const {data: context} = await api('/api/classes/context');
        $('meta[name="_csrf"]').attr('content', context.csrf);
        const viewer = $('#viewer').empty().prop('hidden', !context.samples.length);
        viewer.append(new Option('选择本地测试身份', ''));
        for (const sample of context.samples) viewer.append(new Option(sample.displayName, sample.id));
        viewer.val(context.user?.id ?? '');
        $('#who').text(context.user ? '当前用户 · ' + context.user.displayName :
            (context.samples.length ? '请先选择本地测试身份' : '请先登录后查看公告'));
        const classes = context.user ? (await api('/api/classes')).data : [];
        const select = $('#classroom').empty().prop('hidden', !classes.length);
        for (const item of classes) {
            $('<option>').val(item.id).text(item.name).attr('data-role', item.role).appendTo(select);
        }
        $('.board').prop('hidden', !classes.length);
        $('#workspace').prop('hidden', false);
        $('#compose').prop('hidden', true);
        if (classes.length) await changeClass();
        else if (context.user) $('#feedback').text('你还没有加入班级。');
    } catch (error) {
        $('#workspace').prop('hidden', true);
        $('#failure').prop('hidden', false);
        $('#who').text(error.responseJSON?.message || '暂时无法读取班级或公告');
    } finally {
        $('#loading').prop('hidden', true);
    }
}

function changeClass() {
    $('#compose').prop('hidden', $('#classroom option:selected').attr('data-role') !== 'ADMIN');
    $('#publish')[0].reset();
    return filter(false);
}

function filter(onlyUnread) {
    page = 1;
    unread = onlyUnread;
    selected = null;
    $('#detail').prop('hidden', true);
    $('#empty').prop('hidden', false).text('选择一条公告查看详情');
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

async function openNotice(id) {
    const path = base + '/' + id;
    const {data:notice} = await api(path);
    const {data:replies} = await api(path + '/replies');
    selected = id;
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
$('#viewer').on('change', function () {
    if (!this.value) return run(load);
    run(async () => {
        await api('/api/demo/identity/' + this.value, {method:'POST'});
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
$('#compose').on('click', () => {
    $('#destination').text('发布到' + $('#classroom option:selected').text());
    $('#publishError').empty();
    dialog.showModal();
});
$('#cancel').on('click', () => dialog.close());
$('#comment').on('input', function () { $('#length').text(this.value.length + ' / 300'); });
$('input,textarea').on('input', function () {
    this.setCustomValidity(this.value.trim() ? '' : '请输入有效内容');
});
$('#publish').on('submit', function (event) {
    event.preventDefault();
    run(async () => {
        const data = {classId:classroom(), title:$('#title').val().trim(), body:$('#body').val().trim()};
        const result = await api(base, {method:'POST', data});
        dialog.close();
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
