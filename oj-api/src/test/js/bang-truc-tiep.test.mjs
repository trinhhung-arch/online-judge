// Bảng xếp hạng trên trang kỳ thi thật: hỏi định kỳ, luồng trực tiếp, và lúc chuyển qua lại giữa hai đường.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, PHIEN, lang, loi, luongGia, matMang, trinhDuyet, troi } from './trinh-duyet-gia.mjs';

const TRANG = '/contest.html?slug=thi-thu';
const BANG = 'GET /api/v1/contests/5/standings';
const LUONG = 'GET /api/v1/contests/5/standings/stream';
const TOI = 'GET /api/v1/me';
const LAM_MOI = 'POST /api/v1/auth/refresh';
const TRUC_TIEP = 'Cập nhật trực tiếp.';
const DONG_BANG_LUC = '2026-12-23T08:17:09Z';
const HET_HAN = loi(401, 'auth.token_het_han', 'Phiên đăng nhập đã hết hạn.');

const dong = (hang, userId, o = {}) => ({
    hang, userId, handle: `h${userId}`, displayName: `Tên ${userId}`, tongDiem: 1, penaltyGiay: 600, soBaiDat: 1, soBaiChoSauFreeze: 0, ...o,
});
const bang = (o = {}) => ({ contestId: 5, format: 'ICPC', dongBang: false, dongBangLuc: null, top: [], cuaToi: null, hangCuaToi: null, quanhToi: [], ...o });
const mayThi = (tuyChon, ...cacBang) => trinhDuyet(tuyChon)
    .tra('GET /api/v1/contests/thi-thu', { ...MAU.kyThi, trangThai: 'DANG_CHAY', cacDe: [] })
    .tra(BANG, ...cacBang).tra(TOI, {});

async function guiBang(luong, b) {
    luong.guiTho(`event:submission\ndata:${JSON.stringify(b)}\n\n`);
    await lang();
}

test('UI-26 · khách xem bảng đóng băng rồi ADMIN công bố: lượt hỏi kế tiếp hiện bảng đầy đủ, dải đóng băng biến mất', async () => {
    const trang = await mayThi({ phien: null }, bang({ dongBang: true, dongBangLuc: DONG_BANG_LUC, top: [dong(1, 1, { soBaiChoSauFreeze: 2 })] }),
        bang({ top: [dong(1, 1, { tongDiem: 3, soBaiDat: 3 })] })).mo(TRANG);
    await troi(9_900);
    assert.equal(trang.o('bang-dong-bang').hidden, false);
    assert.match(trang.chu('bang-dong-bang'), /ĐÓNG BĂNG lúc .*:17:09/, 'UI-36: dừng từ lúc nào');
    assert.equal(trang.dong('bang-xep-hang')[0].at(-1), '2');

    await troi(200);
    assert.equal(trang.o('bang-dong-bang').hidden, true);
    assert.deepEqual(trang.dong('bang-xep-hang')[0].slice(2), ['3', '3', '10 phút', '—']);
});

test('UI-35 · ADMIN xem bảng lúc đóng băng: trang nhắc đây là kết quả thật mà người khác chưa thấy; công bố xong thì thôi nhắc', async () => {
    const luong = luongGia();
    const trang = await mayThi({}, bang({ dongBangLuc: DONG_BANG_LUC })).tra(LUONG, luong.traLoi).mo(TRANG);
    assert.match(trang.chu('bang-dong-bang'), /với mọi người từ lúc .*:17:09.*kết quả THẬT/);
    assert.equal(trang.o('bang-dong-bang').hidden, false);

    await guiBang(luong, bang());
    assert.equal(trang.o('bang-dong-bang').hidden, true);
});

test('UI-27 · mở quá nhiều thẻ nên bị từ chối luồng: ghi rõ và hỏi lại mỗi 10 giây; có chỗ thì tự chuyển sang trực tiếp', async () => {
    const luong = luongGia();
    const tuChoi = loi(429, 'sse.qua_nhieu_luong', 'Bạn đang mở quá nhiều luồng.');
    const may = mayThi({}, bang()).tra(LUONG, tuChoi, tuChoi, luong.traLoi);
    const trang = await may.mo(TRANG);
    assert.equal(trang.chu('nguon-bang'), 'Cập nhật mỗi 10 giây (chưa mở được luồng trực tiếp).');
    await troi(20_200);
    assert.deepEqual([may.daGui(BANG).length, may.daGui(LUONG).length], [3, 3]);

    await guiBang(luong, bang({ top: [dong(1, 1)] }));
    assert.equal(trang.chu('nguon-bang'), TRUC_TIEP);
    await troi(60_000);
    assert.equal(may.daGui(BANG).length, 3, 'đã có luồng thì thôi hỏi');
});

test('UI-28 · phiên hết hạn trong lúc xem: luồng đóng thì trang làm mới phiên rồi mở lại bằng token mới', async () => {
    const luong = luongGia();
    const may = mayThi({}, bang()).tra(LUONG, luong.traLoi)
        .tra(TOI, {}, ({ headers }) => (headers.Authorization === 'Bearer t2' ? {} : HET_HAN.clone()))
        .tra(LAM_MOI, { ...PHIEN, accessToken: 't2', refreshToken: 'r2' });
    const trang = await may.mo(TRANG);
    await guiBang(luong, bang());
    luong.dong();
    await troi(2_100);

    assert.deepEqual(may.daGui(LUONG).map((y) => y.headers.Authorization), [`Bearer ${PHIEN.accessToken}`, 'Bearer t2']);
    assert.equal(may.daGui(LAM_MOI).length, 1);
    assert.equal(trang.den, null);
});

test('UI-29 · phiên bị thu hồi trong lúc xem: bảng vẫn chạy tiếp như với khách, không hiện lỗi', async () => {
    const luong = luongGia();
    const may = mayThi({}, bang(), bang({ top: [dong(1, 1)] })).tra(LUONG, luong.traLoi).tra(TOI, {}, HET_HAN)
        .tra(LAM_MOI, loi(401, 'identity.phien_khong_hop_le', 'x'));
    const trang = await may.mo(TRANG);
    await guiBang(luong, bang());
    luong.dong();
    await troi(2_100);
    assert.equal(trang.chu('nguon-bang'), 'Cập nhật mỗi 10 giây (bạn chưa đăng nhập).');

    await troi(10_100);
    assert.equal(may.daGui(BANG).at(-1).headers.Authorization, undefined);
    assert.equal(trang.dong('bang-xep-hang')[0][1], 'Tên 1 @h1');
    assert.equal(trang.chu('thong-bao'), '');
});

test('UI-30 · năm phút không ai ghi điểm, luồng chỉ có nhịp giữ kết nối mỗi 15 giây: vẫn một luồng ấy, không nối lại, không hỏi thêm', async () => {
    const luong = luongGia();
    const may = mayThi({}, bang()).tra(LUONG, luong.traLoi);
    const trang = await may.mo(TRANG);
    await guiBang(luong, bang());
    await troi(300_000);
    assert.deepEqual([luong.soLanMo, may.daGui(BANG).length], [1, 1]);
    assert.equal(trang.chu('nguon-bang'), TRUC_TIEP);
});

test('UI-31 · máy chủ khởi động lại khoảng 40 giây giữa giờ thi: bảng cũ vẫn nằm trên màn hình, trang tự chạy tiếp mà không phải tải lại', async () => {
    const [truoc, sau] = [luongGia(), luongGia()];
    const may = mayThi({}, bang(), matMang, matMang, matMang, bang({ top: [dong(1, 1, { tongDiem: 2 })] }))
        .tra(LUONG, truoc.traLoi, matMang, matMang, matMang, matMang, sau.traLoi)
        .tra(TOI, {}, matMang, matMang, matMang, matMang, {});
    const trang = await may.mo(TRANG);
    await guiBang(truoc, bang({ top: [dong(1, 1)] }));
    truoc.dong();
    await troi(32_500);
    assert.equal(trang.dong('bang-xep-hang')[0][3], '1');
    assert.deepEqual([trang.chu('nguon-bang'), trang.chu('thong-bao')],
        ['Cập nhật mỗi 10 giây (chưa mở được luồng trực tiếp).', '']);

    await troi(20_000);
    assert.equal(trang.dong('bang-xep-hang')[0][3], '2');
    await guiBang(sau, bang({ top: [dong(1, 1, { tongDiem: 3 })] }));
    assert.equal(trang.dong('bang-xep-hang')[0][3], '3');
    assert.deepEqual([trang.chu('nguon-bang'), trang.chu('thong-bao')], [TRUC_TIEP, '']);
});
