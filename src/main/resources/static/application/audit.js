(() => {
    const statusText = {PENDING: '待审核', APPROVED: '已通过', REJECTED: '未通过'};
    let adminClasses = [];
    let currentClassId = null;
    let status = 'PENDING';
    let page = 1;
    const size = 10;
    let total = 0;
    let busy = false;
    let pending = null;

    const formatTime = value => value ? new Date(value).toLocaleString('zh-CN', {hour12: false}) : '—';

    function notify(message, error = false) {
        $('#notice').toggleClass('ui-alert-error', error).text(message || '').prop('hidden', !message);
    }

    function setBusy(value) {
        busy = value;
        $('#reload, #viewMessages, #statusFilter, #classSelect, .action-btn').prop('disabled', value);
    }

    function showLogin() {
        $('#loginHint').prop('hidden', false);
        $('#noAdmin').prop('hidden', true);
        $('#auditArea').prop('hidden', true);
    }

    async function startForUser() {
        $('#account').text(desk.current() ? desk.current().displayName : '');
        $('#auditArea').prop('hidden', true);
        $('#noAdmin').prop('hidden', true);
        $('#loginHint').prop('hidden', true);
        if (!desk.current()) {
            showLogin();
            return;
        }
        try {
            const {data} = await api('/api/classes');
            adminClasses = data.filter(item => item.role === 'ADMIN');
        } catch (error) {
            adminClasses = [];
            notify(error.responseJSON?.message || '班级列表加载失败，请刷新重试。', true);
            return;
        }
        if (!adminClasses.length) {
            $('#noAdmin').prop('hidden', false);
            return;
        }
        const select = $('#classSelect').empty();
        for (const item of adminClasses) select.append(new Option(item.name, item.id));
        if (!adminClasses.some(item => item.id === currentClassId)) currentClassId = adminClasses[0].id;
        select.val(currentClassId);
        $('#auditArea').prop('hidden', false);
        page = 1;
        await loadApplications();
    }

    function renderIdentity() {
        desk.identitySelect('#identity', async () => {
            $('#decisionDialog')[0].close();
            pending = null;
            notify('');
            currentClassId = null;
            await startForUser();
        });
    }

    async function loadApplications() {
        if (!currentClassId) return;
        setBusy(true);
        const body = $('#applications').empty()
            .append($('<tr>').append($('<td colspan="7" class="ui-empty">').text('正在加载…')));
        try {
            const query = new URLSearchParams({classId: currentClassId, page: page, size: size});
            if (status) query.set('status', status);
            const {data} = await api('/api/applications?' + query.toString());
            total = data.total;
            renderRows(data.items || []);
            renderPager(data);
        } catch (error) {
            body.empty().append($('<tr>').append($('<td colspan="7" class="ui-empty">')
                .text(error.responseJSON?.message || '申请加载失败，请刷新重试。')));
            $('#pagerInfo').text('');
            $('#prevPage, #nextPage').prop('disabled', true);
        } finally {
            setBusy(false);
        }
    }

    function renderRows(items) {
        const body = $('#applications').empty();
        if (!items.length) {
            body.append($('<tr>').append($('<td colspan="7" class="ui-empty">').text('没有符合条件的申请。')));
            return;
        }
        for (const item of items) {
            const row = $('<tr>');
            $('<td>').text(item.applicantName).appendTo(row);
            $('<td>').text(item.studentNo || '未登记').appendTo(row);
            $('<td>').append($('<span>').addClass('badge-status status-' + item.status)
                .text(statusText[item.status] || item.status)).appendTo(row);
            $('<td>').text(formatTime(item.createdAt)).appendTo(row);
            $('<td>').text(formatTime(item.reviewedAt)).appendTo(row);
            $('<td style="white-space:normal;min-width:140px;max-width:280px">')
                .text(item.reason || '—').appendTo(row);
            const cell = $('<td>').appendTo(row);
            if (item.status === 'PENDING') {
                const actions = $('<div class="action-buttons">').appendTo(cell);
                $('<button type="button" class="ui-button ui-primary action-btn">').text('通过')
                    .on('click', () => openDecision(item, 'APPROVED')).appendTo(actions);
                $('<button type="button" class="ui-button app-reject action-btn">').text('拒绝')
                    .on('click', () => openDecision(item, 'REJECTED')).appendTo(actions);
            } else {
                cell.text('—');
            }
            body.append(row);
        }
    }

    function renderPager(data) {
        const pages = Math.max(1, Math.ceil(data.total / data.size));
        $('#pagerInfo').text('第 ' + data.page + ' / ' + pages + ' 页，共 ' + data.total + ' 条');
        $('#prevPage').prop('disabled', data.page <= 1);
        $('#nextPage').prop('disabled', data.page >= pages);
    }

    function openDecision(item, decision) {
        pending = {item, decision};
        const approved = decision === 'APPROVED';
        $('#dialogTitle').text(approved ? '通过入班申请' : '拒绝入班申请');
        $('#dialogQuestion').text('申请人：' + item.applicantName + '，申请加入「' + item.className + '」。');
        $('#reasonLabel').text(approved ? '审核备注（选填）' : '拒绝原因（必填）');
        $('#reason').val('').attr('placeholder', approved ? '可填写审核备注' : '请说明拒绝原因，便于申请人理解');
        $('#dialogError').text('');
        $('#confirmDecision').removeClass('ui-primary ui-danger')
            .addClass(approved ? 'ui-primary' : 'ui-danger')
            .text(approved ? '确认通过' : '确认拒绝');
        $('#decisionDialog')[0].showModal();
        $('#reason').trigger('focus');
    }

    $('#classSelect').on('change', function () {
        currentClassId = Number(this.value);
        page = 1;
        notify('');
        loadApplications();
    });
    $('#statusFilter').on('change', function () {
        status = this.value;
        page = 1;
        notify('');
        loadApplications();
    });
    $('#reload').on('click', () => {
        notify('');
        loadApplications();
    });
    $('#viewMessages').on('click', () => {
        location.href = '/message/messages.html?classId=' + currentClassId;
    });
    $('#prevPage').on('click', () => {
        if (page > 1) {
            page -= 1;
            loadApplications();
        }
    });
    $('#nextPage').on('click', () => {
        if (page * size < total) {
            page += 1;
            loadApplications();
        }
    });
    $('#cancelDecision').on('click', () => $('#decisionDialog')[0].close());
    $('#decisionDialog').on('close', () => {
        if (!busy) pending = null;
    });
    $('#confirmDecision').on('click', async () => {
        if (busy || !pending) return;
        const reason = $('#reason').val().trim();
        if (pending.decision === 'REJECTED' && !reason) {
            $('#dialogError').text('拒绝申请时必须填写原因。');
            $('#reason').trigger('focus');
            return;
        }
        setBusy(true);
        $('#dialogError').text('');
        try {
            const decision = pending.decision;
            await api('/api/applications/' + pending.item.id, {
                method: 'PATCH',
                data: {decision: decision, reason: reason}
            });
            pending = null;
            $('#decisionDialog')[0].close();
            notify(decision === 'APPROVED'
                ? '已通过申请，成员已加入班级，并创建了审核结果推送。'
                : '已拒绝申请，并记录了拒绝原因。');
            await loadApplications();
        } catch (error) {
            const message = error.responseJSON?.message || '审核失败，请稍后重试。';
            if (error.status === 409 || error.status === 404) {
                $('#decisionDialog')[0].close();
                pending = null;
                notify(message, true);
                await loadApplications();
            } else {
                $('#dialogError').text(message);
            }
        } finally {
            setBusy(false);
        }
    });

    (async () => {
        try {
            await desk.ensureUser('管理员');
            renderIdentity();
            await startForUser();
        } catch (error) {
            notify(error.responseJSON?.message || '页面初始化失败，请刷新重试。', true);
        }
    })();
})();
