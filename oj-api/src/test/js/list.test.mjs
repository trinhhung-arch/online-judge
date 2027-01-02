import assert from 'node:assert/strict';
import { test } from 'node:test';
import { id, json, lang, moTrang, phanTu } from './trang-gia.mjs';

const loc = id('loc');
loc.tag = phanTu();
loc.daGiai = phanTu();
const daGoi = [];
let matMang = false;
await moTrang('list.js', '/', (url) => {
    daGoi.push(url);
    if (matMang) throw new TypeError('Failed to fetch');
    const trang = Number(new URL(url, 'http://oj.test').searchParams.get('cursor') ?? 0);
    return json({ items: [{ code: `D${trang}` }], nextCursor: String(trang + 1) });
});
const cacMa = () => id('bang').children.map((tr) => tr.children[0].children[0].textContent);

test('★ bấm nhanh "Xem thêm" hai lần: không trang nào hiện hai lần', async () => {
    id('them').ban('click');
    id('them').ban('click');
    await lang();
    assert.deepEqual(cacMa(), ['D0', 'D1']);
});

test('bấm nhanh "Lọc" hai lần: chỉ một trang đầu', async () => {
    loc.ban('submit');
    loc.ban('submit');
    await lang();
    assert.deepEqual(cacMa(), ['D0']);
});

test('★ TQ-18 · đổi ô lọc mà chưa bấm "Lọc": "Tải thêm" vẫn nối tiếp danh sách đang hiện, bấm "Lọc" mới đổi', async () => {
    loc.tag.value = 'quy-hoach-dong';
    id('them').ban('click');
    await lang();
    assert.equal(daGoi.at(-1), '/api/v1/problems?cursor=1');
    loc.ban('submit');
    await lang();
    assert.equal(daGoi.at(-1), '/api/v1/problems?tag=quy-hoach-dong');
    id('them').ban('click');
    await lang();
    assert.equal(daGoi.at(-1), '/api/v1/problems?tag=quy-hoach-dong&cursor=1');
});

test('"Lọc" gặp lúc mất mạng rồi bấm "Tải thêm": hỏi lại trang đầu của bộ lọc ấy', async () => {
    matMang = true;
    loc.tag.value = 'do-thi';
    loc.ban('submit');
    await lang();
    matMang = false;
    id('them').ban('click');
    await lang();
    assert.equal(daGoi.at(-1), '/api/v1/problems?tag=do-thi');
    assert.deepEqual(cacMa(), ['D0']);
});
