(() => {
    const statusText = {
        PENDING: '待发送', SENDING: '发送中', RETRY: '待重试',
        ACCEPTED: '渠道已受理', FAILED: '发送失败', UNKNOWN: '结果未知'
    };
    const channelText = {SIMULATED: '模拟渠道', WECOM: '企业微信群机器人'};
    const PAGE_SIZE = 50;
    let adminClasses = [];
    let currentClassId = Number(new URLSearchParams(location.search).get('classId')) || null;
    let busy = false;

    const formatTime = value => value ? new Date(value).toLocaleString('zh-CN', {hour12: false}) : '—';

    function notify(message, error = false) {
        $('#notice').toggleClass('error', error).text(message || '').prop('hidden', !message);
    }

    function setBusy(value) {
        busy = value;
        $('#reloadMine, #reloadClass, #classSelect').prop('disabled', value);
    }

    function renderIdentity() {
        $('#account').text(desk.current() ? desk.current().displayName : '');
        desk.identitySelect('#identity', async () => {
            notify('');
            currentClassId = null;
            $('#account').text(desk.current() ? desk.current().displayName : '');
            if (!desk.current()) {
                $('#content').prop('hidden', true);
                $('#loginHint').prop('hidden', false);
                return;
            }
            $('#loginHint').prop('hidden', true);
            $('#content').prop('hidden', false);
            await loadAll();
        });
    }

    async function loadAll() {
        await loadMine();
        await loadClasses();
    }

    async function loadMine() {
        const list = $('#mineList').empty().append($('<div class="empty">').text('正在加载…'));
        try {
            const {data} = await api('/api/messages/mine?page=1&size=' + PAGE_SIZE);
            list.empty();
            if (!data.items.length) {
                list.append($('<div class="empty">').text('还没有消息记录。审核结果或班级公告提醒会出现在这里。'));
                return;
            }
            for (const item of data.items) {
                const box = $('<div class="mine-item">');
                const head = $('<div class="d-flex align-items-center justify-content-between gap-2">').appendTo(box);
                $('<h3>').text(item.title).appendTo(head);
                $('<span>').addClass('badge-status status-' + item.status)
                    .text(statusText[item.status] || item.status).appendTo(head);
                $('<div class="meta" style="white-space:pre-wrap">').text(item.content).appendTo(box);
                let meta = '渠道：' + (channelText[item.channel] || item.channel) + ' · 时间：' + formatTime(item.createdAt);
                if (item.receipt) meta += ' · 回执：' + item.receipt;
                $('<div class="meta">').text(meta).appendTo(box);
                if (item.lastError) $('<div class="reason">').text('最近错误：' + item.lastError).appendTo(box);
                list.append(box);
            }
            if (data.total > data.items.length) {
                list.append($('<div class="muted">').text('共 ' + data.total + ' 条，仅显示最近 ' + PAGE_SIZE + ' 条。'));
            }
        } catch (error) {
            list.empty().append($('<div class="empty">').text(
                error.responseJSON?.message || '消息加载失败，请刷新重试。'));
        }
    }

    async function loadClasses() {
        try {
            const {data} = await api('/api/classes');
            adminClasses = data.filter(item => item.role === 'ADMIN');
        } catch (error) {
            adminClasses = [];
        }
        if (!adminClasses.length) {
            $('#classPanel').prop('hidden', true);
            return;
        }
        $('#classPanel').prop('hidden', false);
        const select = $('#classSelect').empty();
        for (const item of adminClasses) select.append(new Option(item.name, item.id));
        if (!adminClasses.some(item => item.id === currentClassId)) currentClassId = adminClasses[0].id;
        select.val(currentClassId);
        await loadClassMessages();
    }

    async function loadClassMessages() {
        if (!currentClassId) return;
        const body = $('#classMessages').empty()
            .append($('<tr>').append($('<td colspan="7" class="empty">').text('正在加载…')));
        try {
            const {data} = await api('/api/messages?classId=' + currentClassId + '&page=1&size=' + PAGE_SIZE);
            $('#classMeta').text('共 ' + data.total + ' 条，仅显示最近 ' + PAGE_SIZE + ' 条。');
            body.empty();
            if (!data.items.length) {
                body.append($('<tr>').append($('<td colspan="7" class="empty">').text('本班还没有推送记录。')));
                return;
            }
            for (const item of data.items) {
                const row = $('<tr>');
                $('<td>').text(item.recipientName).appendTo(row);
                $('<td style="white-space:normal;min-width:140px;max-width:260px">').text(item.title).appendTo(row);
                $('<td>').text(channelText[item.channel] || item.channel).appendTo(row);
                $('<td>').append($('<span>').addClass('badge-status status-' + item.status)
                    .text(statusText[item.status] || item.status)).appendTo(row);
                $('<td>').text(item.attempts).appendTo(row);
                $('<td>').text(formatTime(item.createdAt)).appendTo(row);
                $('<td style="white-space:normal;min-width:140px;max-width:280px">')
                    .text(item.lastError || item.receipt || '—').appendTo(row);
                body.append(row);
            }
        } catch (error) {
            $('#classMeta').text('');
            body.empty().append($('<tr>').append($('<td colspan="7" class="empty">')
                .text(error.responseJSON?.message || '班级推送记录加载失败，请刷新重试。')));
        }
    }

    $('#classSelect').on('change', function () {
        currentClassId = Number(this.value);
        notify('');
        loadClassMessages();
    });
    $('#reloadMine').on('click', () => {
        notify('');
        loadMine();
    });
    $('#reloadClass').on('click', () => {
        notify('');
        loadClassMessages();
    });

    (async () => {
        try {
            await desk.ensureUser('待入班');
            renderIdentity();
            if (!desk.current()) {
                $('#loginHint').prop('hidden', false);
                $('#content').prop('hidden', true);
                return;
            }
            $('#loginHint').prop('hidden', true);
            $('#content').prop('hidden', false);
            await loadAll();
        } catch (error) {
            notify(error.responseJSON?.message || '页面初始化失败，请刷新重试。', true);
        }
    })();
})();
