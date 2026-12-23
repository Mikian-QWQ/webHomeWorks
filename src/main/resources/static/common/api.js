(() => {
    const csrf = document.querySelector('meta[name="_csrf"]');
    const header = document.querySelector('meta[name="_csrf_header"]')?.content || 'X-CSRF-TOKEN';
    let version, fetching, generation = 0;

    function clear() {
        if (csrf) csrf.content = '';
        version = undefined;
        fetching = null;
        generation++;
    }

    function remember(payload, xhr) {
        if (csrf) csrf.content = payload.data.token ?? payload.data.csrf;
        version = xhr.getResponseHeader('X-Session-Version');
    }

    function token() {
        if (!fetching) {
            const pending = window.api('/api/auth/csrf');
            fetching = pending;
            pending.always(() => { if (fetching === pending) fetching = null; });
        }
        return fetching;
    }

    window.api = function (path, {method = 'GET', data} = {}) {
        const url = new URL(path, location.href);
        if (url.origin !== location.origin) throw new Error('仅允许请求本站接口');
        const route = url.pathname;
        method = method.toUpperCase();
        const read = ['GET', 'HEAD'].includes(method);
        const multipart = data instanceof FormData;
        const deferred = $.Deferred();
        const epoch = generation;
        let active;
        const request = deferred.promise({
            abort() {
                if (active) active.abort();
                else reject({status: 0}, 'abort');
                return this;
            },
            getResponseHeader: name => active?.getResponseHeader(name)
        });

        function reject(xhr, status, error) {
            if (!xhr.responseJSON?.message) {
                xhr.responseJSON = {
                    code: status === 'timeout' ? 'TIMEOUT' : 'REQUEST_FAILED',
                    message: status === 'timeout' ? '请求超时，请稍后重试。' : '请求未完成，请检查网络后重试。'
                };
            }
            Object.assign(request, {status: xhr.status, responseJSON: xhr.responseJSON});
            deferred.reject(xhr, status, error);
        }

        function send(retried = false) {
            if (deferred.state() !== 'pending') return;
            const before = version;
            const value = csrf?.content;
            active = $.ajax({
                url: url.href, method, dataType: 'json',
                timeout: route.startsWith('/api/auth/github/') || /^\/api\/auth\/email\/(unbind\/)?code$/.test(route)
                    ? 18000 : 8000,
                headers: !read && value ? {[header]: value} : {},
                contentType: read || multipart ? false : 'application/json; charset=UTF-8',
                processData: !multipart,
                data: read || multipart ? data : JSON.stringify(data)
            }).done((payload, status, xhr) => {
                if (epoch === generation && (route === '/api/classes/context' || route === '/api/auth/csrf'))
                    remember(payload, xhr);
                if (/^\/api\/auth\/(login|logout|register-and-login|github\/(bind|register))$/.test(route)
                    || payload?.data?.status === 'LOGGED_IN' || route.startsWith('/api/demo/identity/')) clear();
                Object.assign(request, {status: xhr.status, responseJSON: payload});
                deferred.resolve(payload, status, xhr);
            }).fail((xhr, status, error) => {
                if (!read && !retried && before && epoch === generation && xhr.status === 403
                    && xhr.getResponseHeader('X-CSRF-Invalid') === 'true') {
                    token().done(() => {
                        if (before === version && epoch === generation) send(true);
                        else {
                            clear();
                            reject({status: 401, responseJSON: {code: 'SESSION_CHANGED',
                                message: '账号已变化，请重新加载页面。'}});
                        }
                    }).fail(reject);
                } else reject(xhr, status, error);
            });
        }

        if (read || csrf?.content) send();
        else token().done(() => send()).fail(reject);
        return request;
    };
})();
