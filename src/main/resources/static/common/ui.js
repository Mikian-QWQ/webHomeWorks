(() => {
    const rules = {
        account: [32, value => /^[a-zA-Z0-9_]{3,32}$/.test(value) ? '' : '账号须为 3–32 位英文字母、数字或下划线。'],
        displayName: [50, value => value && value.length <= 50 ? '' : '请填写 1–50 位显示名称。'],
        name: [80, value => value && value.length <= 80 ? '' : '请填写 1–80 位班级名称。'],
        description: [255, value => value.length <= 255 ? '' : '简介最多 255 位。'],
        password: [72, (value, size) => value.trim() && value.length >= 8 && size <= 72
            ? '' : '密码至少 8 位，最多 72 字节，不能全为空格。']
    };

    function check(field, errors, extra) {
        const password = field.type === 'password';
        const value = password ? field.value : field.value.trim();
        const length = password ? new TextEncoder().encode(value).length : value.length;
        const [max, validate] = extra[field.name] || rules[password ? 'password' : field.name];
        const message = errors && !field.disabled ? validate(value, length) : '';
        $('#' + field.id + 'Count').text(length + ' / ' + max + (password ? ' 字节' : ''));
        $('#' + field.id + 'Error').text(message);
        field.setAttribute('aria-invalid', String(Boolean(message)));
        return !message;
    }

    window.ui = {
        avatar({displayName, avatarUrl}) {
            const badge = $('<span class="ui-avatar" aria-hidden="true">')
                .attr('data-initial', Array.from(displayName?.trim() || '')[0] || '人');
            if (/^\/api\/avatars\/[0-9a-f-]{36}\.png$/.test(avatarUrl)) {
                $('<img alt="" loading="lazy">').on('error', function () { this.remove(); })
                    .attr('src', avatarUrl).appendTo(badge);
            }
            return badge;
        },
        fields(form, extra = {}) {
            const inputs = $(form).find('input,textarea').on('input blur', event => check(event.target, true, extra));
            return {
                reset() { inputs.each((_, field) => { check(field, false, extra); }); },
                valid(selector = 'input,textarea') {
                    const invalid = inputs.filter(selector).toArray().filter(field => !check(field, true, extra));
                    invalid[0]?.focus();
                    return !invalid.length;
                }
            };
        },
        busy(element, value) {
            $(element).prop('disabled', value).attr('aria-busy', String(value));
        },
        async copy(element) {
            try {
                await navigator.clipboard.writeText(element.textContent);
                return true;
            } catch {
                window.getSelection().selectAllChildren(element);
                return false;
            }
        }
    };
})();
