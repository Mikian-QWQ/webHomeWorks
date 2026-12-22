// 班级模块在本地演示时提供四个测试身份；正式环境由登录模块写入 session.userId。
// 所有 C 模块页面先调用 desk.loadContext()，把 CSRF 令牌写入 meta 后再发写请求。
(() => {
    let context = null;

    async function loadContext() {
        const response = await api('/api/classes/context');
        context = response.data;
        const meta = document.querySelector('meta[name="_csrf"]');
        if (meta && context.csrf) meta.setAttribute('content', context.csrf);
        return context;
    }

    async function switchTo(id) {
        await api('/api/demo/identity/' + id, {method: 'POST'});
        return loadContext();
    }

    async function ensureUser(preferredName) {
        let current = await loadContext();
        if (current.user) return current;
        const samples = current.samples || [];
        if (!samples.length) return current;
        const pick = (preferredName && samples.find(item => item.displayName.includes(preferredName))) || samples[0];
        await switchTo(pick.id);
        return context;
    }

    function identitySelect(selector, onChange) {
        const select = $(selector);
        const holder = select.closest('label');
        if (!context || !context.samples || !context.samples.length) {
            select.prop('hidden', true);
            holder.prop('hidden', true);
            return;
        }
        select.empty().prop('hidden', false);
        holder.prop('hidden', false);
        for (const item of context.samples) select.append(new Option(item.displayName, item.id));
        if (context.user) select.val(context.user.id);
        select.on('change', async function () {
            select.prop('disabled', true);
            try {
                await switchTo(this.value);
            } catch (error) {
                // 切换失败时保留原身份，页面重新读取上下文后恢复控件状态。
                await loadContext();
            } finally {
                select.prop('disabled', false);
                if (onChange) await onChange(context);
            }
        });
    }

    window.desk = {
        loadContext,
        switchTo,
        ensureUser,
        identitySelect,
        current: () => context && context.user ? context.user : null,
        samples: () => context && context.samples ? context.samples : [],
        context: () => context
    };
})();
