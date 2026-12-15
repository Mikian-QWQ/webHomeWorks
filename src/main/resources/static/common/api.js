// B 在登录模块中提供 CSRF 令牌，所有模块共用此请求入口。
window.api = function (path, {method = 'GET', data} = {}) {
    const url = new URL(path, location.href);
    if (url.origin !== location.origin) throw new Error('仅允许请求本站接口');
    method = method.toUpperCase();
    const read = ['GET', 'HEAD'].includes(method);
    const token = document.querySelector('meta[name="_csrf"]')?.content;
    const header = document.querySelector('meta[name="_csrf_header"]')?.content || 'X-CSRF-TOKEN';
    return $.ajax({
        url: url.href, method, dataType: 'json', timeout: 8000,
        headers: !read && token ? {[header]: token} : {},
        contentType: read ? false : 'application/json; charset=UTF-8',
        data: read ? data : JSON.stringify(data)
    });
};
