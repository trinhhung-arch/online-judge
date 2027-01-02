import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, PHIEN, TRANG_DE, json, lang, loi, matMang, mayCoDe, treo, trinhDuyet } from './trinh-duyet-gia.mjs';

const LAM_MOI = 'POST /api/v1/auth/refresh';
const DANG_XUAT = 'POST /api/v1/auth/logout';
const HET_HAN = loi(401, 'auth.token_het_han', 'Phiên đăng nhập đã hết hạn.');
const PHIEN_MOI = { ...PHIEN, accessToken: 't2', refreshToken: 'r2' };

const chiNhanTokenMoi = ({ headers }) => (headers.Authorization === 'Bearer t2' ? { on: true } : HET_HAN.clone());

async function tabTrangThai(may) {
    const trang = await may.tra('GET /api/v1/status', {}).mo('/trang-thai.html');
    return { trang, ...(await trang.nap('api.js')) };
}

test('MP-01 · ba yêu cầu cùng lúc gặp phiên hết hạn: chỉ làm mới một lần, cả ba đều xong', async () => {
    for (const webLocks of [true, false]) {
        const may = trinhDuyet({ webLocks }).tra('GET /x', chiNhanTokenMoi).tra(LAM_MOI, PHIEN_MOI);
        const { goi } = await tabTrangThai(may);
        assert.deepEqual(await Promise.all([goi('/x'), goi('/x'), goi('/x')]), [{ on: true }, { on: true }, { on: true }]);
        assert.equal(may.daGui(LAM_MOI).length, 1, `Web Locks: ${webLocks}`);
    }
});

test('MP-02 · hai tab cùng gặp phiên hết hạn: chung một lần làm mới, không tab nào bị đá ra', async () => {
    const may = trinhDuyet().tra('GET /x', chiNhanTokenMoi)
        .tra(LAM_MOI, PHIEN_MOI, loi(401, 'identity.phien_khong_hop_le', 'Token đã dùng.'));
    const tab1 = await tabTrangThai(may);
    const tab2 = await tabTrangThai(may);
    assert.deepEqual(await Promise.all([tab1.goi('/x'), tab2.goi('/x')]), [{ on: true }, { on: true }]);
    assert.equal(may.daGui(LAM_MOI).length, 1);
    assert.equal(may.phien().refreshToken, 'r2');
});

test('MP-03 · làm mới xong vẫn bị từ chối: dừng lại và báo lỗi, không lặp mãi', async () => {
    const may = trinhDuyet().tra('GET /x', HET_HAN).tra(LAM_MOI, PHIEN_MOI);
    const { goi } = await tabTrangThai(may);
    await assert.rejects(goi('/x'), { status: 401, code: 'auth.token_het_han' });
    assert.equal(may.daGui('GET /x').length, 2);
    assert.equal(may.daGui(LAM_MOI).length, 1);
});

test('MP-04 · bị từ chối vì lý do khác hết hạn: không đụng tới refresh token', async () => {
    for (const [ma, code, cau] of [[403, 'auth.khong_du_quyen', 'Không đủ quyền.'], [401, 'auth.chua_dang_nhap', 'Cần đăng nhập.']]) {
        const may = trinhDuyet().tra('GET /x', loi(ma, code, cau));
        const { goi } = await tabTrangThai(may);
        await assert.rejects(goi('/x'), { status: ma, message: cau });
        assert.equal(may.phien().refreshToken, 'r1');
    }
});

test('MP-05 · tài khoản bị khoá giữa giờ: làm mới bị từ chối thì phiên bị xoá, câu báo là của máy chủ', async () => {
    const may = trinhDuyet().tra('GET /x', HET_HAN).tra(LAM_MOI, loi(401, 'identity.phien_khong_hop_le', 'x'));
    const { goi } = await tabTrangThai(may);
    await assert.rejects(goi('/x'), { status: 401, message: 'Phiên đăng nhập đã hết hạn.' });
    assert.equal(may.phien(), null);
});

test('MP-05b · câu trả lời đổi phiên không về: trang mở sau đổi tiếp ngay, dù nó chỉ gọi đường công khai', async () => {
    const may = trinhDuyet().tra('GET /x', HET_HAN).tra(LAM_MOI, matMang, PHIEN_MOI);
    const { goi } = await tabTrangThai(may);
    await assert.rejects(goi('/x'), TypeError);
    await tabTrangThai(may);
    assert.deepEqual(may.daGui(LAM_MOI).map((y) => y.body.refreshToken), ['r1', 'r1']);
    assert.equal(may.phien().refreshToken, 'r2');
    await tabTrangThai(may);
    assert.equal(may.daGui(LAM_MOI).length, 2, 'đổi xong rồi thì trang mở sau không đổi nữa');
});

test('MP-05c · mở thêm tab đúng lúc tab kia đang đổi phiên: tab mới chờ, không đổi thêm lần nữa', async () => {
    const cham = treo();
    const may = trinhDuyet().tra('GET /x', chiNhanTokenMoi)
        .tra(LAM_MOI, cham.traLoi, loi(401, 'identity.phien_bi_dung_lai', 'x'));
    const { goi } = await tabTrangThai(may);
    const dangCho = goi('/x');
    await lang();
    await tabTrangThai(may);
    cham.xong(PHIEN_MOI);
    assert.deepEqual(await dangCho, { on: true });
    await lang();
    assert.equal(may.daGui(LAM_MOI).length, 1);
    assert.equal(may.phien().refreshToken, 'r2');
});

const nutRa = (trang) => trang.document.body.querySelector('header').children.at(-1).children.at(-1);

test('MP-06 · đăng xuất: báo máy chủ thu hồi, xoá phiên, về trang chủ; máy chủ hỏng vẫn ra được', async () => {
    for (const traLoi of [new Response(null, { status: 204 }), matMang]) {
        const may = mayCoDe().tra(DANG_XUAT, traLoi);
        const trang = await may.mo(TRANG_DE);
        await trang.bam(nutRa(trang));
        assert.deepEqual(may.daGui(DANG_XUAT)[0].body, { refreshToken: 'r1' });
        assert.equal(may.phien(), null);
        assert.equal(trang.den, '/');
    }
});

test('MP-07 · thanh trên cùng: thí sinh thấy tên mình, không thấy mục của người ra đề và ADMIN', async () => {
    const trang = await mayCoDe().mo(TRANG_DE);
    const [, nav, phien] = trang.document.body.querySelector('header').children;
    assert.deepEqual(nav.children.map((a) => a.textContent), ['Đề bài', 'Kỳ thi', 'Bài nộp của tôi', 'Trạng thái']);
    assert.equal(phien.children[0].textContent, 'thi-sinh');
    const khach = await mayCoDe({ phien: null }).mo(TRANG_DE);
    assert.deepEqual(khach.document.body.querySelector('header').children[1].children.map((a) => a.textContent),
        ['Đề bài', 'Kỳ thi', 'Trạng thái']);
});

test('MP-08 · đang chờ làm mới phiên mà bấm nộp thêm lần nữa: vẫn chỉ một bài', async () => {
    const cham = treo();
    const may = mayCoDe().tra('POST /api/v1/submissions', HET_HAN, json({ submissionId: 90, status: 'QUEUED' }, 202))
        .tra(LAM_MOI, cham.traLoi);
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', 'int main(){}');
    await trang.bam('nop');
    await trang.bam('nop');
    cham.xong(json(PHIEN_MOI));
    await lang();
    assert.equal(may.daGui('POST /api/v1/submissions').length, 2);
    assert.equal(trang.den, '/submission.html?id=90');
});

test('MP-21 · lâu ngày quay lại, phiên đã mất hẳn: trang công khai vẫn mở được như khách, không bị câu "hết hạn" chặn', async () => {
    const DS_DE = 'GET /api/v1/problems';
    const may = trinhDuyet().tra(DS_DE, HET_HAN, { items: [MAU.dongDe], nextCursor: null })
        .tra(LAM_MOI, loi(401, 'identity.phien_khong_hop_le', 'x'));
    const trang = await may.mo('/index.html');
    assert.equal(trang.dong('bang').length, 1);
    assert.equal(trang.chu('thong-bao'), '');
    assert.deepEqual(may.daGui(DS_DE).map((y) => y.headers.Authorization), ['Bearer t1', undefined]);
    assert.equal(may.phien(), null);
});
