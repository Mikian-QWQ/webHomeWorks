// 仅限 local 的第一周原型。班级来自工作台，公告和阅读状态只保存在当前标签页。
const cacheKey = 'class-notice.preview.v1';
let notices = [];
let current = null;
let unreadOnly = false;
const classId = () => Number($('#classroom').val());
const viewer = () => $('#viewer').val();
const inClass = () => notices.filter(n => n.classId === classId());
const unread = notice => !notice.readBy.includes(viewer());
const className = () => $('#classroom option:selected').text().replace('软件工程', '');
const formatTime = new Intl.DateTimeFormat('zh-CN', {
    month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false
});

async function load() {
    $('#failure').prop('hidden', true);
    $('#loading').prop('hidden', false);
    try {
        const [classes, sample] = await Promise.all([api('/api/demo/classes'), api('/notice/demo.json')]);
        const select = $('#classroom').empty();
        for (const item of classes.data) select.append(new Option(item.name, item.id));
        if (!classes.data.length) {
            $('#loading').text('暂无测试班级，请先在工作台检查班级数据。');
            return;
        }
        try {
            const saved = JSON.parse(sessionStorage.getItem(cacheKey));
            notices = Array.isArray(saved) ? saved : sample.data;
        } catch {
            notices = sample.data;
        }
        $('#workspace').prop('hidden', false);
        resetView();
    } catch {
        $('#workspace').prop('hidden', true);
        $('#failure').prop('hidden', false);
    }
    $('#loading').prop('hidden', true);
}

function save(message) {
    try {
        sessionStorage.setItem(cacheKey, JSON.stringify(notices));
        $('#feedback').text(message);
    } catch {
        $('#feedback').text('浏览器存储不可用，刷新后本次修改将丢失。');
    }
}

function renderList() {
    const rows = inClass();
    const pending = rows.filter(unread);
    $('#count').text(pending.length);
    $('#all').attr('aria-pressed', String(!unreadOnly));
    $('#unread').attr('aria-pressed', String(unreadOnly));
    const list = $('#items').empty();
    const shown = unreadOnly ? pending : rows;
    if (!shown.length) list.text(rows.length ? '没有未读公告' : '暂无公告');
    for (const notice of shown) {
        const item = $('<button class="item">').attr('aria-current', String(current === notice));
        const title = $('<b>').text(notice.title).appendTo(item);
        if (unread(notice)) title.prepend($('<i>').text('未读'));
        $('<span>').text(notice.body).appendTo(item);
        $('<small>').text(formatTime.format(new Date(notice.time)) + '  ·  ' + notice.replies.length + ' 条回复').appendTo(item);
        item.on('click', () => {
            openNotice(notice);
            $('#heading').trigger('focus');
        }).appendTo(list);
    }
}

function renderReplies() {
    const replies = $('#replies').empty();
    $('#total').text(current.replies.length);
    if (!current.replies.length) replies.text('还没有回复，来写下第一条吧。');
    for (const reply of current.replies) {
        const row = $('<div class="reply">').appendTo(replies);
        $('<b>').text(reply.author).appendTo(row);
        $('<time>').text(formatTime.format(new Date(reply.time))).appendTo(row);
        $('<p>').text(reply.body).appendTo(row);
    }
}

function openNotice(notice) {
    current = notice;
    $('#detail').prop('hidden', !notice);
    $('#empty').prop('hidden', !!notice);
    $('#comment').val('').trigger('input');
    $('#feedback').empty();
    if (!notice) {
        $('#empty').text(inClass().length ? '选择一条公告查看详情' : '本班还没有公告');
    } else {
        if (unread(notice)) {
            notice.readBy.push(viewer());
            save('已标记为已读');
        }
        $('#heading').text(notice.title);
        $('#author').text(className() + '管理员');
        $('#published').text(formatTime.format(new Date(notice.time)));
        $('#content').text(notice.body);
        renderReplies();
    }
    renderList();
}

function resetView() {
    unreadOnly = false;
    $('#compose').prop('hidden', viewer() !== 'admin');
    $('#publish')[0].reset();
    $('#title, #body').trigger('input');
    // 默认只打开已经读过的公告，切换身份时保留未读数量。
    openNotice(inClass().find(n => !unread(n)));
}

$('#retry').on('click', load);
$('#classroom, #viewer').on('change', resetView);
$('#all, #unread').on('click', function () {
    unreadOnly = this.id === 'unread';
    renderList();
});

const dialog = $('dialog')[0];
$('#compose').on('click', () => {
    $('#destination').text('发布到' + $('#classroom option:selected').text());
    dialog.showModal();
});
$('#cancel').on('click', () => dialog.close());

$('input, textarea').on('input', function () {
    this.setCustomValidity(this.value && !this.value.trim() ? '请填写有效内容' : '');
});
$('#comment').on('input', function () {
    $('#length').text(this.value.length + ' / ' + this.maxLength);
});
$('#publish').on('submit', function (event) {
    event.preventDefault();
    if (viewer() !== 'admin') return;
    const notice = {
        id: Date.now(), classId: classId(), title: $('#title').val().trim(),
        body: $('#body').val().trim(), time: new Date().toISOString(),
        readBy: ['admin'], replies: []
    };
    notices.unshift(notice);
    unreadOnly = false;
    dialog.close();
    this.reset();
    openNotice(notice);
    save('公告已发布到本地演示');
    $('#heading').trigger('focus');
});

$('#respond').on('submit', function (event) {
    event.preventDefault();
    const body = $('#comment').val().trim();
    if (!current || !body) return;
    current.replies.push({
        author: className() + (viewer() === 'admin' ? '管理员' : '同学'),
        time: new Date().toISOString(), body
    });
    save('回复已保存到本地演示');
    $('#comment').val('').trigger('input');
    renderList();
    renderReplies();
});

load();
