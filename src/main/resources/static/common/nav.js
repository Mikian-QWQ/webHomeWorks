// Shared account controls for pages that use the application navigation.
(() => {
    function sync(context) {
        const user = context?.user;
        const account = $('#account').empty();
        if (user) {
            if (window.ui?.avatar) account.append(ui.avatar(user));
            account.append(document.createTextNode(user.displayName || ''));
        }
        $('#profile,#logout').prop('hidden', !user);
    }

    function bindLogout() {
        $('#logout').off('click.sharedNav').on('click.sharedNav', async function () {
            if (this.disabled) return;
            this.disabled = true;
            try {
                await api('/api/auth/logout', {method: 'POST'});
                location.replace('/');
            } catch (error) {
                this.disabled = false;
                $('#notice,#feedback,#reason').first()
                    .text(error.responseJSON?.message || '退出登录失败，请重试。')
                    .addClass('ui-alert-error').prop('hidden', false);
            }
        });
    }

    window.nav = {sync, bindLogout};
})();
