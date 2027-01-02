import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';
import { id, json, moTrang, troi } from './trang-gia.mjs';

const PHUT = 60_000;
const LECH = 10 * PHUT;   // đồng hồ máy thí sinh chậm 10 phút so với máy chủ
let luot = 0;
let moDe;       // giờ mở đề, theo giờ máy chủ
let luotTai;    // số lần trang hỏi kỳ thi
let truocKhiTra;

// `contest.js?luot=n`: mỗi lượt là một trang vừa mở.
async function moKyThi(conBaoLau) {
    luotTai = 0;
    truocKhiTra = async () => {};
    await moTrang(`contest.js?luot=${++luot}`, '/contest.html?slug=k1', async (url) => {
        if (!url.endsWith('/contests/k1')) return json({ top: [], format: 'ICPC', dongBang: false });
        luotTai++;
        await truocKhiTra();
        const bayGio = Date.now() + LECH;
        moDe ??= bayGio + conBaoLau;
        const daMo = bayGio >= moDe;
        return json({
            id: 1, title: 'Kỳ thi', format: 'ICPC', bayGio: new Date(bayGio).toISOString(),
            startsAt: new Date(moDe).toISOString(), endsAt: new Date(moDe + 60 * PHUT).toISOString(),
            trangThai: !daMo ? 'SAP_DIEN_RA' : bayGio < moDe + 60 * PHUT ? 'DANG_CHAY' : 'DA_KET_THUC',
            cacDe: daMo ? [{ label: 'A', code: 'X1', points: 100 }] : [],
        });
    });
}
const soDe = () => id('bang-de').children.length;
// Từng nhịp một: gộp thành một lần tua thì mọi nhịp đều thấy cùng một giờ.
async function qua(ms) { for (let t = 0; t < ms; t += 5000) await troi(5000); }
beforeEach(() => { moDe = undefined; });

test('★ để trang mở qua giờ bắt đầu: đề tự hiện, tính theo giờ máy chủ', async () => {
    await moKyThi(PHUT);
    await qua(55_000);
    assert.deepEqual([luotTai, soDe()], [1, 0]);
    await troi(5000);
    assert.deepEqual([luotTai, soDe()], [2, 1]);
    await qua(10 * PHUT);
    assert.equal(luotTai, 2, 'đề đã hiện thì thôi không hỏi nữa');
});

test('★ VP-21 · để trang mở qua giờ kết thúc: tự ghi "Đã kết thúc" theo giờ máy chủ, rồi thôi hỏi', async () => {
    const tomTat = () => id('tom-tat').children[0].textContent;
    await moKyThi(-59 * PHUT);
    await qua(55_000);
    assert.equal(luotTai, 1);
    assert.match(tomTat(), /· Đang diễn ra ·/);
    await troi(5000);
    assert.match(tomTat(), /· Đã kết thúc ·/);
    await qua(10 * PHUT);
    assert.equal(luotTai, 2);
});

test('★ rớt mạng đúng lúc mở đề: tự thử lại tới khi được', async () => {
    await moKyThi(PHUT);
    truocKhiTra = async () => { throw new TypeError('mất mạng'); };
    await qua(PHUT);
    await troi(5000);
    assert.deepEqual([luotTai, soDe()], [3, 0]);
    truocKhiTra = async () => {};
    await troi(5000);
    assert.deepEqual([luotTai, soDe()], [4, 1]);
});

test('máy chủ trả lời chậm lúc mở đề: không hỏi dồn', async () => {
    await moKyThi(PHUT);
    let traLoi;
    truocKhiTra = () => new Promise((xong) => { traLoi = xong; });
    await qua(PHUT);
    await qua(25_000);
    assert.equal(luotTai, 2);
    traLoi();
    await troi(0);
    assert.equal(soDe(), 1);
});
