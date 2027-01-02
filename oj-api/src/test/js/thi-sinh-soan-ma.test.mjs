import assert from 'node:assert/strict';
import { test } from 'node:test';
import { DE, HE_THONG, NOP, TRANG_DE, json, lang, loi, matMang, mayCoDe, treo, troi } from './trinh-duyet-gia.mjs';

const CPP = '#include <bits/stdc++.h>\nint main() {\n\tint a, b;\n\tstd::cin >> a >> b;\n}\n';

const KHONG_MO_DUOC = 'Không mở được đề bài';

test('DD-01 · mở đề: tiêu đề, tên tab, giới hạn và nội dung đúng như máy chủ trả', async () => {
    const trang = await mayCoDe().mo(TRANG_DE);
    assert.equal(trang.chu('tieu-de'), 'A-PLUS-B · A cộng B');
    assert.equal(trang.document.title, 'A-PLUS-B · A cộng B');
    assert.equal(trang.chu('gioi-han'), 'Giới hạn: 1000 ms · 256 MB');
    assert.equal(trang.o('de-bai').innerHTML, DE.statementHtml);
    assert.equal(trang.chu('thong-bao'), '');
});

test('DD-02 · mã đề có ký tự lạ được mã hoá đúng khi hỏi máy chủ', async () => {
    const may = mayCoDe().tra('GET /api/v1/problems/A%2FB%20C%3F', { ...DE, code: 'A/B C?' });
    const trang = await may.mo(`/problem.html?code=${encodeURIComponent('A/B C?')}`);
    assert.equal(trang.chu('tieu-de'), 'A/B C? · A cộng B');
});

test('DD-03 · đường dẫn thiếu mã đề: báo rõ, không hỏi máy chủ', async () => {
    const may = mayCoDe();
    const trang = await may.mo('/problem.html');
    assert.equal(trang.chu('thong-bao'), 'Thiếu mã đề trên đường dẫn.');
    assert.equal(trang.chu('tieu-de'), KHONG_MO_DUOC);
    assert.equal(may.daGoi.length, 0);
});

test('DD-04 · đề đang khoá hoặc không có: hiện đúng câu của máy chủ', async () => {
    const may = mayCoDe().tra('GET /api/v1/problems/A-PLUS-B',
        loi(404, 'problem.not_found', 'Không tìm thấy đề bài này.'));
    const trang = await may.mo(TRANG_DE);
    assert.equal(trang.chu('thong-bao'), 'Không tìm thấy đề bài này.');
    assert.equal(trang.chu('tieu-de'), KHONG_MO_DUOC);
    assert.equal(trang.o('thong-bao').className, 'thong-bao loi');
});

test('DD-05 · tên đề chứa thẻ HTML hiện y như chữ', async () => {
    const may = mayCoDe().tra('GET /api/v1/problems/A-PLUS-B', { ...DE, title: '<img src=x onerror=1>' });
    const trang = await may.mo(TRANG_DE);
    assert.equal(trang.chu('tieu-de'), 'A-PLUS-B · <img src=x onerror=1>');
    assert.equal(trang.o('tieu-de').innerHTML, undefined);
});

test('DD-06 · công thức toán: vẽ một lần trong khung đề, công thức hỏng không làm hỏng trang', async () => {
    const lanVe = [];
    const trang = await mayCoDe().mo(TRANG_DE, { renderMathInElement: (...a) => lanVe.push(a) });
    assert.equal(lanVe.length, 1);
    assert.equal(lanVe[0][0], trang.o('de-bai'));
    assert.equal(lanVe[0][1].throwOnError, false);
    assert.deepEqual(lanVe[0][1].delimiters.map((d) => d.left), ['$$', '$']);
});

test('DD-07 · mất mạng lúc mở đề: báo không tải được', async () => {
    const trang = await mayCoDe().tra('GET /api/v1/problems/A-PLUS-B', matMang).mo(TRANG_DE);
    assert.equal(trang.chu('thong-bao'), 'Không tải được đề bài.');
    assert.equal(trang.chu('tieu-de'), KHONG_MO_DUOC);
});

test('DD-20 · đề hiện được, chỉ danh sách ngôn ngữ hỏng: đầu trang vẫn là tên đề', async () => {
    for (const cham of [false, true]) {
        const hen = treo();
        const may = mayCoDe().tra('GET /api/v1/languages', loi(500, 'server.error', 'Lỗi máy chủ.'));
        if (cham) may.tra('GET /api/v1/problems/A-PLUS-B', hen.traLoi);
        const trang = await may.mo(TRANG_DE);
        hen.xong(json(DE));
        await lang();
        assert.equal(trang.chu('thong-bao'), 'Lỗi máy chủ.');
        assert.equal(trang.chu('tieu-de'), 'A-PLUS-B · A cộng B');
    }
});

test('DD-08 · phiên vừa hết hạn lúc mở đề: tự làm mới, đề vẫn hiện', async () => {
    const may = mayCoDe()
        .tra('GET /api/v1/problems/A-PLUS-B', loi(401, 'auth.token_het_han', 'Phiên đã hết hạn.'), DE)
        .tra('POST /api/v1/auth/refresh', { accessToken: 't2', refreshToken: 'r2', userId: 7, handle: 'thi-sinh', role: 'USER' });
    const trang = await may.mo(TRANG_DE);
    assert.equal(trang.chu('tieu-de'), 'A-PLUS-B · A cộng B');
    assert.equal(may.phien().accessToken, 't2');
});

test('DD-21 · phiên mất hẳn lúc mở đề của kỳ thi: nói là hết phiên, không nói "không tìm thấy đề"', async () => {
    const may = mayCoDe()
        .tra('GET /api/v1/problems/A-PLUS-B', loi(401, 'auth.token_het_han', 'Phiên đã hết hạn.'),
            loi(404, 'problem.not_found', 'Không tìm thấy đề bài này.'))
        .tra('POST /api/v1/auth/refresh', loi(401, 'identity.phien_khong_hop_le', 'x'));
    const trang = await may.mo(TRANG_DE);
    assert.equal(trang.chu('thong-bao'), 'Phiên đã hết hạn.');
    assert.equal(trang.chu('tieu-de'), KHONG_MO_DUOC);
});

test('SM-01 · danh sách ngôn ngữ theo thứ tự của máy chủ, ngôn ngữ đầu được chọn sẵn', async () => {
    const trang = await mayCoDe().mo(TRANG_DE);
    assert.deepEqual(trang.o('ngon-ngu').children.map((c) => c.textContent),
        ['C++20 — g++ 12', 'Python 3 — CPython 3.11']);
    assert.equal(trang.o('ngon-ngu').value, 'cpp20');
});

test('SM-02 · chưa bật ngôn ngữ nào: báo rõ và khoá nút nộp, hết bảo trì cũng vẫn khoá', async () => {
    for (const trangThai of [[HE_THONG], [{ ...HE_THONG, dangNhanBai: false }, HE_THONG]]) {
        const trang = await mayCoDe().tra('GET /api/v1/languages', json([])).tra('GET /api/v1/status', ...trangThai).mo(TRANG_DE);
        await troi(10_000);
        assert.equal(trang.chu('thong-bao'), 'Hệ thống chưa bật ngôn ngữ chấm nào.');
        assert.equal(trang.o('nop').disabled, true);
    }
});

test('SM-03 · không dựng được trình soạn mã: ô chữ thường hiện ra, trình đọc màn hình thấy được', async () => {
    const trang = await mayCoDe().mo(TRANG_DE);
    assert.equal(trang.o('ma-nguon').hidden, false);
    assert.equal('aria-hidden' in trang.o('ma-nguon').thuoc, false);
});

test('SM-04 · ngừng gõ 0,8 giây thì nháp được lưu, chưa đủ thì chưa', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', CPP);
    await troi(700);
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), undefined);
    await troi(200);
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), CPP);
    assert.match(trang.chu('trang-thai-nhap'), /^Nháp đã lưu/);
});

test('SM-05 · gõ liên tục 10 giây: chỉ ghi một lần sau khi ngừng, ghi bản cuối', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    for (let i = 1; i <= 20; i++) {
        await trang.go('ma-nguon', 'x'.repeat(i));
        await troi(500);
    }
    assert.deepEqual(may.daGhi, []);
    await troi(800);
    assert.equal(may.daGhi.length, 1);
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), 'x'.repeat(20));
});

test('SM-06 · mở lại đề: nháp hiện nguyên văn, kể cả tab, dòng trống, chữ có dấu, emoji', async () => {
    const may = mayCoDe();
    const ma = '// Đề bài khó quá 😅\n\n\tint x;   \n\n';
    const truoc = await may.mo(TRANG_DE);
    await truoc.go('ma-nguon', ma);
    await troi(800);
    const sau = await may.mo(TRANG_DE);
    assert.equal(sau.o('ma-nguon').value, ma);
});

test('SM-07 · nháp tách riêng theo đề và theo ngôn ngữ, đổi qua đổi lại không lẫn', async () => {
    const may = mayCoDe().tra('GET /api/v1/problems/B', { ...DE, problemId: 12, code: 'B' });
    const a = await may.mo(TRANG_DE);
    await a.go('ma-nguon', 'mã C++');
    await troi(800);
    await a.chon('ngon-ngu', 'py311');
    assert.equal(a.o('ma-nguon').value, '');
    await a.go('ma-nguon', 'mã Python');
    await troi(800);
    await a.chon('ngon-ngu', 'cpp20');
    assert.equal(a.o('ma-nguon').value, 'mã C++');
    await a.chon('ngon-ngu', 'py311');
    assert.equal(a.o('ma-nguon').value, 'mã Python');
    const b = await may.mo('/problem.html?code=B');
    assert.equal(b.o('ma-nguon').value, '');
});

test('SM-08 · xoá trắng ô mã: nháp cũng mất, mở lại thấy trống', async () => {
    const may = mayCoDe();
    may.kho.set('oj.nhap.A-PLUS-B.cpp20', CPP);
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', '  \n ');
    await troi(800);
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), undefined);
    assert.equal((await may.mo(TRANG_DE)).o('ma-nguon').value, '');
});

test('SM-09 · kho của trình duyệt đầy: vẫn gõ và nộp được', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    may.khoHong = 'đầy';
    await trang.go('ma-nguon', CPP);
    await troi(800);
    await trang.bam('nop');
    assert.equal(may.daGui(NOP)[0].body.source, CPP);
    assert.equal(trang.den, '/submission.html?id=77');
});

test('SM-10 · trình duyệt chặn hẳn kho: trang vẫn mở được đề, bấm nộp thì mời đăng nhập', async () => {
    const may = mayCoDe();
    may.khoHong = 'chặn';
    const trang = await may.mo(TRANG_DE);
    assert.equal(trang.chu('tieu-de'), 'A-PLUS-B · A cộng B');
    await trang.go('ma-nguon', CPP);
    await trang.bam('nop');
    assert.match(trang.den, /^\/login\.html\?tiep=/);
});

test('SM-11 · mã dài 64 KB: nháp giữ đủ từng ký tự', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    const dai = 'int a;\n'.repeat(9362);
    await trang.go('ma-nguon', dai);
    await troi(800);
    assert.equal((await may.mo(TRANG_DE)).o('ma-nguon').value, dai);
});

test('SM-12 · hai tab cùng một đề: mở lại thấy bản gõ sau cùng', async () => {
    const may = mayCoDe();
    const tab1 = await may.mo(TRANG_DE);
    const tab2 = await may.mo(TRANG_DE);
    tab1.len();
    await tab1.go('ma-nguon', 'bản tab 1');
    await troi(800);
    tab2.len();
    await tab2.go('ma-nguon', 'bản tab 2');
    await troi(800);
    assert.equal((await may.mo(TRANG_DE)).o('ma-nguon').value, 'bản tab 2');
});

test('SM-13 · mở lại đề rồi chọn Python: nháp Python hiện ra', async () => {
    const may = mayCoDe();
    may.kho.set('oj.nhap.A-PLUS-B.py311', 'print(1)');
    const trang = await may.mo(TRANG_DE);
    await trang.chon('ngon-ngu', 'py311');
    assert.equal(trang.o('ma-nguon').value, 'print(1)');
});

test('SM-14 · đang bảo trì vẫn soạn mã và giữ nháp được', async () => {
    const may = mayCoDe().tra('GET /api/v1/status', { ...HE_THONG, dangNhanBai: false });
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', CPP);
    await troi(800);
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), CPP);
});

test('SM-15 · khách chưa đăng nhập cũng có nháp', async () => {
    const may = mayCoDe({ phien: null });
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', CPP);
    await troi(800);
    assert.equal((await may.mo(TRANG_DE)).o('ma-nguon').value, CPP);
});

test('SM-16 · phiên lưu trong máy bị hỏng: coi như khách, trang không vỡ', async () => {
    const may = mayCoDe();
    may.kho.set('oj.phien', '{hỏng');
    const trang = await may.mo(TRANG_DE);
    assert.equal(trang.chu('tieu-de'), 'A-PLUS-B · A cộng B');
    assert.match(trang.document.body.textContent, /Đăng nhập/);
});
