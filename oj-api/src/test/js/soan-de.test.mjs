import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dangNhap, id, json, lang, moTrang, phanTu, phienDaLuu } from './trang-gia.mjs';

dangNhap('SETTER');
const form = id('form-de');
for (const o of ['code', 'statementMd', 'timeLimitMs', 'memoryLimitKb', 'checkerType', 'checkerEpsilon',
    'allowPublicSolutions', 'feedbackLevel', 'label', 'points']) form[o] = phanTu();
form.elements = { title: phanTu() };

let hetHan = false;
let choXuatBan = null;
const moiNhatTruoc = [6, 5, 4, 3, 2, 1].map((n) => ({ level: 'INFO', message: `câu ${n}` }));
await moTrang('ra-de.js', '/ra-de.html?id=7', async (url, { headers = {}, method }) => {
    if (url.endsWith('/publish')) await choXuatBan;
    if (url.endsWith('/auth/refresh')) return json({ accessToken: 'moi', refreshToken: 'r2' });
    if (hetHan && headers.Authorization !== 'Bearer moi') return json({ code: 'auth.token_het_han' }, 401);
    if (method === 'POST' && url.endsWith('/testdata')) return json({ jobId: 5 }, 202);
    if (url.endsWith('/jobs/5')) return json({ id: 5, status: 'DONE', suKien: moiNhatTruoc });
    return json({ code: 'X7', title: 'X', status: 'DRAFT' });
});

test('★ xuất bản rồi gỡ xuống: trạng thái và nút đổi theo ngay', async () => {
    assert.match(id('trang-thai-de').textContent, /^Bản nháp/);
    await id('xuat-ban').ban('click');
    assert.match(id('trang-thai-de').textContent, /^Đã xuất bản/);
    assert.deepEqual([id('xuat-ban').hidden, id('go-xuong').hidden], [true, false]);
    await id('go-xuong').ban('click');
    assert.match(id('trang-thai-de').textContent, /^Đã gỡ xuống/);
    assert.deepEqual([id('xuat-ban').hidden, id('go-xuong').hidden], [false, true]);
});

test('mở đề khác trong lúc đang xuất bản: đề ấy vẫn hiện đúng trạng thái của nó', async () => {
    let xong;
    choXuatBan = new Promise((r) => { xong = r; });
    const dangXuatBan = id('xuat-ban').ban('click');
    await id('form-mo').ban('submit', { target: { problemId: { value: '8' } } });
    await lang();
    xong();
    await dangXuatBan;
    assert.match(id('trang-thai-de').textContent, /^Bản nháp/);
});

test('★ tải bộ test khi phiên vừa hết hạn: tự làm mới rồi tải', async () => {
    hetHan = true;
    await id('tai-ve').ban('click');
    assert.equal(phienDaLuu().accessToken, 'moi');
    assert.match(id('thong-bao').textContent, /^Đang tải/);
});

test('★ BT-05 · việc nạp ghi hơn năm câu: trang hiện năm câu mới nhất, cũ trước mới sau', async () => {
    id('tep').files = ['goi.zip'];
    await id('form-testdata').ban('submit');
    await lang();
    const cacDong = id('tien-do').children[0].children.at(-1).children.map((li) => li.textContent);
    assert.deepEqual(cacDong, [2, 3, 4, 5, 6].map((n) => `INFO · câu ${n}`));
});
