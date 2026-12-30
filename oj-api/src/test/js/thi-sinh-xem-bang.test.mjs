// Xem bảng xếp hạng suốt giờ thi: phiên hết hạn, đăng xuất ở tab khác, hết suất luồng, máy chủ khởi động lại.
// Bảng vẽ ra sao thì scripts/kiem-bang-xep-hang.mjs đã thử.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, PHIEN, lang, loi, luongGia, trinhDuyet, troi } from './trinh-duyet-gia.mjs';

const KY_THI = 'GET /api/v1/contests/thi-thu';
const BANG = 'GET /api/v1/contests/5/standings';
const LUONG = `${BANG}/stream`;
const TOI = 'GET /api/v1/me';
const LAM_MOI = 'POST /api/v1/auth/refresh';
const DANG_THI = { ...MAU.kyThi, trangThai: 'DANG_CHAY', daDangKy: true };
const QUA_HAN = loi(401, 'auth.token_het_han', 'Hết hạn.');

const bang = (tongDiem) => ({ ...MAU.bang, top: [{ ...MAU.bang.top[0], tongDiem }] });
const guiBang = (l, diem) => l.guiTho(`event:standings\ndata:${JSON.stringify(bang(diem))}\n\n`);
const diem = (trang) => trang.dong('bang-xep-hang')[0][3];

async function dangXem(may = trinhDuyet(), kyThi = DANG_THI) {
    const l = luongGia();
    const trang = await may.tra(KY_THI, kyThi).tra(BANG, bang(100)).tra(LUONG, l.traLoi).tra(TOI, MAU.hoSo)
        .mo('/contest.html?slug=thi-thu');
    return { may, l, trang };
}

test('XB-01 · phiên hết hạn giữa lúc xem bảng: luồng đóng thì trang tự làm mới phiên rồi mở lại bằng token mới', async () => {
    const { may, l, trang } = await dangXem();
    guiBang(l, 100);
    await lang();
    may.tra(TOI, QUA_HAN, MAU.hoSo).tra(LAM_MOI, { ...PHIEN, accessToken: 't2' });
    l.dong();
    await troi(2500);
    guiBang(l, 200);
    await lang();
    assert.deepEqual(may.daGui(LUONG).map((y) => y.headers.Authorization), ['Bearer t1', 'Bearer t2']);
    assert.equal(diem(trang), '200');
    assert.equal(trang.chu('nguon-bang'), 'Cập nhật trực tiếp.');
    assert.equal(trang.chu('thong-bao'), '');
});

test('XB-02 · đăng xuất ở tab khác: bảng chạy tiếp bằng cách hỏi lại mỗi 10 giây, có ghi vì sao', async () => {
    const { may, l, trang } = await dangXem();
    guiBang(l, 100);
    await lang();
    may.kho.delete('oj.phien');
    l.dong();
    await troi(2500);
    assert.equal(trang.chu('nguon-bang'), 'Cập nhật mỗi 10 giây (bạn chưa đăng nhập).');
    may.tra(BANG, bang(300));
    await troi(10_000);
    assert.equal(diem(trang), '300');
    assert.equal(l.soLanMo, 1);
});

test('XB-03 · mở quá nhiều tab nên hết suất luồng: bảng vẫn mới sau mỗi 10 giây, không báo lỗi; có suất thì tự lên trực tiếp', async () => {
    const may = trinhDuyet();
    const l = luongGia();
    const het = loi(429, 'sse.qua_nhieu_luong', 'Bạn đang mở quá nhiều luồng.');
    const trang = await may.tra(KY_THI, DANG_THI).tra(BANG, bang(100), bang(200), bang(300)).tra(LUONG, het, het, l.traLoi)
        .tra(TOI, MAU.hoSo).mo('/contest.html?slug=thi-thu');
    for (const mong of ['200', '300']) {
        assert.equal(trang.chu('nguon-bang'), 'Cập nhật mỗi 10 giây (chưa mở được luồng trực tiếp).');
        await troi(10_000);
        assert.equal(diem(trang), mong);
        assert.equal(trang.chu('thong-bao'), '');
    }
    guiBang(l, 400);
    await lang();
    assert.deepEqual([diem(trang), trang.chu('nguon-bang')], ['400', 'Cập nhật trực tiếp.']);
});

test('XB-04 · máy chủ khởi động lại giữa giờ: bảng cũ còn trên màn hình, không báo lỗi đỏ, rồi tự chạy tiếp', async () => {
    const { may, l, trang } = await dangXem();
    guiBang(l, 100);
    await lang();
    const bao502 = loi(502, 'x', 'x');
    may.tra(LUONG, bao502, bao502, l.traLoi).tra(TOI, bao502).tra(BANG, bao502, bang(100));
    l.dong();
    await troi(15_000);
    assert.equal(diem(trang), '100');
    assert.equal(trang.chu('thong-bao'), '');
    await troi(15_000);
    guiBang(l, 200);
    await lang();
    assert.equal(diem(trang), '200');
    assert.equal(l.soLanMo, 2);
});

test('XB-05 · hết giờ thi trong lúc đang xem: trang ghi "Đã kết thúc", bảng vẫn trực tiếp và vẫn chỉ một luồng', async () => {
    const { may, l, trang } = await dangXem(undefined, { ...DANG_THI, bayGio: MAU.kyThi.endsAt });
    may.tra(KY_THI, { ...DANG_THI, trangThai: 'DA_KET_THUC', bayGio: MAU.kyThi.endsAt });
    await troi(5000);
    assert.match(trang.chu('tom-tat'), /Đã kết thúc/);
    guiBang(l, 500);
    await lang();
    assert.equal(diem(trang), '500');
    assert.equal(l.soLanMo, 1);
});
