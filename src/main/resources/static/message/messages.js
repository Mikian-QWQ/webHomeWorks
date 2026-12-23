(() => {
    const sourceText = {APPLICATION_RESULT: '入班审核', NOTICE: '班级公告'};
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
        $('#notice').toggleClass('ui-alert-error', error).text(message || '').prop('hidden', !message);
    }

    function setBusy(value) {
        busy = value;
        $('#reloadMine,#reloadClass,#classSelect').prop('disabled', value).attr('aria-busy', value ? 'true' : 'false');
    }

    function showLoggedOut() {
        $('#loginHint').prop('hidden', false);
        $('#content').prop('hidden', true);
        $('#inboxSummary').text('');
    }

    function renderIdentity() {
        nav.sync(desk.context());
        nav.bindLogout();
        desk.identitySelect('#identity', async () => {
            notify('');
            nav.sync(desk.context());
            if (!desk.current()) {
                showLoggedOut();
                return;
            }
            $('#loginHint').prop('hidden', true);
            $('#content').prop('hidden', false);
            await loadAll();
        });
    }

    async function loadInbox() {
        if (busy) return;
        setBusy(true);
        const list = $('#mineList').empty().append($('<div class="ui-empty">').text('正在加载…'));
        $('#inboxSummary').text('');
        try {
            const {data} = await api('/api/messages/mine?page=1&size=' + PAGE_SIZE);
            list.empty();
            if (!data.items.length) {
                $('#inboxSummary').text('收件箱是空的。');
                list.append($('<div class="ui-empty">').text('还没有收到消息。审核结果和班级公告提醒会出现在这里。'));
                return;
            }
            for (const item of data.items) {
                const mail = $('<article class="mail-item">');
                const meta = $('<div class="mail-meta">').appendTo(mail);
                $('<span class="mail-source">').text(sourceText[item.eventType] || '系统通知').appendTo(meta);
                $('<time class="mail-time">').text(formatTime(item.createdAt)).appendTo(meta);
                $('<h3 class="mail-title">').text(item.title).appendTo(mail);
                $('<p class="mail-content">').text(item.content).appendTo(mail);
                list.append(mail);
            }
            const shown = data.items.length;
            $('#inboxSummary').text(data.total > shown
                ? '共 ' + data.total + ' 封，显示最近 ' + shown + ' 封。'
                : '共 ' + data.total + ' 封。');
        } catch (error) {
            list.empty().append($('<div class="ui-empty">').text(
                error.responseJSON?.message || '收件箱加载失败，请刷新重试。'));
        } finally {
            setBusy(false);
        }
    }

    async function loadClasses() {
        try {
            const {data} = await api('/api/classes');
            adminClasses = data.filter(item => item.role === 'ADMIN');
        } catch {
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
            .append($('<tr>').append($('<td colspan="7" class="ui-empty">').text('正在加载…')));
        try {
            const {data} = await api('/api/messages?classId=' + currentClassId + '&page=1&size=' + PAGE_SIZE);
            $('#classMeta').text('共 ' + data.total + ' 条，仅显示最近 ' + PAGE_SIZE + ' 条。');
            body.empty();
            if (!data.items.length) {
                body.append($('<tr>').append($('<td colspan="7" class="ui-empty">').text('本班还没有推送记录。')));
                return;
            }
            for (const item of data.items) {
                const row = $('<tr>');
                $('<td>').text(item.recipientName).appendTo(row);
                $('<td>').text(item.title).appendTo(row);
                $('<td>').text(channelText[item.channel] || item.channel).appendTo(row);
                $('<td>').append($('<span>').addClass('badge-status status-' + item.status)
                    .text(statusText[item.status] || item.status)).appendTo(row);
                $('<td>').text(item.attempts).appendTo(row);
                $('<td>').text(formatTime(item.createdAt)).appendTo(row);
                $('<td>').text(item.lastError || item.receipt || '—').appendTo(row);
                body.append(row);
            }
        } catch (error) {
            $('#classMeta').text('');
            body.empty().append($('<tr>').append($('<td colspan="7" class="ui-empty">')
                .text(error.responseJSON?.message || '班级推送记录加载失败，请刷新重试。')));
        }
    }

    async function loadAll() {
        await loadInbox();
        await loadClasses();
    }

    $('#reloadMine').on('click', () => {
        notify('');
        loadInbox();
    });
    $('#classSelect').on('change', function () {
        currentClassId = Number(this.value);
        notify('');
        loadClassMessages();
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
                showLoggedOut();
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
