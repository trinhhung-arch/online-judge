import assert from 'node:assert/strict';
import { test } from 'node:test';
import { json, lang, moTrang, phanTu, troi } from './trang-gia.mjs';

let traLoi = [];
let soLanHoi = 0;
const { theoDoi } = await moTrang('tien-do-job.js', '/quan-tri.html', () => { soLanHoi += 1; return traLoi.shift()(); });

const viec = (status) => () => json({ id: 7, status, doneItems: 1, totalItems: 3 });
const chuTrong = (el) => [el.textContent, ...(el.children ?? []).map(chuTrong)].join(' ');

async function theoDoiQua(...cacTraLoi) {
    traLoi = cacTraLoi;
    soLanHoi = 0;
    const vao = phanTu();
    const baoXong = [];
    const tay = theoDoi(7, { vao, khiXong: (job) => baoXong.push(job.status) });
    await lang();
    return { vao, baoXong, tay };
}

test('★ một lượt hỏi hỏng vì mất mạng, 429 hay 502 → báo đang thử lại, rồi theo dõi tiếp tới khi xong', async () => {
    for (const hong of [
        () => { throw new TypeError('Failed to fetch'); },
        () => json({ code: 'api.qua_nhieu', message: 'Quá nhiều yêu cầu' }, 429),
        () => new Response('<html>502</html>', { status: 502, headers: { 'content-type': 'text/html' } }),
    ]) {
        const { vao, baoXong } = await theoDoiQua(viec('RUNNING'), hong, hong, viec('DONE'));
        await troi(5000);
        assert.match(chuTrong(vao), /đang thử lại/);
        assert.deepEqual(baoXong, []);
        await troi(5000);
        await troi(5000);
        assert.match(chuTrong(vao), /Việc #7 · Xong/);
        assert.doesNotMatch(chuTrong(vao), /thử lại/);
        assert.deepEqual(baoXong, ['DONE']);
        await troi(60_000);
        assert.equal(soLanHoi, 4, 'xong rồi thì thôi hỏi');
    }
});

test('máy chủ từ chối hẳn (401, 403, 404) → nói đúng lý do và thôi hỏi', async () => {
    for (const ma of [401, 403, 404]) {
        const { vao, baoXong } = await theoDoiQua(() => json({ code: 'x', message: 'Không xem được việc này' }, ma));
        assert.match(chuTrong(vao), /Không xem được việc này/);
        await troi(60_000);
        assert.equal(soLanHoi, 1);
        assert.deepEqual(baoXong, []);
    }
});

test('rời trang trong lúc đang thử lại → thôi hỏi', async () => {
    const { tay } = await theoDoiQua(() => { throw new TypeError('Failed to fetch'); });
    tay.dung();
    await troi(60_000);
    assert.equal(soLanHoi, 1);
});
