import assert from 'node:assert/strict';
import { test } from 'node:test';
import { baiNop, json, lang, loi, luongGia, matMang, treo, trinhDuyet, troi } from './trinh-duyet-gia.mjs';

const TRANG = '/submission.html?id=77';
const CHI_TIET = 'GET /api/v1/submissions/77';
const LUONG = 'GET /api/v1/submissions/77/stream';
const LAM_MOI = 'POST /api/v1/auth/refresh';
const SAI = baiNop({ status: 'DONE', verdict: 'WA', score: 0, maxScore: 100, timeMs: 10, memoryKb: 1024, failedTestOrdinal: 3 });

const suKien = (status, o = {}) => ({
    submissionId: 77, attempt: 1, status, verdict: null, testsDone: null, totalTests: null, at: '2026-12-24T08:00:01Z', ...o,
});

async function dangCho({ sauDo = [SAI], ...o } = {}) {
    const l = luongGia();
    const may = trinhDuyet().tra(CHI_TIET, baiNop(o), ...sauDo).tra(LUONG, l.traLoi);
    return { may, l, trang: await may.mo(TRANG) };
}

async function khongCoLuong(...traLoi) {
    const may = trinhDuyet().tra(CHI_TIET, ...traLoi).tra(LUONG, loi(503, 'server.busy', 'Bận.'));
    return { may, trang: await may.mo(TRANG) };
}

test('CD-01 · vừa nộp xong: ghi "Đang chờ chấm" và mở đúng một luồng kèm token', async () => {
    const { may, l, trang } = await dangCho();
    assert.equal(trang.chu('trang-thai'), 'Đang chờ chấm');
    assert.equal(trang.chu('tien-do'), 'Chưa có kết quả. Trang tự cập nhật khi chấm xong.');
    assert.equal(trang.chu('tieu-de'), 'Bài nộp #77');
    assert.deepEqual(trang.dong('chi-tiet'), [['Trạng thái', 'Đang chờ chấm'], ['Lần chấm', '1']]);
    assert.equal(l.soLanMo, 1);
    assert.equal(may.daGui(LUONG)[0].headers.Authorization, 'Bearer t1');
});

test('CD-02 · tiến độ: hiện số test đã chạy; đề không công bố thì không hiện con số nào', async () => {
    const { l, trang } = await dangCho();
    l.gui(suKien('JUDGING', { testsDone: 20, totalTests: 50 }));
    await lang();
    assert.equal(trang.chu('trang-thai'), 'Đang chấm');
    assert.equal(trang.chu('tien-do'), 'Đã chạy 20/50 test.');
    l.gui(suKien('JUDGING'));
    await lang();
    assert.doesNotMatch(trang.chu('tien-do'), /\d/);
});

test('CD-03 · chấm xong: hiện verdict, tải chi tiết đúng một lần, đóng luồng, không hỏi thêm', async () => {
    const { may, l, trang } = await dangCho();
    l.gui(suKien('DONE', { verdict: 'WA' }));
    await troi(60_000);
    assert.equal(trang.chu('trang-thai'), 'Đã chấm xong');
    assert.equal(trang.chu('verdict'), 'WA');
    assert.equal(trang.chu('tien-do'), '');
    assert.deepEqual(trang.dong('chi-tiet').at(-2), ['Sai từ test', '3']);
    assert.equal(may.daGui(CHI_TIET).length, 2);
    assert.equal(l.dangMo, false);
});

test('CD-04 · mở lại một bài đã chấm xong: không mở luồng, không hỏi định kỳ', async () => {
    const may = trinhDuyet().tra(CHI_TIET, SAI);
    const trang = await may.mo(TRANG);
    await troi(60_000);
    assert.equal(trang.chu('verdict'), 'WA');
    assert.equal(may.daGoi.length, 1);
});

test('CD-05 · không mở được luồng: hỏi lại mỗi 3 giây tới khi có kết quả rồi thôi', async () => {
    const { may, trang } = await khongCoLuong(baiNop(), baiNop({ status: 'JUDGING' }), SAI);
    await troi(3000);
    assert.equal(trang.chu('trang-thai'), 'Đang chấm');
    await troi(3000);
    assert.equal(trang.chu('verdict'), 'WA');
    await troi(60_000);
    assert.equal(may.daGui(CHI_TIET).length, 3);
});

test('CD-06 · luồng đứt giữa chừng (Cloudflare cắt): kết quả vẫn tới', async () => {
    const { l, trang } = await dangCho();
    l.gui(suKien('JUDGING', { testsDone: 1, totalTests: 5 }));
    l.dong();
    await lang();
    await troi(3000);
    assert.equal(trang.chu('trang-thai'), 'Đã chấm xong');
    assert.equal(trang.chu('verdict'), 'WA');
});

test('CD-07 · dữ liệu tới từng byte một: ghép đúng sự kiện', async () => {
    const { l, trang } = await dangCho();
    const goi = new TextEncoder().encode(`event:submission\ndata:${JSON.stringify(suKien('JUDGING', { testsDone: 7, totalTests: 9 }))}\n\n`);
    for (const b of goi) l.guiTho(new Uint8Array([b]));
    await lang(goi.length + 40);
    assert.equal(trang.chu('tien-do'), 'Đã chạy 7/9 test.');
});

test('CD-08 · nhịp giữ kết nối và gói hỏng: màn hình giữ nguyên, luồng vẫn sống', async () => {
    const { l, trang } = await dangCho();
    l.gui(suKien('JUDGING', { testsDone: 2, totalTests: 9 }));
    l.guiTho(':ping\n\n');
    l.guiTho('event:submission\ndata:hỏng{\n\n');
    await lang();
    assert.equal(trang.chu('tien-do'), 'Đã chạy 2/9 test.');
    l.gui(suKien('JUDGING', { testsDone: 3, totalTests: 9 }));
    await lang();
    assert.equal(trang.chu('tien-do'), 'Đã chạy 3/9 test.');
});

test('CD-09 · nhiều sự kiện dồn trong một gói: dừng ở trạng thái cuối', async () => {
    const { l, trang } = await dangCho();
    l.guiTho([suKien('JUDGING', { testsDone: 1, totalTests: 2 }), suKien('DONE', { verdict: 'WA' })]
        .map((s) => `event:submission\ndata:${JSON.stringify(s)}\n\n`).join(''));
    await lang();
    assert.equal(trang.chu('trang-thai'), 'Đã chấm xong');
    assert.equal(trang.chu('tien-do'), '');
});

test('CD-10 · máy chủ chập chờn khi đang hỏi lại: vẫn hỏi tiếp và thấy kết quả', async () => {
    const { trang } = await khongCoLuong(baiNop(), matMang, loi(502, 'x', 'x'), loi(429, 'api.rate_limited', 'x'), SAI);
    await troi(12_000);
    assert.equal(trang.chu('verdict'), 'WA');
});

test('CD-11 · phiên hết hạn khi đang chờ: tự làm mới, kết quả vẫn tới', async () => {
    const { may, trang } = await khongCoLuong(baiNop(), loi(401, 'auth.token_het_han', 'Hết hạn.'), SAI);
    may.tra(LAM_MOI, { accessToken: 't2', refreshToken: 'r2', userId: 7, handle: 'thi-sinh', role: 'USER' });
    await troi(3000);
    assert.equal(trang.chu('verdict'), 'WA');
    assert.equal(may.daGui(CHI_TIET).at(-1).headers.Authorization, 'Bearer t2');
});

test('CD-12 · rời trang: đóng luồng, ngừng hỏi; bấm Back quay lại thì trang tự tải lại', async () => {
    const { may, l, trang } = await dangCho();
    await trang.roi();
    assert.equal(l.dangMo, false);
    await troi(60_000);
    assert.equal(may.daGui(CHI_TIET).length, 1);
    await trang.quayLai();
    assert.equal(trang.soLanTaiLai, 1);
});

test('CD-13 · máy chấm chết, bài quay lại hàng đợi: ghi "Đang chờ chấm", bỏ con số tiến độ cũ', async () => {
    const { l, trang } = await dangCho();
    l.gui(suKien('JUDGING', { testsDone: 40, totalTests: 50 }));
    l.gui(suKien('QUEUED', { attempt: 2 }));
    await lang();
    assert.equal(trang.chu('trang-thai'), 'Đang chờ chấm');
    assert.equal(trang.chu('tien-do'), 'Chưa có kết quả. Trang tự cập nhật khi chấm xong.');
});

test('CD-14 · chờ rất lâu (10 phút, không máy chấm nào): trang vẫn chờ, không báo lỗi, không dồn yêu cầu', async () => {
    const { may, trang } = await khongCoLuong(baiNop());
    await troi(600_000);
    assert.equal(trang.chu('trang-thai'), 'Đang chờ chấm');
    assert.equal(trang.chu('thong-bao'), '');
    assert.equal(may.daGui(CHI_TIET).length, 201);
});

test('CD-22 · tin "chấm xong" không tới mà luồng vẫn mở: trang tự hỏi lại, có kết quả thì đóng luồng và thôi hỏi', async () => {
    const { may, l, trang } = await dangCho({ sauDo: [matMang, SAI] });
    for (let i = 0; i < 10; i++) {
        await troi(15_000);
        if (l.dangMo) l.guiTho(':ping\n\n');
    }
    assert.equal(trang.chu('trang-thai'), 'Đã chấm xong');
    assert.equal(trang.chu('verdict'), 'WA');
    assert.equal(l.dangMo, false);
    assert.equal(may.daGui(CHI_TIET).length, 3);
});

test('CD-22 · hỏi lại giữa lúc đang chấm: không xoá số test đã chạy; bài quay lại hàng đợi mà mất tin thì vẫn thấy', async () => {
    const { l, trang } = await dangCho({ sauDo: [baiNop({ status: 'JUDGING' }), baiNop({ attempt: 2 }), SAI] });
    l.gui(suKien('JUDGING', { testsDone: 20, totalTests: 50 }));
    await troi(30_000);
    assert.equal(trang.chu('tien-do'), 'Đã chạy 20/50 test.');
    await troi(30_000);
    assert.equal(trang.chu('trang-thai'), 'Đang chờ chấm');
    assert.equal(trang.chu('tien-do'), 'Chưa có kết quả. Trang tự cập nhật khi chấm xong.');
});

test('CD-22 · câu trả lời hỏi từ trước về sau tin "chấm xong": kết quả vẫn còn trên màn hình', async () => {
    const cu = treo();
    const { l, trang } = await dangCho({ sauDo: [cu.traLoi, SAI] });
    await troi(30_000);
    l.gui(suKien('DONE', { verdict: 'WA' }));
    await lang();
    cu.xong(json(baiNop({ status: 'JUDGING' })));
    await lang();
    assert.equal(trang.chu('trang-thai'), 'Đã chấm xong');
    assert.equal(trang.chu('verdict'), 'WA');
    assert.deepEqual(trang.dong('chi-tiet')[1], ['Kết quả', 'WA']);
});

test('CD-23 · đang chờ mà bài bị ban tổ chức ẩn, hoặc hết phiên: nói ra, bỏ câu "tự cập nhật", đóng luồng và thôi hỏi', async () => {
    for (const [tuChoi, cau, conChiTiet] of [
        [loi(404, 'submission.not_found', 'Không tìm thấy bài nộp này.'), 'Không tìm thấy bài nộp này.', false],
        [loi(401, 'auth.chua_dang_nhap', 'x'), 'Bạn không còn đăng nhập. Đăng nhập lại để xem kết quả', true],
    ]) {
        for (const mo of [() => dangCho({ sauDo: [tuChoi] }), () => khongCoLuong(baiNop(), tuChoi)]) {
            const { may, l, trang } = await mo();
            await troi(120_000);
            assert.equal(trang.chu('thong-bao'), cau);
            assert.equal(trang.chu('tien-do'), '');
            assert.equal(trang.dong('chi-tiet').length > 0, conChiTiet);
            assert.equal(may.daGui(CHI_TIET).length, 2);
            assert.ok(!l?.dangMo);
        }
    }
});
