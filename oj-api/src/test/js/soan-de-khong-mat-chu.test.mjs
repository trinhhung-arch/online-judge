import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, json, lang, loi, treo, trinhDuyet } from './trinh-duyet-gia.mjs';

const DE_7 = {
    problemId: 7, code: 'DE-BAY', title: 'Đề bảy', statementMd: 'bảy', statementHtml: '<p>bảy</p>', timeLimitMs: 1000,
    memoryLimitKb: 262144, checkerType: 'token', checkerEpsilon: null, scoringMode: 'ALL_OR_NOTHING',
    feedbackLevel: 'TEST_INDEX', allowPublicSolutions: false, status: 'DRAFT', revision: 'dau-1',
};
const LUU = 'PUT /api/v1/problems/7';
const XUAT_BAN = 'POST /api/v1/problems/7/publish';
const daLuu = (dau, them = {}) => new Response(null, { status: 204, headers: { 'X-Revision': dau, ...them } });

const mayRaDe = () => trinhDuyet({ phien: { ...MAU.phien, role: 'SETTER' } })
    .tra('GET /api/v1/problems/7/edit', DE_7)
    .tra('GET /api/v1/problems/8/edit', { ...DE_7, problemId: 8, code: 'DE-TAM', statementMd: 'tám', revision: 'dau-8' })
    .tra(LUU, daLuu('dau-2'), daLuu('dau-3'))
    .tra(XUAT_BAN, new Response(null, { status: 204 }));
const moNhanh = (trang, id) => trang.guiForm('form-mo', { problemId: String(id) });
const dangMo = (trang) => [trang.chu('tieu-de-form'), trang.o('statementMd').value];

test('★ còn thay đổi chưa lưu mà bấm "Xuất bản": không đưa bản cũ ra ngoài, nhắc lưu trước; lưu xong thì xuất bản được', async () => {
    const may = mayRaDe();
    const trang = await may.mo('/ra-de.html?id=7');
    await trang.go('timeLimitMs', '2500');
    await trang.bam('xuat-ban');
    assert.equal(may.daGui(XUAT_BAN).length, 0);
    assert.match(trang.chu('thong-bao'), /chưa lưu.*“Lưu thay đổi”/);
    await trang.guiForm('form-de');
    await trang.bam('xuat-ban');
    assert.deepEqual([may.daGui(LUU)[0].body.timeLimitMs, may.daGui(XUAT_BAN).length], [2500, 1]);
});

for (const [ten, roiDi, toi] of [
    ['mở đề khác', (t) => moNhanh(t, 8), ['Sửa đề #8 · DE-TAM', 'tám']],
    ['bấm "Soạn đề mới"', (t) => t.bam('de-moi'), ['Đề mới', '']],
]) {
    test(`★ đang gõ dở mà ${ten}: hỏi trước; không đồng ý thì chữ còn nguyên`, async () => {
        const may = mayRaDe();
        const trang = await may.mo('/ra-de.html?id=7');
        await trang.go('statementMd', 'cả buổi sáng gõ ở đây');
        globalThis.confirm = (cau) => { may.hoi.push(cau); return false; };
        await roiDi(trang);
        assert.deepEqual([may.hoi.length, dangMo(trang)], [1, ['Sửa đề #7 · DE-BAY', 'cả buổi sáng gõ ở đây']]);
        globalThis.confirm = () => true;
        await roiDi(trang);
        assert.deepEqual(dangMo(trang), toi);
    });
}

test('chưa gõ gì, hoặc vừa lưu xong: mở đề khác không bị hỏi', async () => {
    const may = mayRaDe();
    const trang = await may.mo('/ra-de.html?id=7');
    await moNhanh(trang, 8);
    await moNhanh(trang, 7);
    await trang.guiForm('form-de', { statementMd: 'đã lưu' });
    await moNhanh(trang, 8);
    assert.deepEqual([may.hoi, dangMo(trang)], [[], ['Sửa đề #8 · DE-TAM', 'tám']]);
});

test('lưu xong gõ tiếp: câu "Đã lưu." mất đi, không nói sai về chữ vừa gõ', async () => {
    const trang = await mayRaDe().mo('/ra-de.html?id=7');
    await trang.guiForm('form-de', { statementMd: 'một' });
    assert.equal(trang.chu('thong-bao'), 'Đã lưu.');
    await trang.go('form-de', '');   // trình duyệt thật cho sự kiện nổi từ ô lên form, trình duyệt giả thì không
    assert.equal(trang.chu('thong-bao'), '');
});

test('★ bấm "Tạo đề" rồi mở đề khác trước khi máy chủ trả lời: số đề và nội dung trên trang vẫn là một', async () => {
    const taoCham = treo();
    const may = mayRaDe().tra('POST /api/v1/problems', taoCham.traLoi)
        .tra('GET /api/v1/problems/9/edit', { ...DE_7, problemId: 9, revision: 'dau-9' })
        .tra('PUT /api/v1/problems/9', daLuu('dau-10'));
    const trang = await may.mo('/ra-de.html');
    await trang.guiForm('form-de', { code: 'DE-MOI', title: 'Đề mới', statementMd: 'nội dung đề mới' });
    await moNhanh(trang, 8);
    assert.match(trang.chu('thong-bao'), /^Đang lưu/);
    taoCham.xong(json({ problemId: 9 }, 201));
    await lang();
    assert.deepEqual(dangMo(trang), ['Sửa đề #9 · DE-MOI', 'nội dung đề mới']);
    await trang.guiForm('form-de');
    assert.equal(may.daGui('PUT /api/v1/problems/9')[0].body.revision, 'dau-9');
});

test('★ mỗi lần lưu gửi dấu của đúng bản đang sửa, lần sau dùng dấu vừa nhận', async () => {
    const may = mayRaDe();
    const trang = await may.mo('/ra-de.html?id=7');
    await trang.guiForm('form-de', { statementMd: 'một' });
    await trang.guiForm('form-de', { statementMd: 'hai' });
    assert.deepEqual(may.daGui(LUU).map((y) => y.body.revision), ['dau-1', 'dau-2']);
});

test('★ đề đã được người khác sửa: báo rõ, chữ vừa gõ còn nguyên, chưa xuất bản được; mở lại thì thấy bản mới', async () => {
    const may = mayRaDe().tra(LUU, loi(409, 'problem.da_bi_sua_noi_khac', 'Chưa lưu: đề đã được sửa ở nơi khác.'));
    const trang = await may.mo('/ra-de.html?id=7');
    await trang.guiForm('form-de', { statementMd: 'chữ của tôi' });
    assert.deepEqual([trang.chu('thong-bao'), trang.o('statementMd').value],
        ['Chưa lưu: đề đã được sửa ở nơi khác.', 'chữ của tôi']);
    await trang.bam('xuat-ban');
    assert.equal(may.daGui(XUAT_BAN).length, 0);
    may.tra('GET /api/v1/problems/7/edit', { ...DE_7, statementMd: 'chữ của người kia', revision: 'dau-5' });
    await moNhanh(trang, 7);
    assert.equal(trang.o('statementMd').value, 'chữ của người kia');
    await trang.guiForm('form-de');
    assert.equal(may.daGui(LUU).at(-1).body.revision, 'dau-5');
});

test('★ lưu mà bài cũ phải chấm lại: nói ra và hiện tiến độ; mở đề khác thì tiến độ ấy không dính sang', async () => {
    const may = mayRaDe().tra(LUU, daLuu('dau-2', { 'X-Rejudge-Job': '91' }))
        .tra('GET /api/v1/jobs/91', { id: 91, type: 'REJUDGE', status: 'RUNNING', doneItems: 3, totalItems: 40, suKien: [] });
    const trang = await may.mo('/ra-de.html?id=7');
    await trang.guiForm('form-de', { timeLimitMs: '3000' });
    assert.match(trang.chu('thong-bao'), /^Đã lưu\..*mọi bài đã nộp đang được chấm lại/);
    assert.match(trang.chu('tien-do-cham-lai'), /Việc #91 · Đang chạy.*3\/40/);
    await moNhanh(trang, 8);
    assert.equal(trang.chu('tien-do-cham-lai'), '');
});

test('★ bấm "Nạp lên" rồi mở đề khác ngay: gói vẫn vào đề lúc bấm, câu báo nêu đúng số đề', async () => {
    const hoSoCham = treo();
    const may = mayRaDe().tra('GET /api/v1/me', hoSoCham.traLoi)
        .tra('POST /api/v1/problems/7/testdata', json({ jobId: 90 }, 202))
        .tra('GET /api/v1/jobs/90', { id: 90, type: 'TESTDATA_IMPORT', status: 'DONE', doneItems: 3, totalItems: 3, suKien: [] });
    const gui = globalThis.fetch;
    globalThis.FormData = class { append() {} };
    globalThis.fetch = (u, t = {}) => gui(u, t.body instanceof FormData ? { ...t, body: '{}' } : t);
    const trang = await may.mo('/ra-de.html?id=7');
    trang.o('tep').files = [{ name: 'test-cua-de-7.zip' }];
    await trang.guiForm('form-testdata');
    await moNhanh(trang, 8);
    hoSoCham.xong(json(MAU.hoSo));
    await lang();
    assert.equal(may.daGui('POST /api/v1/problems/7/testdata').length, 1);
    assert.match(trang.chu('thong-bao'), /đề #7 xong/);
});

test('★ đóng tab khi còn chữ chưa lưu thì trình duyệt hỏi lại; không có gì để mất thì thôi', async () => {
    const nghe = {};
    const cuaSo = Object.defineProperty({}, 'addEventListener', { set() {}, get: () => (ten, f) => { nghe[ten] = f; } });
    const trang = await mayRaDe().mo('/ra-de.html?id=7', cuaSo);
    const biHoi = () => { let hoi = false; nghe.beforeunload({ preventDefault() { hoi = true; } }); return hoi; };
    assert.equal(biHoi(), false);
    await trang.go('statementMd', 'đang gõ');
    assert.equal(biHoi(), true);
    await trang.guiForm('form-de');
    assert.equal(biHoi(), false);
});
