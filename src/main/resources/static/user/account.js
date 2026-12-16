const form = document.querySelector('form');
const profile = document.querySelector('section');
const byId = id => document.getElementById(id);

function message(text, error = false) {
    byId('message').textContent = text;
    byId('message').classList.toggle('text-danger', error);
}

function renderForm() {
    const register = location.hash === '#register';
    form.hidden = false;
    profile.hidden = true;
    byId('title').textContent = register ? '创建账号' : '登录班级工作台';
    byId('nameBox').hidden = !register;
    byId('name').disabled = !register;
    byId('name').required = register;
    byId('password').value = '';
    byId('password').autocomplete = register ? 'new-password' : 'current-password';
    byId('submit').textContent = register ? '注册' : '登录';
    byId('switchMode').href = register ? '#login' : '#register';
    byId('switchMode').textContent = register ? '已有账号？去登录' : '还没有账号？去注册';
    message('');
}

function renderProfile(user) {
    form.hidden = true;
    profile.hidden = false;
    form.reset();
    byId('title').textContent = user.displayName;
    byId('detail').textContent = '账号 ' + user.account + ' · 用户编号 ' + user.id;
    message('已登录');
}

async function write(action, data) {
    const token = await api('/api/auth/csrf');
    document.querySelector('meta[name="_csrf"]').content = token.data.token;
    return api('/api/auth/' + action, {method: 'POST', data});
}

function failed(error) {
    message(error.responseJSON?.message || '请求失败，请稍后重试。', true);
}

form.addEventListener('submit', async event => {
    event.preventDefault();
    const register = location.hash === '#register';
    byId('submit').disabled = true;
    try {
        const result = await write(register ? 'register' : 'login', Object.fromEntries(new FormData(form)));
        history.replaceState(null, '', location.pathname);
        if (register) {
            renderForm();
            message('注册成功，请使用刚创建的账号登录。');
            byId('password').focus();
        } else renderProfile(result.data);
    } catch (error) { failed(error); }
    finally { byId('submit').disabled = false; }
});

byId('logout').onclick = async () => {
    try {
        await write('logout');
        renderForm();
        message('已退出登录。');
    } catch (error) { failed(error); }
};

window.addEventListener('hashchange', () => { if (!form.hidden) renderForm(); });
window.addEventListener('pageshow', async () => {
    try { renderProfile((await api('/api/auth/me')).data); }
    catch (error) {
        if (error.status === 401) renderForm();
        else failed(error);
    }
});
