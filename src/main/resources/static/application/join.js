(() => {
    let preview = null;
    let busy = false;
    const statusText = {PENDING: '待审核', APPROVED: '已通过', REJECTED: '未通过'};
    const formatTime = value => value ? new Date(value).toLocaleString('zh-CN', {hour12: false}) : '—';

    function notify(message, error = false) {
        $('#notice').toggleClass('error', error).text(message || '').prop('hidden', !message);
    }

    function setBusy(value) {
        busy = value;
        $('#previewBtn, #submitBtn, #reloadMine').prop('disabled', value);
    }

    function renderIdentity() {
        $('#account').text(desk.current() ? desk.current().displayName : '');
        desk.identitySelect('#identity', async () => {
            preview = null;
            $('#previewBox').prop('hidden', true);
            $('#inviteCode').val('');
            notify('');
            $('#account').text(desk.current() ? desk.current().displayName : '');
            await loadMine();
        });
    }

    async function loadMine() {
        const list = $('#mineList').empty().append($('<div class="empty">').text('正在加载…'));
        try {
            const {data} = await api('/api/applications/mine');
            list.empty();
            if (!data.length) {
                list.append($('<div class="empty">').text('还没有申请记录。输入邀请码提交第一条申请。'));
                return;
            }
            for (const item of data) {
                const box = $('<div class="mine-item">');
                const head = $('<div class="d-flex align-items-center justify-content-between gap-2">').appendTo(box);
                $('<h3>').text(item.className).appendTo(head);
                $('<span>').addClass('badge-status status-' + item.status)
                    .text(statusText[item.status] || item.status).appendTo(head);
                let meta = '申请时间：' + formatTime(item.createdAt);
                if (item.reviewedAt) meta += ' · 审核时间：' + formatTime(item.reviewedAt);
                $('<div class="meta">').text(meta).appendTo(box);
                if (item.reason) {
                    $('<div class="reason">')
                        .text((item.status === 'REJECTED' ? '拒绝原因：' : '审核备注：') + item.reason)
                        .appendTo(box);
                }
                list.append(box);
            }
        } catch (error) {
            list.empty().append($('<div class="empty">').text(
                error.responseJSON?.message || '申请记录加载失败，请刷新重试。'));
        }
    }

    $('#previewForm').on('submit', async event => {
        event.preventDefault();
        if (busy) return;
        const code = $('#inviteCode').val().trim();
        if (!code) {
            notify('请输入邀请码。', true);
            return;
        }
        setBusy(true);
        notify('');
        try {
            const {data} = await api('/api/applications/preview?inviteCode=' + encodeURIComponent(code));
            preview = {...data, inviteCode: code};
            $('#previewName').text(data.name);
            $('#previewBox').prop('hidden', false);
            notify('已找到班级，请确认后提交申请。');
        } catch (error) {
            preview = null;
            $('#previewBox').prop('hidden', true);
            notify(error.responseJSON?.message || '查询失败，请稍后重试。', true);
        } finally {
            setBusy(false);
        }
    });

    $('#inviteCode').on('input', () => {
        preview = null;
        $('#previewBox').prop('hidden', true);
        notify('');
    });

    $('#submitBtn').on('click', async () => {
        if (busy || !preview) return;
        setBusy(true);
        notify('');
        try {
            await api('/api/applications', {method: 'POST', data: {inviteCode: preview.inviteCode}});
            preview = null;
            $('#previewBox').prop('hidden', true);
            $('#inviteCode').val('');
            notify('申请已提交，请等待管理员审核。');
            await loadMine();
        } catch (error) {
            notify(error.responseJSON?.message || '提交失败，请稍后重试。', true);
        } finally {
            setBusy(false);
        }
    });

    $('#reloadMine').on('click', () => loadMine());

    (async () => {
        try {
            await desk.ensureUser('待入班');
            renderIdentity();
            if (!desk.current()) {
                $('#loginHint').prop('hidden', false);
                $('#joinArea').prop('hidden', true);
                return;
            }
            $('#loginHint').prop('hidden', true);
            $('#joinArea').prop('hidden', false);
            await loadMine();
        } catch (error) {
            notify(error.responseJSON?.message || '页面初始化失败，请刷新重试。', true);
        }
    })();
})();
