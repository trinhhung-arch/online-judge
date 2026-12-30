// Những lúc dễ vướng trong giờ thi: mạng chậm, rớt mạng, bấm Back, hết phiên, kho trình duyệt đầy, nộp bằng tệp.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import {
    HE_THONG, MAU, NOP, TRANG_DE, baiNop, json, lang, loi, luongGia, matMang, mayCoDe, treo, trinhDuyet, troi,
} from './trinh-duyet-gia.mjs';

const CPP = 'int main(){}';
const DANG_BAO_TRI = { ...HE_THONG, dangNhanBai: false };

test('NT-20 · nộp xong bấm Back về trang đề: sửa rồi nộp tiếp được', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', CPP);
    await trang.bam('nop');
    assert.equal(trang.o('nop').disabled, true, 'chưa rời trang thì chưa mở nút, kẻo nộp đúp');
    await trang.roi();
    await trang.quayLai();
    assert.equal(trang.chu('thong-bao'), '');
    await trang.bam('nop');
    assert.equal(may.daGui(NOP).length, 2);
});

test('NT-20 · đang đếm ngược hoặc bảo trì mà rời trang rồi quay lại: nút vẫn khoá', async () => {
    for (const [duong, traLoi] of [[NOP, loi(429, 'submission.rate_limited', 'x', { 'Retry-After': '7' })],
        ['GET /api/v1/status', DANG_BAO_TRI]]) {
        const trang = await mayCoDe().tra(duong, traLoi).mo(TRANG_DE);
        await trang.go('ma-nguon', CPP);
        await trang.bam('nop');
        await trang.roi();
        await trang.quayLai();
        assert.equal(trang.o('nop').disabled, true, duong);
    }
});

test('NT-21 · đề hoặc danh sách ngôn ngữ chưa tải xong: nút nộp và ô chọn tệp khoá, tải xong thì mở', async () => {
    for (const [duong, than] of [['GET /api/v1/problems/A-PLUS-B', MAU.de], ['GET /api/v1/languages', MAU.ngonNgu]]) {
        const cham = treo();
        const trang = await mayCoDe().tra(duong, cham.traLoi).mo(TRANG_DE);
        assert.deepEqual([trang.o('nop').disabled, trang.o('tep').disabled], [true, true], duong);
        cham.xong(json(than));
        await lang();
        assert.deepEqual([trang.o('nop').disabled, trang.o('tep').disabled], [false, false], duong);
    }
});

test('NT-21 · máy chủ chưa trả lời trạng thái hệ thống: không phải chờ, vẫn nộp được', async () => {
    const trang = await mayCoDe().tra('GET /api/v1/status', treo().traLoi).mo(TRANG_DE);
    assert.equal(trang.o('nop').disabled, false);
});

const TRAN = Number(readFileSync(new URL('../../main/resources/application.yml', import.meta.url), 'utf8')
    .match(/max-source-bytes: (\d+)/)[1]);

async function chonTep(trang, noiDung, doc) {
    const tep = new File([noiDung], 'bai.cpp');
    if (doc) tep.arrayBuffer = doc;
    trang.o('tep').files = [tep];
    await trang.chon('tep', 'C:\\fakepath\\bai.cpp');
    assert.equal(trang.o('tep').value, '', 'phải xoá ô, kẻo chọn lại đúng tệp ấy thì trình duyệt không báo gì');
}

test('NT-22 · nộp bằng tệp: mã hiện ở khung soạn, được lưu nháp, nộp đúng nội dung tệp', async () => {
    for (const ma of ['// Đề bài khó quá 😅\nint main(){}\n', 'x'.repeat(TRAN)]) {
        const may = mayCoDe();
        const trang = await may.mo(TRANG_DE);
        await chonTep(trang, ma);
        assert.equal(trang.o('ma-nguon').value, ma);
        assert.match(trang.chu('bao-tep'), /^Đã đưa bai\.cpp vào khung soạn/);
        await troi(800);
        assert.equal(may.nhap('A-PLUS-B', 'cpp20'), ma);
        await trang.bam('nop');
        assert.equal(may.daGui(NOP)[0].body.source, ma);
        assert.deepEqual(may.hoi, []);
    }
});

test('NT-22 · tệp có dấu BOM ở đầu: bỏ dấu ấy, javac không biên dịch được nếu còn', async () => {
    const trang = await mayCoDe().mo(TRANG_DE);
    await chonTep(trang, '\uFEFF' + CPP);
    assert.equal(trang.o('ma-nguon').value, CPP);
});

test('NT-22 · khung soạn đang có mã: hỏi trước khi thay; từ chối thì giữ nguyên, đồng ý thì thay', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', CPP);
    const dongY = globalThis.confirm;
    globalThis.confirm = () => false;
    await chonTep(trang, 'bản mới');
    assert.equal(trang.o('ma-nguon').value, CPP);
    assert.equal(trang.chu('bao-tep'), 'Giữ nguyên mã trong khung soạn.');
    globalThis.confirm = dongY;
    await chonTep(trang, 'bản mới');
    assert.match(may.hoi[0], /bai\.cpp.*sẽ mất/);
    assert.equal(trang.o('ma-nguon').value, 'bản mới');
});

test('NT-22 · tệp trống, quá 64KB, không phải UTF-8 hoặc không đọc được: nói rõ, giữ mã đang soạn', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', CPP);
    const khongDuocDoc = () => assert.fail('đọc cả tệp quá lớn vào bộ nhớ');
    for (const [cau, ...tep] of [
        ['bai.cpp là tệp trống.', ''],
        ['bai.cpp lớn hơn 64KB.', 'x'.repeat(TRAN + 1), khongDuocDoc],
        [/^Không đọc được bai\.cpp.*UTF-8/, new Uint8Array([0xff, 0xfe, 0x69, 0])],
        [/^Không đọc được bai\.cpp/, CPP, () => Promise.reject(new DOMException('', 'NotReadableError'))],
    ]) {
        await chonTep(trang, ...tep);
        if (typeof cau === 'string') assert.equal(trang.chu('bao-tep'), cau);
        else assert.match(trang.chu('bao-tep'), cau);
        assert.equal(trang.o('bao-tep').className, 'thong-bao loi');
        assert.equal(trang.o('ma-nguon').value, CPP);
    }
    assert.deepEqual(may.hoi, []);
});

test('NT-22 · tệp đọc chậm, như tệp còn nằm trên OneDrive: câu của lần chọn trước không còn đó', async () => {
    const trang = await mayCoDe().mo(TRANG_DE);
    await chonTep(trang, CPP);
    await chonTep(trang, CPP, () => new Promise(() => {}));
    assert.equal(trang.chu('bao-tep'), 'Đang đọc bai.cpp…');
});

test('SM-20 · kho trình duyệt đầy hoặc bị chặn: nói là không lưu được nháp; lưu lại được thì nói đã lưu', async () => {
    const may = mayCoDe();
    const trang = await may.mo(TRANG_DE);
    for (const [hong, cau, lop] of [['đầy', /không lưu được nháp/, 'goi-y loi'], [null, /^Nháp đã lưu/, 'goi-y'],
        ['chặn', /không lưu được nháp/, 'goi-y loi']]) {
        may.khoHong = hong;
        await trang.go('ma-nguon', CPP);
        await troi(800);
        assert.match(trang.chu('trang-thai-nhap'), cau);
        assert.equal(trang.o('trang-thai-nhap').className, lop);
    }
});

const dangSoan = (trang) => [trang.o('ngon-ngu').value, trang.o('ma-nguon').value];

test('SM-21 · mở lại đề: chọn sẵn ngôn ngữ dùng lần gần nhất và hiện nháp của nó', async () => {
    const may = mayCoDe();
    may.kho.set('oj.nhap.A-PLUS-B.py311', 'print(1)');
    let trang = await may.mo(TRANG_DE);
    assert.deepEqual(dangSoan(trang), ['py311', 'print(1)']);
    await trang.chon('ngon-ngu', 'cpp20');
    await trang.go('ma-nguon', CPP);
    await troi(800);
    trang = await may.mo(TRANG_DE);
    assert.deepEqual(dangSoan(trang), ['cpp20', CPP]);
    await trang.chon('ngon-ngu', 'py311');
    assert.deepEqual(dangSoan(await may.mo(TRANG_DE)), ['py311', 'print(1)']);
});

test('SM-21 · ngôn ngữ dùng gần nhất chưa có nháp hoặc đã bị tắt: mở nháp đang có, không để ô trống', async () => {
    const may = mayCoDe();
    may.kho.set('oj.nhap.A-PLUS-B.cpp20', CPP);
    await (await may.mo(TRANG_DE)).chon('ngon-ngu', 'py311');
    const trang = await may.mo(TRANG_DE);
    assert.deepEqual(dangSoan(trang), ['cpp20', CPP]);
    await trang.go('ma-nguon', '');
    await troi(800);
    assert.deepEqual(dangSoan(await may.mo(TRANG_DE)), ['py311', '']);
    may.tra('GET /api/v1/languages', [MAU.ngonNgu[0]]);
    assert.deepEqual(dangSoan(await may.mo(TRANG_DE)), ['cpp20', '']);
});

const UA_PYTHON = { ...MAU.hoSo, preferredLanguageId: 2 };

test('SM-23 · hồ sơ ưa dùng Python: mở đề mới là có sẵn Python; nháp và ngôn ngữ đã chọn cho đề đó thì được ưu tiên hơn', async () => {
    const may = mayCoDe().tra('GET /api/v1/me', UA_PYTHON);
    assert.deepEqual(dangSoan(await may.mo(TRANG_DE)), ['py311', '']);
    await (await may.mo(TRANG_DE)).chon('ngon-ngu', 'cpp20');
    assert.deepEqual(dangSoan(await may.mo(TRANG_DE)), ['cpp20', '']);

    const coNhap = mayCoDe().tra('GET /api/v1/me', UA_PYTHON);
    coNhap.kho.set('oj.nhap.7.A-PLUS-B.cpp20', CPP);
    assert.deepEqual(dangSoan(await coNhap.mo(TRANG_DE)), ['cpp20', CPP]);
});

test('SM-23 · không đọc được hồ sơ, ngôn ngữ ưa dùng đã bị tắt, hay chưa đăng nhập: vẫn soạn được, dùng ngôn ngữ đầu danh sách', async () => {
    for (const hoSo of [matMang, loi(500, 'server.error', 'x'), { ...MAU.hoSo, preferredLanguageId: 9 }]) {
        const trang = await mayCoDe().tra('GET /api/v1/me', hoSo).mo(TRANG_DE);
        assert.deepEqual(dangSoan(trang), ['cpp20', '']);
        assert.equal(trang.chu('thong-bao'), '');
        assert.equal(trang.o('nop').disabled, false);
    }
    const khach = mayCoDe({ phien: null });
    assert.deepEqual(dangSoan(await khach.mo(TRANG_DE)), ['cpp20', '']);
    assert.equal(khach.daGui('GET /api/v1/me').length, 0);
});

const TRANG_BAI = '/submission.html?id=77';
const CHI_TIET = 'GET /api/v1/submissions/77';
const LUONG = 'GET /api/v1/submissions/77/stream';
const SAI = baiNop({ status: 'DONE', verdict: 'WA', score: 0, maxScore: 100 });

test('CD-20 · hết phiên trong lúc chờ chấm: nói ra, mời đăng nhập rồi về đúng bài, thôi hỏi máy chủ', async () => {
    const may = trinhDuyet().tra(CHI_TIET, baiNop(), loi(401, 'auth.token_het_han', 'x')).tra(LUONG, loi(503, 'x', 'x'))
        .tra('POST /api/v1/auth/refresh', loi(401, 'identity.phien_khong_hop_le', 'x'));
    const trang = await may.mo(TRANG_BAI);
    await troi(60_000);
    assert.equal(trang.chu('thong-bao'), 'Bạn không còn đăng nhập. Đăng nhập lại để xem kết quả');
    assert.equal(trang.o('thong-bao').children[0].href, `/login.html?tiep=${encodeURIComponent(TRANG_BAI)}`);
    assert.equal(trang.chu('tien-do'), '');
    assert.equal(may.daGui(CHI_TIET).length, 3, 'mở trang, lượt bị từ chối, hỏi lại một lần không kèm token, rồi thôi');
});

test('CD-20 · máy chủ quá tải hoặc rớt mạng lúc làm mới phiên: vẫn chờ tiếp, không báo hết phiên', async () => {
    const hetHan = loi(401, 'auth.token_het_han', 'x');
    for (const hong of [loi(429, 'x', 'x', { 'Retry-After': '7' }), loi(503, 'x', 'x'), matMang]) {
        const may = trinhDuyet().tra(CHI_TIET, baiNop(), hetHan, hetHan, SAI).tra(LUONG, loi(503, 'x', 'x'))
            .tra('POST /api/v1/auth/refresh', hong, { ...MAU.phien, accessToken: 't2' });
        const trang = await may.mo(TRANG_BAI);
        await troi(60_000);
        assert.equal(trang.chu('trang-thai'), 'Đã chấm xong');
        assert.equal(trang.chu('thong-bao'), '');
    }
});

test('CD-21 · chấm xong mà lượt tải chi tiết hỏng: tải lại tới khi được rồi thôi', async () => {
    const l = luongGia();
    const may = trinhDuyet().tra(CHI_TIET, baiNop(), matMang, loi(502, 'x', 'x'), SAI).tra(LUONG, l.traLoi);
    const trang = await may.mo(TRANG_BAI);
    l.gui({ status: 'DONE', verdict: 'WA' });
    await troi(60_000);
    assert.equal(trang.chu('trang-thai'), 'Đã chấm xong');
    assert.deepEqual(trang.dong('chi-tiet').slice(0, 2), [['Trạng thái', 'Đã chấm xong'], ['Kết quả', 'WA']]);
    assert.equal(may.daGui(CHI_TIET).length, 4);
});

test('XQ-20 · không mở được bài nộp: khung trạng thái cũng nói vậy', async () => {
    const khongCo = loi(404, 'submission.not_found', 'Không tìm thấy bài nộp này.');
    for (const [traLoi, diaChi] of [[khongCo, TRANG_BAI], [matMang, TRANG_BAI], [khongCo, '/submission.html']]) {
        const trang = await trinhDuyet().tra(CHI_TIET, traLoi).mo(diaChi);
        assert.equal(trang.chu('trang-thai'), 'Không mở được bài nộp');
        assert.notEqual(trang.chu('thong-bao'), '');
    }
});

const DS = 'GET /api/v1/submissions';
const trangDs = (cacId, nextCursor = null) => json({
    items: cacId.map((submissionId) => ({ ...MAU.dongBaiNop, submissionId })), nextCursor,
});
const cacBai = (trang) => trang.o('bang').children.map((tr) => tr.children[3].children[0].href.split('=')[1]);
const mayDs = (...ds) => trinhDuyet().tra('GET /api/v1/languages', json([])).tra(DS, ...ds);

test('LB-20 · bấm Lọc khi danh sách còn đang tải: lọc theo điều kiện mới, lượt cũ về sau thì bỏ', async () => {
    for (const luotCu of [trangDs([1], '1'), loi(500, 'x', 'Lỗi của lượt cũ.')]) {
        const cham = treo();
        const may = mayDs(cham.traLoi, trangDs([2]));
        const trang = await may.mo('/bai-nop.html');
        await trang.guiForm('loc', { verdict: 'WA' });
        cham.xong(luotCu);
        await lang();
        assert.equal(may.daGui(DS).at(-1).q.get('verdict'), 'WA');
        assert.deepEqual(cacBai(trang), ['2']);
        assert.equal(trang.chu('thong-bao'), '');
        assert.equal(trang.o('them').hidden, true);
    }
});

test('LB-20 · đổi mã đề khi mã trước còn đang tra: danh sách theo mã gõ sau', async () => {
    for (const maTruoc of [json({ problemId: 11 }), loi(404, 'problem.not_found', 'x')]) {
        const cham = treo();
        const may = mayDs(trangDs([1])).tra('GET /api/v1/problems/A', cham.traLoi).tra('GET /api/v1/problems/B', { problemId: 12 });
        const trang = await may.mo('/bai-nop.html');
        await trang.guiForm('loc', { maDe: 'A' });
        await trang.guiForm('loc', { maDe: 'B' });
        cham.xong(maTruoc);
        await lang();
        assert.equal(may.daGui(DS).at(-1).q.get('problemId'), '12');
        assert.equal(trang.chu('thong-bao'), '');
    }
});

test('LB-21 · "Tải thêm" bị rớt mạng: nút còn đó, bấm lại là nối tiếp đúng chỗ', async () => {
    const may = mayDs(trangDs([9], '9'), matMang, trangDs([8]));
    const trang = await may.mo('/bai-nop.html');
    await trang.bam('them');
    assert.equal(trang.chu('thong-bao'), 'Không tải được danh sách bài nộp.');
    await trang.bam('them');
    assert.deepEqual(cacBai(trang), ['9', '8']);
    assert.equal(may.daGui(DS).at(-1).q.get('cursor'), '9');
    assert.equal(trang.chu('thong-bao'), '');
});

test('VP-20 · đăng ký lúc bảng xếp hạng còn đang tải: câu "Đã đăng ký" còn đó dù bảng tải được hay hỏng', async () => {
    const BANG = { contestId: 5, format: 'ICPC', dongBang: false, top: [], cuaToi: null, hangCuaToi: null, quanhToi: [] };
    for (const bang of [json(BANG), loi(502, 'x', 'x')]) {
        const cham = treo();
        const trang = await trinhDuyet().tra('GET /api/v1/contests/thi-thu', { ...MAU.kyThi, cacDe: [] })
            .tra('GET /api/v1/contests/5/standings', cham.traLoi, json(BANG)).tra('GET /api/v1/me', {})
            .tra('GET /api/v1/contests/5/standings/stream', luongGia().traLoi)
            .tra('POST /api/v1/contests/5/register', new Response(null, { status: 204 })).mo('/contest.html?slug=thi-thu');
        await trang.bam('dang-ky');
        cham.xong(bang);
        await troi(20_000);
        assert.equal(trang.chu('thong-bao'), 'Đã đăng ký. Hẹn gặp bạn lúc bắt đầu.');
    }
});
