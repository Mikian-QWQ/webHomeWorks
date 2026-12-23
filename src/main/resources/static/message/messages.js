(() => {
    const sourceText = {APPLICATION_RESULT: '入班审核', NOTICE: '班级公告'};
    const PAGE_SIZE = 50;
    let busy = false;

    const formatTime = value => value ? new Date(value).toLocaleString('zh-CN', {hour12: false}) : '—';

    function notify(message, error = false) {
        $('#notice').toggleClass('ui-alert-error', error).text(message || '').prop('hidden', !message);
    }

    function setBusy(value) {
        busy = value;
        $('#reloadMine').prop('disabled', value).attr('aria-busy', value ? 'true' : 'false');
    }

    function showLoggedOut() {
        $('#loginHint').prop('hidden', false);
        $('#content').prop('hidden', true);
        $('#inboxSummary').text('');
    }

    function renderIdentity() {
        $('#account').text(desk.current() ? desk.current().displayName : '');
        desk.identitySelect('#identity', async () => {
            notify('');
            $('#account').text(desk.current() ? desk.current().displayName : '');
            if (!desk.current()) {
                showLoggedOut();
                return;
            }
            $('#loginHint').prop('hidden', true);
            $('#content').prop('hidden', false);
            await loadInbox();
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

    $('#reloadMine').on('click', () => {
        notify('');
        loadInbox();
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
            await loadInbox();
        } catch (error) {
            notify(error.responseJSON?.message || '页面初始化失败，请刷新重试。', true);
        }
    })();
})();
