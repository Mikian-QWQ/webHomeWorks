function statusText(id, text, state) {
    $(id).text(text).attr('data-state', state);
}

function showClasses(classes) {
    const list = $('#list').empty();
    if (!classes.length) {
        list.text('已连接数据库，暂无测试班级。请按 README 导入本地测试数据。');
    }
    for (const item of classes) {
        const card = $('<article>');
        $('<b aria-hidden="true">').text(item.name.slice(-2, -1)).appendTo(card);
        const body = $('<div>').appendTo(card);
        $('<h3>').text(item.name).appendTo(body);
        $('<small>').text('班级编号 ' + item.id).appendTo(body);
        $('<span>').text(item.memberCount + ' 人').appendTo(card);
        list.append(card);
    }
}

async function refresh() {
    $('#reload').prop('disabled', true).find('span').text('刷新中…');
    $('#message').prop('hidden', true);
    statusText('#health', '检测中', '');
    statusText('#database', '检测中', '');
    const [server, db] = await Promise.allSettled([api('/api/health'), api('/api/demo/classes')]);
    const online = server.value?.status === 'UP';
    statusText('#health', online ? '运行正常' : '未响应', online ? 'ok' : 'error');
    const rows = db.value?.data;
    if (Array.isArray(rows)) {
        statusText('#database', '已连接', 'ok');
        showClasses(rows);
    } else {
        statusText('#database', '未验证', 'error');
        $('#list').empty();
        const message = db.reason?.status === 404 ? '请启用 local 配置后重新启动项目。' :
            db.reason?.responseJSON?.message || '暂时无法读取班级，请检查本机服务后刷新。';
        $('#message').text(message).prop('hidden', false);
    }
    $('#time').text('上次检查 ' + new Date().toLocaleTimeString('zh-CN', {hour12: false}));
    $('#reload').prop('disabled', false).find('span').text('刷新数据');
}

$('#reload').on('click', refresh);
refresh();
