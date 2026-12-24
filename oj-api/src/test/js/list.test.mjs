import assert from 'node:assert/strict';
import { test } from 'node:test';
import { id, json, lang, moTrang, phanTu } from './trang-gia.mjs';

const loc = id('loc');
loc.tag = phanTu();
loc.daGiai = phanTu();
await moTrang('list.js', '/', (url) => {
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
