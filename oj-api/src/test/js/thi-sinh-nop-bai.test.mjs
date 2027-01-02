import assert from 'node:assert/strict';
import { test } from 'node:test';
import { HE_THONG, NOP, TRANG_DE, json, loi, matMang, mayCoDe, treo, troi } from './trinh-duyet-gia.mjs';

const CPP = 'int main() { return 0; }\n';
const LAM_MOI = 'POST /api/v1/auth/refresh';
const HET_HAN = loi(401, 'auth.token_het_han', 'Phiên đăng nhập đã hết hạn.');
const PHIEN_MOI = { accessToken: 't2', refreshToken: 'r2', userId: 7, handle: 'thi-sinh', role: 'USER' };

async function daGoMa(may, ma = CPP) {
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', ma);
    return trang;
}

test('NT-01 · nộp bài: gửi đúng đề, ngôn ngữ, nguyên văn mã kèm token, rồi sang trang bài nộp', async () => {
    const may = mayCoDe();
    const ma = '\n  int main() {}\t\n\n';
    const trang = await daGoMa(may, ma);
    await trang.bam('nop');
    const [gui] = may.daGui(NOP);
    assert.deepEqual(gui.body, { problemId: 11, languageCode: 'cpp20', source: ma });
    assert.equal(gui.headers.Authorization, 'Bearer t1');
    assert.equal(trang.den, '/submission.html?id=77');
});

test('NT-02 · ô mã trống hoặc chỉ có khoảng trắng: nhắc, không gửi', async () => {
    const may = mayCoDe();
    for (const ma of ['', ' \n\t ']) {
        const trang = await daGoMa(may, ma);
        await trang.bam('nop');
        assert.equal(trang.chu('thong-bao'), 'Chưa có mã nguồn nào để nộp.');
        assert.equal(trang.o('nop').disabled, false);
    }
    assert.equal(may.daGui(NOP).length, 0);
});

test('NT-03 · bấm nộp ba lần liền khi mạng chậm: chỉ gửi một bài, nút khoá suốt lúc gửi', async () => {
    const cham = treo();
    const may = mayCoDe().tra(NOP, cham.traLoi);
    const trang = await daGoMa(may);
    for (let i = 0; i < 3; i++) await trang.bam('nop');
    await troi(30_000);
    assert.equal(may.daGui(NOP).length, 1);
    assert.equal(trang.chu('thong-bao'), 'Đang gửi…');
    assert.equal(trang.o('nop').disabled, true);
    cham.xong(json({ submissionId: 80, status: 'QUEUED' }, 202));
    await troi(100);
    assert.equal(trang.den, '/submission.html?id=80');
});

test('NT-04 · chưa đăng nhập: sang trang đăng nhập kèm đường quay lại đúng đề, chưa gửi gì', async () => {
    const may = mayCoDe({ phien: null });
    const trang = await daGoMa(may);
    await trang.bam('nop');
    assert.equal(trang.den, `/login.html?tiep=${encodeURIComponent(TRANG_DE)}`);
    assert.equal(may.daGui(NOP).length, 0);
});

test('NT-05 · nộp quá nhanh: đếm ngược theo máy chủ, hết giờ nút tự mở và nộp lại được', async () => {
    const may = mayCoDe().tra(NOP,
        loi(429, 'submission.rate_limited', 'Bạn nộp quá nhanh.', { 'Retry-After': '7' }),
        json({ submissionId: 78, status: 'QUEUED' }, 202));
    const trang = await daGoMa(may);
    await trang.bam('nop');
    assert.equal(trang.chu('thong-bao'), 'Bạn nộp quá nhanh.');
    assert.equal(trang.chu('dem-nguoc'), 'Nộp lại được sau 7 giây.');
    await troi(6000);
    await trang.bam('nop');
    assert.equal(may.daGui(NOP).length, 1);
    await troi(2000);
    assert.equal(trang.o('nop').disabled, false);
    assert.equal(trang.chu('dem-nguoc'), '');
    await trang.bam('nop');
    assert.equal(trang.den, '/submission.html?id=78');
});

test('NT-06 · 429 không nói phải chờ bao lâu: đếm 10 giây', async () => {
    const may = mayCoDe().tra(NOP, loi(429, 'submission.rate_limited', 'Bạn nộp quá nhanh.'));
    const trang = await daGoMa(may);
    await trang.bam('nop');
    assert.equal(trang.chu('dem-nguoc'), 'Nộp lại được sau 10 giây.');
    await troi(9000);
    assert.equal(trang.o('nop').disabled, true);
    await troi(2000);
    assert.equal(trang.o('nop').disabled, false);
});

test('NT-07 · bị từ chối (bảo trì, mã quá dài, ngôn ngữ vừa tắt, quá nhiều bài chờ): hiện câu của máy chủ, cả ở cạnh nút, mã còn nguyên; nộp lại thì câu cũ biến mất', async () => {
    const cac = [
        [503, 'submission.maintenance', 'Hệ thống đang bảo trì.'],
        [400, 'submission.source_too_large', 'Mã nguồn dài 65537 byte, tối đa 65536 byte.'],
        [400, 'submission.language_not_available', 'Ngôn ngữ này hiện không chấm.'],
        [404, 'problem.not_found', 'Không tìm thấy đề bài này.'],
        [429, 'submission.qua_nhieu_bai_cho', 'Bài này chưa được nhận.'],
    ];
    for (const [ma, code, cau] of cac) {
        const may = mayCoDe().tra(NOP, loi(ma, code, cau), json({ submissionId: 82, status: 'QUEUED' }, 202));
        const trang = await daGoMa(may);
        await trang.bam('nop');
        assert.equal(trang.chu('thong-bao'), cau);
        assert.equal(trang.chu('dem-nguoc'), cau);
        assert.equal(trang.o('nop').disabled, false);
        assert.equal(trang.o('ma-nguon').value, CPP);
        assert.equal(trang.den, null);
        await trang.bam('nop');
        assert.equal(trang.chu('dem-nguoc'), '');
        assert.equal(trang.den, '/submission.html?id=82');
    }
});

const CHUA_RO = 'Mất kết nối khi gửi, bài có thể đã được nhận. Xem "Bài nộp của tôi" trước khi nộp lại.';

test('NT-08, NT-23 · rớt mạng lúc nộp: không khẳng định bài chưa tới, nhắc xem lại trước; mã còn nguyên, nộp lại được', async () => {
    const may = mayCoDe().tra(NOP, matMang, json({ submissionId: 79, status: 'QUEUED' }, 202));
    const trang = await daGoMa(may);
    await trang.bam('nop');
    assert.equal(trang.chu('thong-bao'), CHUA_RO);
    assert.equal(trang.o('ma-nguon').value, CPP);
    await trang.bam('nop');
    assert.equal(trang.den, '/submission.html?id=79');
});

test('NT-09, NT-23 · cổng mạng trả trang HTML lỗi 502: cũng không rõ bài đã tới chưa, trang không vỡ', async () => {
    const may = mayCoDe().tra(NOP, new Response('<html>502</html>', { status: 502, headers: { 'content-type': 'text/html' } }));
    const trang = await daGoMa(may);
    await trang.bam('nop');
    assert.equal(trang.chu('thong-bao'), CHUA_RO);
    assert.equal(trang.o('nop').disabled, false);
});

test('NT-24 · máy chủ hỏng đúng lúc nộp (lỗi 500): hiện câu của máy chủ, nhắc xem lại trước khi nộp lại, mã còn nguyên', async () => {
    const may = mayCoDe().tra(NOP, loi(500, 'internal.error', 'Có lỗi phía hệ thống. Nếu cần báo lỗi, gửi kèm mã sự cố 5bb1.'));
    const trang = await daGoMa(may);
    await trang.bam('nop');
    assert.equal(trang.chu('thong-bao'), 'Có lỗi phía hệ thống. Nếu cần báo lỗi, gửi kèm mã sự cố 5bb1. '
        + 'Bài có thể chưa được nhận. Xem "Bài nộp của tôi" trước khi nộp lại.');
    assert.equal(trang.o('ma-nguon').value, CPP);
    assert.equal(trang.o('nop').disabled, false);
});

test('NT-26 · mã dài hơn 64 KB: trang nói ngay và không gửi; đúng 64 KB thì vẫn gửi', async () => {
    const may = mayCoDe();
    const quaDai = await daGoMa(may, '// ă\n'.repeat(11_000));   // 66 000 byte UTF-8, nhưng chỉ 55 000 ký tự
    await quaDai.bam('nop');
    assert.equal(quaDai.chu('thong-bao'), 'Mã nguồn lớn hơn 64KB.');
    assert.equal(quaDai.o('nop').disabled, false);
    assert.equal(may.daGui(NOP).length, 0);
    await (await daGoMa(may, 'a'.repeat(65_536))).bam('nop');
    assert.equal(may.daGui(NOP).length, 1);
});

test('NT-10 · phiên hết hạn đúng lúc bấm nộp: tự làm mới rồi gửi lại nguyên bài, thí sinh không thấy gì', async () => {
    const may = mayCoDe().tra(NOP, HET_HAN, json({ submissionId: 81, status: 'QUEUED' }, 202))
        .tra(LAM_MOI, PHIEN_MOI);
    const trang = await daGoMa(may);
    await trang.bam('nop');
    const gui = may.daGui(NOP);
    assert.deepEqual(gui.map((g) => g.headers.Authorization), ['Bearer t1', 'Bearer t2']);
    assert.deepEqual(gui[1].body, gui[0].body);
    assert.equal(may.daGui(LAM_MOI).length, 1);
    assert.equal(trang.den, '/submission.html?id=81');
});

test('NT-11 · refresh token cũng hết hạn: báo hết phiên, bấm lại thì sang đăng nhập, nháp còn', async () => {
    const may = mayCoDe().tra(NOP, HET_HAN).tra(LAM_MOI, loi(401, 'identity.phien_khong_hop_le', 'Phiên không hợp lệ.'));
    const trang = await daGoMa(may);
    await troi(800);
    await trang.bam('nop');
    assert.equal(trang.chu('thong-bao'), 'Phiên đăng nhập đã hết hạn.');
    assert.equal(may.phien(), null);
    await trang.bam('nop');
    assert.match(trang.den, /^\/login\.html\?tiep=/);
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), CPP);
});

test('NT-12 · tab khác vừa đăng xuất: bấm nộp thì mời đăng nhập, không gửi bài vô danh', async () => {
    const may = mayCoDe();
    const trang = await daGoMa(may);
    may.kho.delete('oj.phien');
    await trang.bam('nop');
    assert.match(trang.den, /^\/login\.html\?tiep=/);
    assert.equal(may.daGui(NOP).length, 0);
});

test('NT-13 · mở đề lúc bảo trì: nút nộp khoá và có lời giải thích', async () => {
    const trang = await mayCoDe().tra('GET /api/v1/status', { ...HE_THONG, dangNhanBai: false }).mo(TRANG_DE);
    assert.equal(trang.o('nop').disabled, true);
    assert.match(trang.chu('dem-nguoc'), /đang bảo trì, tạm ngừng nhận bài nộp/);
});

test('GD-16 · hết bảo trì, kể cả khi máy chủ có lúc không trả lời: trang đang mở tự mở nút nộp rồi thôi hỏi', async () => {
    const TRANG_THAI = 'GET /api/v1/status';
    const baoTri = json({ ...HE_THONG, dangNhanBai: false });
    const may = mayCoDe().tra(TRANG_THAI, baoTri, baoTri, matMang, loi(502, 'x', 'x'), HE_THONG);
    const trang = await daGoMa(may);
    for (let i = 0; i < 3; i++) {
        await troi(10_000);
        assert.equal(trang.o('nop').disabled, true);
        assert.match(trang.chu('dem-nguoc'), /đang bảo trì/);
    }
    await troi(10_000);
    assert.equal(trang.chu('dem-nguoc'), 'Hệ thống đã nhận bài trở lại.');
    await troi(60_000);
    assert.equal(may.daGui(TRANG_THAI).length, 5);
    await trang.bam('nop');
    assert.equal(may.daGui(NOP)[0].body.source, CPP);
    assert.equal((await mayCoDe().mo(TRANG_DE)).chu('dem-nguoc'), '', 'không bảo trì thì không nói gì');
});

test('NT-14 · không hỏi được trạng thái hệ thống: vẫn nộp được', async () => {
    for (const hong of [matMang, loi(500, 'server.error', 'Lỗi.')]) {
        const trang = await daGoMa(mayCoDe().tra('GET /api/v1/status', hong));
        await trang.bam('nop');
        assert.equal(trang.den, '/submission.html?id=77');
    }
});

test('NT-15 · chọn Python rồi nộp: gửi đúng ngôn ngữ và đúng nháp Python', async () => {
    const may = mayCoDe();
    may.kho.set('oj.nhap.A-PLUS-B.py311', 'print(sum(map(int, input().split())))');
    const trang = await may.mo(TRANG_DE);
    await trang.chon('ngon-ngu', 'cpp20');   // có nháp Python nên trang mở sẵn Python
    await trang.go('ma-nguon', CPP);
    await troi(800);
    await trang.chon('ngon-ngu', 'py311');
    await trang.bam('nop');
    assert.deepEqual(may.daGui(NOP)[0].body,
        { problemId: 11, languageCode: 'py311', source: 'print(sum(map(int, input().split())))' });
});

test('NT-16 · nộp xong mở lại đề: mã vừa nộp còn nguyên để sửa tiếp', async () => {
    const may = mayCoDe();
    const trang = await daGoMa(may);
    await troi(800);
    await trang.bam('nop');
    const sau = await may.mo(TRANG_DE);
    assert.equal(sau.o('ma-nguon').value, CPP);
    assert.equal(sau.o('nop').disabled, false);
});

test('NT-17 · mã chứa dấu nháy, xuống dòng, thẻ HTML, emoji, chữ có dấu: tới máy chủ nguyên văn', async () => {
    const may = mayCoDe();
    const ma = 'cout << "\\"</script>\\n" << \'\\\\\'; // Tiếng Việt 😅 \u2028 \u0007\n';
    const trang = await daGoMa(may, ma);
    await trang.bam('nop');
    assert.equal(may.daGui(NOP)[0].body.source, ma);
});
