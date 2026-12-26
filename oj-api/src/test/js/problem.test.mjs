import assert from 'node:assert/strict';
import { test } from 'node:test';
import { banCuaSo, id, json, luuNhap, moTrang, nhapDaLuu, troi } from './trang-gia.mjs';

console.warn = () => {};   // không có CodeMirror ở đây nên trang dùng textarea thường
const o = id('ma-nguon');
const ngonNgu = id('ngon-ngu');
ngonNgu.value = 'cpp20';
luuNhap('X1', 'py311', 'nháp Python cũ');

await moTrang('problem.js', '/problem.html?code=X1', (url) => (url.endsWith('/languages')
    ? json([{ code: 'cpp20' }, { code: 'py311' }])
    : json({ problemId: 5, code: 'X1', title: 'X', statementHtml: '', dangNhanBai: true })));

async function go(ma) { o.value = ma; await o.ban('input'); }
async function doiSang(ma) { ngonNgu.value = ma; await ngonNgu.ban('change'); }

test('★ đổi ngôn ngữ ngay sau khi gõ: mỗi nháp nằm đúng ngôn ngữ của nó', async () => {
    await doiSang('cpp20');
    await go('mã C++ vừa gõ');
    await doiSang('py311');
    await troi(1000);
    assert.equal(o.value, 'nháp Python cũ');
    assert.equal(nhapDaLuu('X1', 'cpp20'), 'mã C++ vừa gõ');
    assert.equal(nhapDaLuu('X1', 'py311'), 'nháp Python cũ');
});

test('★ đổi ngôn ngữ mà chưa gõ gì: không ghi đè nháp mới hơn của tab khác', async () => {
    await doiSang('cpp20');
    await troi(1000);
    luuNhap('X1', 'cpp20', 'bản mới từ tab khác');
    await doiSang('py311');
    await troi(1000);
    assert.equal(nhapDaLuu('X1', 'cpp20'), 'bản mới từ tab khác');
});

test('rời trang ngay sau khi gõ: nháp vẫn được lưu', async () => {
    await go('dòng cuối');
    banCuaSo('pagehide');
    assert.equal(nhapDaLuu('X1', 'py311'), 'dòng cuối');
});
