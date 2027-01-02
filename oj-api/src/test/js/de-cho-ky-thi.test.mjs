import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, json, lang, loi, luongGia, treo, trinhDuyet } from './trinh-duyet-gia.mjs';

const TU_KY_THI = '/ra-de.html?kyThi=5&slug=thi-thu';
const GAN = 'POST /api/v1/contests/5/problems';
const LUU_7 = 'PUT /api/v1/problems/7';
const XUAT_BAN_7 = 'POST /api/v1/problems/7/publish';
const xong = () => new Response(null, { status: 204 });
const DE_7 = {
    problemId: 7, code: 'DE-BAY', title: 'Đề bảy', statementMd: 'bảy', statementHtml: '<p>bảy</p>', timeLimitMs: 1000,
    memoryLimitKb: 262144, checkerType: 'token', checkerEpsilon: null, scoringMode: 'ALL_OR_NOTHING',
    feedbackLevel: 'TEST_INDEX', allowPublicSolutions: false, status: 'DRAFT',
};
const MUC_7 = { problemId: 7, code: 'DE-BAY', label: 'C', points: 250, soanRieng: true };

/** Máy chủ thu nhỏ quanh đề #7 và kỳ thi #5 chưa mở. `tungLo`: đã có lúc nào khách đọc được đề #7 chưa. */
function mayRaDe({ cacDe = [], status = 'DRAFT', daMo = false } = {}) {
    const may = trinhDuyet({ phien: { ...MAU.phien, role: 'SETTER' } });
    Object.assign(may, { cacDe, status, tungLo: false });
    const ghi = (viec) => (yeuCau) => {
        const kq = viec(yeuCau) ?? xong();
        may.tungLo ||= may.status === 'PUBLISHED' && !may.cacDe.some((d) => d.problemId === 7);
        return kq;
    };
    return may
        .tra('GET /api/v1/problems/7/edit', () => ({ ...DE_7, status: may.status }))
        .tra('GET /api/v1/problems/8/edit', { ...DE_7, problemId: 8, code: 'DE-TAM', statementMd: 'tám' })
        .tra('GET /api/v1/contests/thi-thu', () => ({
            ...MAU.kyThi, duocSoan: true, cacDe: may.cacDe, trangThai: daMo ? 'DANG_CHAY' : 'SAP_DIEN_RA',
        }))
        .tra(GAN, ghi(({ body }) => {
            if (daMo) return loi(400, 'contest.da_bat_dau', 'Kỳ thi đã bắt đầu, không thêm đề được nữa.');
            if (!/^[A-Z]{1,2}$/.test(body.label)) return loi(400, 'contest.nhan_khong_hop_le', 'Nhãn đề phải là một hoặc hai chữ cái in hoa.');
            may.cacDe = [...may.cacDe.filter((d) => d.problemId !== body.problemId), { ...MUC_7, ...body }];
        }))
        .tra(LUU_7, ghi(() => {}))
        .tra(XUAT_BAN_7, ghi(() => { may.status = 'PUBLISHED'; }));
}
const moNhanh = (trang, id) => trang.guiForm('form-mo', { problemId: String(id) });
const viTri = (may) => may.cacDe.map((d) => [d.problemId, d.label, d.points]);

test('★ mở một bản nháp đã có từ kỳ thi rồi lưu: đề vào kỳ thi với nhãn và điểm vừa điền', async () => {
    const may = mayRaDe();
    const trang = await may.mo(TU_KY_THI);
    await moNhanh(trang, 7);
    assert.match(trang.chu('thong-bao'), /chưa nằm trong kỳ thi/);
    await trang.guiForm('form-de', { label: 'B', points: '150' });
    assert.deepEqual(viTri(may), [[7, 'B', 150]]);
    assert.equal(may.daGui(LUU_7).length, 1);
    assert.match(trang.chu('thong-bao'), /^Đã lưu\. Đề nằm trong kỳ thi #5 với nhãn B\. Nhớ xuất bản/);
});

test('★ mở từ kỳ thi rồi bấm "Xuất bản" ngay, chưa lưu: đề vào kỳ thi trước, không lúc nào khách đọc được', async () => {
    const may = mayRaDe();
    const trang = await may.mo(TU_KY_THI);
    await moNhanh(trang, 7);
    await trang.go('nhan-de', 'B');
    await trang.bam('xuat-ban');
    assert.deepEqual([may.status, may.tungLo, viTri(may)], ['PUBLISHED', false, [[7, 'B', 100]]]);
    assert.match(may.hoi[0], /trước đó đề vẫn kín/);
});

test('★ mở từ kỳ thi, chưa điền nhãn mà bấm "Xuất bản": không gắn được thì đề vẫn là bản nháp', async () => {
    const may = mayRaDe();
    const trang = await may.mo(TU_KY_THI);
    await moNhanh(trang, 7);
    await trang.bam('xuat-ban');
    assert.deepEqual([may.status, may.cacDe], ['DRAFT', []]);
    assert.match(trang.chu('thong-bao'), /^Nhãn đề phải là/);
    assert.match(trang.chu('trang-thai-de'), /^Bản nháp/);
});

test('gỡ xuống thì không gắn lại đề đã rời kỳ thi', async () => {
    const may = mayRaDe({ cacDe: [MUC_7], status: 'PUBLISHED' }).tra('POST /api/v1/problems/7/retire', xong());
    const trang = await may.mo(`${TU_KY_THI}&id=7`);
    may.cacDe = [];
    await trang.bam('go-xuong');
    assert.match(trang.chu('trang-thai-de'), /^Đã gỡ xuống/);
    assert.deepEqual(may.cacDe, []);
});

test('đề bị gỡ khỏi kỳ thi ở một tab khác rồi mới bấm "Xuất bản": vẫn không lộ', async () => {
    const may = mayRaDe({ cacDe: [MUC_7] });
    const trang = await may.mo(`${TU_KY_THI}&id=7`);
    may.cacDe = [];
    await trang.bam('xuat-ban');
    assert.deepEqual([may.tungLo, viTri(may)], [false, [[7, 'C', 250]]]);
});

test('★ đề đã nằm trong kỳ thi: trang hiện đúng nhãn và điểm, sửa rồi lưu là đổi thật', async () => {
    const may = mayRaDe({ cacDe: [MUC_7] });
    const trang = await may.mo(`${TU_KY_THI}&id=7`);
    assert.deepEqual([trang.o('nhan-de').value, trang.o('diem-de').value], ['C', '250']);
    assert.doesNotMatch(trang.chu('thong-bao'), /chưa nằm trong kỳ thi/);
    await trang.guiForm('form-de', { label: 'D' });
    assert.deepEqual(viTri(may), [[7, 'D', 250]]);
    await trang.guiForm('form-de', { points: '300' });
    assert.deepEqual(viTri(may), [[7, 'D', 300]]);
});

test('mở đề khác thì nhãn của đề trước không dính sang', async () => {
    const trang = await mayRaDe({ cacDe: [MUC_7] }).mo(`${TU_KY_THI}&id=7`);
    await moNhanh(trang, 8);
    assert.deepEqual([trang.o('nhan-de').value, trang.o('diem-de').value], ['', '100']);
});

test('kỳ thi vừa mở mà đề còn là bản nháp: vẫn xuất bản được ngay tại trang đang mở', async () => {
    const may = mayRaDe({ cacDe: [MUC_7], daMo: true });
    const trang = await may.mo(`${TU_KY_THI}&id=7`);
    await trang.bam('xuat-ban');
    assert.deepEqual([may.status, may.daGui(GAN).length], ['PUBLISHED', 0]);
});

test('★ vừa soạn đề mới cho kỳ thi xong mà đổi nhãn rồi lưu: nhãn đổi thật', async () => {
    const may = mayRaDe().tra('POST /api/v1/contests/5/problems/new', json({ problemId: 7 }, 201));
    const trang = await may.mo(TU_KY_THI);
    await trang.guiForm('form-de', { code: 'DE-BAY', title: 'Đề bảy', statementMd: 'bảy', label: 'A' });
    await trang.guiForm('form-de', { label: 'E' });
    assert.deepEqual(viTri(may), [[7, 'E', 100]]);
});

test('lưu mà không đổi nhãn hay điểm thì không gắn lại: nhật ký không đầy dòng "thêm đề"', async () => {
    const may = mayRaDe({ cacDe: [MUC_7] });
    const trang = await may.mo(`${TU_KY_THI}&id=7`);
    await trang.guiForm('form-de', { statementMd: 'sửa một chữ' });
    assert.deepEqual([may.daGui(GAN).length, may.daGui(LUU_7).length], [0, 1]);
});

test('trang mở từ trước chỉ mang ?kyThi=5: tạo đề rồi xuất bản vẫn được và vẫn kín', async () => {
    const may = mayRaDe().tra('POST /api/v1/contests/5/problems/new', json({ problemId: 7 }, 201));
    const trang = await may.mo('/ra-de.html?kyThi=5');
    await trang.guiForm('form-de', { code: 'DE-BAY', title: 'Đề bảy', statementMd: 'bảy', label: 'A' });
    await trang.bam('xuat-ban');
    assert.deepEqual([may.status, may.tungLo], ['PUBLISHED', false]);
});

test('đang lưu mà mở đề khác: nội dung không bị ghi sang đề vừa mở', async () => {
    const may = mayRaDe();
    const trang = await may.mo(TU_KY_THI);
    await moNhanh(trang, 7);
    const ganCham = treo();
    may.tra(GAN, ganCham.traLoi);
    await trang.guiForm('form-de', { label: 'B' });
    await moNhanh(trang, 8);
    ganCham.xong(xong());
    await lang();
    assert.equal(may.daGui(LUU_7)[0].body.statementMd, 'bảy');
});

test('soạn đề thường: lưu và xuất bản không đụng tới kỳ thi nào', async () => {
    const may = mayRaDe();
    const trang = await may.mo('/ra-de.html?id=7');
    assert.equal(trang.o('khu-ky-thi').hidden, true);
    await trang.guiForm('form-de');
    await trang.bam('xuat-ban');
    assert.equal(trang.chu('thong-bao'), 'Đã xuất bản.');
    assert.deepEqual(may.daGoi.map((y) => y.khoa), ['GET /api/v1/problems/7/edit', LUU_7, XUAT_BAN_7]);
});

const TRANG_KY_THI = '/contest.html?slug=thi-thu';
const mayKyThi = (tuyChon) => mayRaDe(tuyChon).tra('GET /api/v1/problems', { items: [], nextCursor: null })
    .tra('GET /api/v1/me', MAU.hoSo)
    .tra('GET /api/v1/contests/5/standings', { dongBang: false, top: [], quanhToi: [], cuaToi: null })
    .tra('GET /api/v1/contests/5/standings/stream', luongGia().traLoi)
    .tra('DELETE /api/v1/contests/5/problems/7', xong());

test('★ "Sửa" và "Soạn đề mới" ở trang kỳ thi mang theo kỳ thi, nên trang soạn đề biết nhãn của đề', async () => {
    const may = mayKyThi({ cacDe: [MUC_7] });
    const trang = await may.mo(TRANG_KY_THI);
    assert.equal(trang.o('soan-de-rieng').href, TU_KY_THI);
    const [dong] = trang.o('bang-de').children;
    const sua = dong.children.flatMap((td) => td.children).find((e) => e.textContent === 'Sửa');
    const soanDe = await may.mo(sua.href);
    assert.deepEqual([soanDe.chu('tieu-de-form'), soanDe.o('nhan-de').value], ['Sửa đề #7 · DE-BAY', 'C']);
});

for (const [ten, soanRieng, cauHoi, cauXong] of [
    ['★ gỡ đề riêng: nói trước là đề về bản nháp, xong thì cho lại số đề', true, /về lại bản nháp/, /Soạn đề, số 7\.$/],
    ['gỡ đề mượn từ kho: nói trước là ai cũng đọc lại được', false, /ai cũng đọc được/, /^Đã gỡ đề DE-BAY khỏi kỳ thi\.$/],
]) {
    test(ten, async () => {
        const may = mayKyThi({ cacDe: [{ ...MUC_7, soanRieng }] });
        const trang = await may.mo(TRANG_KY_THI);
        await trang.bam(trang.o('bang-de').children[0].querySelector('button'));
        assert.match(may.hoi[0], cauHoi);
        assert.match(may.hoi[0], /đổi nhãn hay điểm thì bấm “Sửa”/);
        assert.match(trang.chu('thong-bao'), cauXong);
        assert.equal((may.kho.get('oj.ra-de.gan-day') ?? '').includes('DE-BAY'), soanRieng, 'bản nháp phải nằm lại ở "Mở nhanh"');
    });
}

test('★ gõ mã một bản nháp vào ô mượn đề: chỉ cách đưa nó vào kỳ thi, không xui xuất bản', async () => {
    const may = mayKyThi().tra('GET /api/v1/problems/DE-BAY', loi(404, 'problem.khong_tim_thay', 'Không tìm thấy đề bài.'));
    const trang = await may.mo(TRANG_KY_THI);
    await trang.guiForm('form-them-de', { code: 'DE-BAY', label: 'A' });
    assert.match(trang.chu('thong-bao'), /“DE-BAY”.*đừng xuất bản.*Soạn đề mới cho kỳ thi này/s);
    assert.equal(may.daGui(GAN).length, 0);
});

test('TR-34 · chọn gói test cho đề 7 rồi mở đề 8: ô chọn tệp trống lại, gói ấy không nạp nhầm vào đề 8', async () => {
    const trang = await mayRaDe().mo('/ra-de.html?id=7');
    const tep = trang.o('tep');
    Object.defineProperty(tep, 'files', { get: () => (tep.value ? [{ name: tep.value }] : []) });
    tep.value = 'test-cua-de-7.zip';
    await moNhanh(trang, 8);
    await trang.guiForm('form-testdata');
    assert.equal(trang.chu('thong-bao'), 'Chưa chọn gói testdata.');
});
