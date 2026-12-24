import assert from 'node:assert/strict';
import { test } from 'node:test';
import { banCuaSo, dangNhap, id, json, luuNhap, moTrang, nut } from './trang-gia.mjs';

console.warn = () => {};   // không có CodeMirror ở đây nên trang dùng textarea thường
const o = id('ma-nguon');
id('ngon-ngu').value = 'cpp20';
luuNhap('X1', 'cpp20', 'gõ lúc chưa đăng nhập');
dangNhap('USER', 1);

await moTrang('problem.js', '/problem.html?code=X1', (url) => (url.endsWith('/languages')
    ? json([{ code: 'cpp20' }])
    : json({ problemId: 5, code: 'X1', title: 'X', statementHtml: '', dangNhanBai: true })));

// Mỗi lượt là một bản nhap.js mới, như lúc trình duyệt tải lại trang.
let luot = 0;
async function moVoi(userId) {
    dangNhap('USER', userId);
    return import(`../../main/resources/static/js/nhap.js?luot=${++luot}`);
}

test('nháp gõ lúc chưa đăng nhập: người đăng nhập đầu tiên nhận, người sau không thấy', async () => {
    assert.equal(o.value, 'gõ lúc chưa đăng nhập');
    assert.equal((await moVoi(2)).doc('X1', 'cpp20'), '');
});

test('★ hai người dùng chung máy: mỗi người chỉ thấy nháp của mình', async () => {
    (await moVoi(2)).luu('X1', 'cpp20', 'mã của người 2');
    assert.equal((await moVoi(1)).doc('X1', 'cpp20'), 'gõ lúc chưa đăng nhập');
    assert.equal((await moVoi(2)).doc('X1', 'cpp20'), 'mã của người 2');
});

// Trình duyệt hiện lại trang này từ bộ nhớ. Trả về: trang có tự tải lại không.
function bamBack() {
    let taiLai = false;
    location.reload = () => { taiLai = true; };
    banCuaSo('pageshow', { persisted: true });
    return taiLai;
}

test('★ bấm Back về trang đang mở dở: cùng người thì giữ nguyên, đổi người thì xoá trắng và tải lại', () => {
    const thanTrang = document.body.children;
    dangNhap('USER', 1);
    assert.equal(bamBack(), false);
    assert.equal(document.body.children, thanTrang);
    dangNhap('USER', 2);
    assert.equal(bamBack(), true);
    assert.equal(document.body.children.length, 0);
    document.body.children = thanTrang;
});

test('★ gõ xong đăng xuất ngay: nháp của người đó mất hẳn, nháp của người khác còn', async () => {
    dangNhap('USER', 1);
    o.value = 'dòng vừa gõ';
    await o.ban('input');
    await nut('Đăng xuất').ban('click');
    banCuaSo('pagehide');
    assert.equal(location.href, '/');
    assert.equal((await moVoi(1)).doc('X1', 'cpp20'), '');
    assert.equal((await moVoi(2)).doc('X1', 'cpp20'), 'mã của người 2');
    dangNhap('USER', 1);
    assert.equal(bamBack(), true, 'chính người đó vào lại cũng không dùng tiếp trang đã thôi lưu nháp');
});
