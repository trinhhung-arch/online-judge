import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, baiNop, json, lang, loi, matMang, treo, trinhDuyet } from './trinh-duyet-gia.mjs';

const TRANG = '/submission.html?id=77';
const CHI_TIET = 'GET /api/v1/submissions/77';
const DS = 'GET /api/v1/submissions';
const GHI_CHU = 'đo trên máy chấm chuẩn, sai số ±5%';

const xem = (o) => trinhDuyet().tra(CHI_TIET, baiNop({ status: 'DONE', maxScore: 100, ...o })).mo(TRANG);

test('XQ-01 · đủ bảy verdict: tên verdict, câu giải thích và đúng các dòng có số liệu', async () => {
    const do_ = { timeMs: 230, memoryKb: 4096, measurementNote: GHI_CHU };
    const cac = [
        ['AC', { score: 100, ...do_ }, ['Trạng thái', 'Kết quả', 'Điểm', 'Thời gian', 'Bộ nhớ', 'Ghi chú đo', 'Lần chấm']],
        ['WA', { score: 0, ...do_, failedTestOrdinal: 3 },
            ['Trạng thái', 'Kết quả', 'Điểm', 'Thời gian', 'Bộ nhớ', 'Ghi chú đo', 'Sai từ test', 'Lần chấm']],
        ['TLE', { score: 0, ...do_ }, ['Trạng thái', 'Kết quả', 'Điểm', 'Thời gian', 'Bộ nhớ', 'Ghi chú đo', 'Lần chấm']],
        ['MLE', { score: 0, ...do_ }, ['Trạng thái', 'Kết quả', 'Điểm', 'Thời gian', 'Bộ nhớ', 'Ghi chú đo', 'Lần chấm']],
        ['RE', { score: 0, ...do_ }, ['Trạng thái', 'Kết quả', 'Điểm', 'Thời gian', 'Bộ nhớ', 'Ghi chú đo', 'Lần chấm']],
        ['CE', { score: 0, compileLog: 'a.cpp:1: error' }, ['Trạng thái', 'Kết quả', 'Điểm', 'Lần chấm']],
        ['IE', { score: 0 }, ['Trạng thái', 'Kết quả', 'Điểm', 'Lần chấm']],
    ];
    for (const [verdict, o, hang] of cac) {
        const trang = await xem({ verdict, explanation: `Vì sao ${verdict}.`, ...o });
        assert.equal(trang.chu('verdict'), verdict);
        assert.equal(trang.o('verdict').className, `verdict ${verdict}`);
        assert.equal(trang.chu('giai-thich'), `Vì sao ${verdict}.`);
        assert.deepEqual(trang.dong('chi-tiet').map((h) => h[0]), hang);
        assert.equal(trang.o('khu-compile').hidden, verdict !== 'CE');
    }
});

test('XQ-02 · log biên dịch chứa thẻ HTML hiện y như chữ, giữ nguyên xuống dòng', async () => {
    const log = 'a.cpp:1:1: error: <img src=x onerror=alert(1)>\n   ^~~~\n';
    const trang = await xem({ verdict: 'CE', score: 0, compileLog: log });
    assert.equal(trang.chu('compile-log'), log);
    assert.equal(trang.o('compile-log').innerHTML, undefined);
});

test('XQ-22 · bài CE: đúng những dòng báo lỗi trong log được tô nổi, chữ không đổi (nfrplan 6.2)', async () => {
    const dong = ["a.cpp: In function 'int main()':", "a.cpp:3:5: error: 'x' was not declared in this scope", '    3 |     x = 1;',
        'a.cpp:9:10: fatal error: boost/any.hpp: No such file or directory', '    9 | cerr << "error";', '1 error', ''];
    const trang = await xem({ verdict: 'CE', score: 0, compileLog: dong.join('\n') });
    assert.equal(trang.chu('compile-log'), dong.join('\n'));
    assert.deepEqual(trang.o('compile-log').children.map((e) => [e.the, e.textContent]), [['mark', dong[1]], ['mark', dong[3]]]);
});

test('XQ-03 · đề tính điểm từng phần: hiện số điểm đạt trên tổng', async () => {
    const trang = await xem({ verdict: 'WA', score: 40, timeMs: 0, memoryKb: 1024 });
    const dong = Object.fromEntries(trang.dong('chi-tiet'));
    assert.equal(dong['Điểm'], '40 / 100');
    assert.equal(dong['Thời gian'], '0 ms');
    assert.equal(dong['Bộ nhớ'], '1 MB');
});

test('XQ-04 · đề không công bố test sai: không có dòng nào nói tới test', async () => {
    const trang = await xem({ verdict: 'WA', score: 0, explanation: 'Sai đáp án.', failedTestOrdinal: null });
    assert.doesNotMatch(trang.dong('chi-tiet').flat().join(' '), /test/);
});

test('XQ-05 · bài đang được chấm lại: vẫn hiện verdict cũ kèm chữ "Đang chờ chấm"', async () => {
    const may = trinhDuyet().tra(CHI_TIET, baiNop({ status: 'QUEUED', verdict: 'WA', score: 0, maxScore: 100, attempt: 2 }))
        .tra('GET /api/v1/submissions/77/stream', loi(503, 'x', 'x'));
    const trang = await may.mo(TRANG);
    assert.equal(trang.chu('trang-thai'), 'Đang chờ chấm');
    assert.equal(trang.chu('verdict'), 'WA');
    assert.equal(Object.fromEntries(trang.dong('chi-tiet'))['Lần chấm'], '2');
});

test('XQ-06 · bài của người khác hoặc không có: hiện câu của máy chủ', async () => {
    const trang = await trinhDuyet().tra(CHI_TIET, loi(404, 'submission.not_found', 'Không tìm thấy bài nộp này.')).mo(TRANG);
    assert.equal(trang.chu('thong-bao'), 'Không tìm thấy bài nộp này.');
    assert.equal(trang.chu('verdict'), '');
});

test('XQ-07 · mất mạng lúc mở, và đường dẫn thiếu mã bài: báo rõ', async () => {
    assert.equal((await trinhDuyet().tra(CHI_TIET, matMang).mo(TRANG)).chu('thong-bao'), 'Không tải được bài nộp.');
    const may = trinhDuyet();
    assert.equal((await may.mo('/submission.html')).chu('thong-bao'), 'Thiếu mã bài nộp trên đường dẫn.');
    assert.equal(may.daGoi.length, 0);
});

test('XQ-08 · chưa đăng nhập: sang đăng nhập rồi quay lại đúng bài', async () => {
    const may = trinhDuyet({ phien: null });
    const trang = await may.mo(TRANG);
    assert.equal(trang.den, `/login.html?tiep=${encodeURIComponent(TRANG)}`);
    assert.equal(may.daGoi.length, 0);
});

test('XQ-20 · không mở được bài nộp: khung trạng thái cũng nói vậy', async () => {
    const khongCo = loi(404, 'submission.not_found', 'Không tìm thấy bài nộp này.');
    for (const [traLoi, diaChi] of [[khongCo, TRANG], [matMang, TRANG], [khongCo, '/submission.html']]) {
        const trang = await trinhDuyet().tra(CHI_TIET, traLoi).mo(diaChi);
        assert.equal(trang.chu('trang-thai'), 'Không mở được bài nộp');
        assert.notEqual(trang.chu('thong-bao'), '');
    }
});

const dong = (o = {}) => ({ ...MAU.dongBaiNop, ...o });
const trangDs = (items, nextCursor = null) => json({ items, nextCursor });
const cacBai = (trang) => trang.o('bang').children.map((tr) => tr.children[3].children[0].href);
const mayDs = (...ds) => trinhDuyet().tra('GET /api/v1/languages', json(MAU.ngonNgu)).tra(DS, ...ds);

test('LB-01 · lịch sử: đủ sáu cột, liên kết tới đề và tới bài; bài chưa chấm ghi "đang chấm"', async () => {
    const trang = await mayDs(trangDs([dong(), dong({ submissionId: 78, status: 'JUDGING', verdict: null, score: null, timeMs: null, languageId: 2 })]))
        .mo('/bai-nop.html');
    const [a, b] = trang.dong('bang');
    assert.deepEqual(a.slice(1), ['A-PLUS-B', 'C++20', 'AC', '100', '20 ms']);
    assert.deepEqual(b.slice(1), ['A-PLUS-B', 'Python 3', 'đang chấm', '—', '—']);
    const o = trang.o('bang').children[0].children;
    assert.equal(o[1].children[0].href, '/problem.html?code=A-PLUS-B');
    assert.equal(o[3].children[0].href, '/submission.html?id=77');
});

test('LB-02 · tải thêm: nối tiếp bằng con trỏ của máy chủ, hết trang thì nút ẩn', async () => {
    const may = mayDs(({ q }) => (q.get('cursor') === '9'
        ? trangDs([dong({ submissionId: 8 })]) : trangDs([dong({ submissionId: 9 })], '9')));
    const trang = await may.mo('/bai-nop.html');
    assert.deepEqual(cacBai(trang), ['/submission.html?id=9']);
    await trang.bam('them');
    assert.deepEqual(cacBai(trang), ['/submission.html?id=9', '/submission.html?id=8']);
    assert.equal(trang.o('them').hidden, true);
});

test('LB-03 · lọc theo mã đề, kết quả, ngôn ngữ: gửi đúng điều kiện', async () => {
    const may = mayDs(trangDs([])).tra('GET /api/v1/problems/A-PLUS-B', { problemId: 11 });
    const trang = await may.mo('/bai-nop.html');
    await trang.guiForm('loc', { maDe: ' A-PLUS-B ', verdict: 'WA', ngonNgu: '2' });
    const { q } = may.daGui(DS).at(-1);
    assert.deepEqual(Object.fromEntries(q), { problemId: '11', verdict: 'WA', languageId: '2' });
    assert.equal(trang.chu('thong-bao'), 'Chưa có bài nộp nào khớp bộ lọc.');
});

test('LB-04 · lọc theo mã đề không có thật: nói rõ mã nào', async () => {
    const may = mayDs(trangDs([dong()])).tra('GET /api/v1/problems/KHONG-CO', loi(404, 'problem.not_found', 'x'));
    const trang = await may.mo('/bai-nop.html');
    await trang.guiForm('loc', { maDe: 'KHONG-CO' });
    assert.equal(trang.chu('thong-bao'), 'Không có đề nào mang mã “KHONG-CO”.');
});

test('LB-05 · không tải được danh sách ngôn ngữ: lịch sử vẫn hiện, bộ lọc ngôn ngữ tắt', async () => {
    const trang = await trinhDuyet().tra('GET /api/v1/languages', matMang).tra(DS, trangDs([dong()])).mo('/bai-nop.html');
    assert.equal(trang.dong('bang')[0][2], '#1');
    assert.equal(trang.o('ngon-ngu').disabled, true);
});

test('LB-06 · bấm "Tải thêm" hai lần liền: không dòng nào hiện hai lần', async () => {
    const may = mayDs(trangDs([dong({ submissionId: 9 })], '9'));
    const trang = await may.mo('/bai-nop.html');
    const cham = treo();
    may.tra(DS, cham.traLoi);
    await trang.bam('them');
    await trang.bam('them');
    cham.xong(trangDs([dong({ submissionId: 8 })]));
    await lang();
    assert.deepEqual(cacBai(trang), ['/submission.html?id=9', '/submission.html?id=8']);
});

test('★ TQ-18 · đổi ô lọc mà chưa bấm "Lọc": "Tải thêm" nối tiếp danh sách đang hiện, không trộn hai bộ lọc', async () => {
    const may = mayDs(trangDs([dong({ submissionId: 9, verdict: 'WA' })], '9'));
    const trang = await may.mo('/bai-nop.html');
    const daHoi = () => Object.fromEntries(may.daGui(DS).at(-1).q);
    await trang.guiForm('loc', { verdict: 'WA' });
    assert.deepEqual(daHoi(), { verdict: 'WA' });
    await trang.chon('verdict', 'AC');
    await trang.bam('them');
    assert.deepEqual(daHoi(), { verdict: 'WA', cursor: '9' });
    await trang.guiForm('loc');
    assert.deepEqual(daHoi(), { verdict: 'AC' });
});

test('LB-07 · lịch sử của khách: mời đăng nhập, không hỏi máy chủ', async () => {
    const may = trinhDuyet({ phien: null });
    assert.equal((await may.mo('/bai-nop.html')).den, `/login.html?tiep=${encodeURIComponent('/bai-nop.html')}`);
    assert.equal(may.daGoi.length, 0);
});

test('LB-08 · tên đề và mã đề chứa ký tự lạ: hiện y như chữ, liên kết được mã hoá', async () => {
    const trang = await mayDs(trangDs([dong({ problemCode: 'A&B', problemTitle: '<b>x</b>' })])).mo('/bai-nop.html');
    const link = trang.o('bang').children[0].children[1].children[0];
    assert.equal(link.href, '/problem.html?code=A%26B');
    assert.equal(link.title, '<b>x</b>');
});
