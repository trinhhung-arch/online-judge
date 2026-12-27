import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dangNhap, id, json, moTrang, phanTu } from './trang-gia.mjs';

// Ô nhập thật luôn đổi giá trị gán vào thành chuỗi.
function oNhap() {
    let giaTri = '';
    return Object.defineProperty(phanTu(), 'value', { get: () => giaTri, set: (v) => { giaTri = String(v); } });
}

dangNhap('SETTER');
const form = id('form-de');
for (const o of ['code', 'statementMd', 'timeLimitMs', 'memoryLimitKb', 'checkerType', 'checkerEpsilon',
    'allowPublicSolutions', 'feedbackLevel', 'label', 'points']) form[o] = oNhap();
form.elements = { title: oNhap() };

const DE = {
    problemId: 7, code: 'X7', title: 'Đề số 7', statementMd: '    thụt đầu dòng\n\n', statementHtml: '<p>x</p>',
    timeLimitMs: 5000, memoryLimitKb: 65536, checkerType: 'float', checkerEpsilon: 1e-9,
    scoringMode: 'ALL_OR_NOTHING', feedbackLevel: 'NONE', allowPublicSolutions: true, status: 'PUBLISHED',
};
const daGui = [];
await moTrang('ra-de.js', '/ra-de.html?id=7', async (url, { method = 'GET', body } = {}) => {
    if (method !== 'PUT') return json(DE);
    daGui.push([new URL(url, 'http://oj.test').pathname, JSON.parse(body)]);
    return new Response(null, { status: 204 });
});

test('★ WD-01 · mở đề rồi bấm lưu mà không sửa gì → gửi lại đủ giới hạn, checker, epsilon, mức phản hồi đang có', async () => {
    await form.ban('submit');

    const { problemId, statementHtml, scoringMode, status, ...cacTruong } = DE;
    assert.deepEqual(daGui, [['/api/v1/problems/7', { ...cacTruong, checkerEpsilon: '1e-9' }]]);
    assert.match(id('thong-bao').textContent, /^Đã lưu/);
});

test('★ WD-02 · xoá trắng ô giới hạn rồi lưu → gửi 0 để máy chủ từ chối, không bỏ trống để nhận giá trị mặc định', async () => {
    daGui.length = 0;
    form.timeLimitMs.value = '';
    form.memoryLimitKb.value = '';

    await form.ban('submit');

    assert.equal(daGui[0][1].timeLimitMs, 0);
    assert.equal(daGui[0][1].memoryLimitKb, 0);
});
