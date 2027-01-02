import assert from 'node:assert/strict';
import { beforeEach, test } from 'node:test';
import { dangNhap, id, json, moTrang, nut, troi } from './trang-gia.mjs';

let luot = 0;
let viec;       // việc nền mà máy chủ giả đang giữ
let traLoiBam;
let daGoi;

// `contest.js?luot=n`: mỗi lượt là một trang vừa mở.
async function moKyThi(trangThai, role = 'ADMIN') {
    dangNhap(role);
    daGoi = [];
    traLoiBam = () => json({ jobId: 7 }, 202);
    await moTrang(`contest.js?luot=${++luot}`, '/contest.html?slug=k1', async (url, { method = 'GET' }) => {
        daGoi.push(`${method} ${url}`);
        if (url.endsWith('/standings/rebuild')) return traLoiBam();
        if (url.includes('/jobs/')) return json(viec);
        if (!url.endsWith('/contests/k1')) return json({ top: [], format: 'ICPC', dongBang: false });
        const gio = new Date().toISOString();
        return json({ id: 1, title: 'Kỳ thi', format: 'ICPC', bayGio: gio, startsAt: gio, endsAt: gio, trangThai, cacDe: [] });
    });
}
const bam = () => id('dung-lai').ban('click');
const soLan = (dau) => daGoi.filter((g) => g.startsWith(dau)).length;
const tienDo = () => id('tien-do-dung-lai');
// Từng nhịp một: lượt hỏi sau chỉ được hẹn khi lượt trước đã có trả lời.
async function qua(giay) { for (let i = 0; i < giay; i++) await troi(1000); }
beforeEach(() => { viec = { id: 7, status: 'RUNNING', doneItems: 40, suKien: [] }; });

test('★ DS-27 · kỳ thi đã kết thúc: ADMIN bấm nút, thấy tiến độ cho tới khi xong', async () => {
    await moKyThi('DA_KET_THUC');
    assert.deepEqual([id('khu-cong-bo').hidden, id('khu-dung-lai').hidden], [false, false]);

    await bam();
    await troi(0);
    assert.equal(soLan('POST /api/v1/contests/1/standings/rebuild'), 1);
    assert.ok(nut('Việc #7 · Đang chạy', tienDo()));
    assert.equal(id('dung-lai').disabled, false);

    viec = { ...viec, status: 'DONE' };
    await troi(1000);
    assert.ok(nut('Việc #7 · Xong', tienDo()));
    const daHoi = soLan('GET /api/v1/jobs/7');
    await qua(20);
    assert.equal(soLan('GET /api/v1/jobs/7'), daHoi, 'xong rồi thì thôi hỏi');
});

test('không đồng ý ở câu hỏi lại thì không gửi gì', async () => {
    await moKyThi('DA_KET_THUC');
    let cauHoi;
    globalThis.confirm = (cau) => { cauHoi = cau; return false; };
    await bam();
    assert.match(cauHoi, /thứ hạng có thể khác/);
    assert.equal(soLan('POST'), 0);
});

test('bấm lần nữa khi việc cũ còn chạy: hiện lý do máy chủ từ chối, vẫn theo dõi việc cũ', async () => {
    await moKyThi('DA_KET_THUC');
    await bam();
    const cau = 'Đã có một công việc cùng loại đang chạy cho đối tượng này. Chờ nó xong rồi thử lại.';
    traLoiBam = () => json({ code: 'job.dang_chay', message: cau }, 409);
    await bam();
    assert.equal(id('thong-bao').textContent, cau);
    assert.equal(id('dung-lai').disabled, false);
    const cu = soLan('GET /api/v1/jobs/7');
    await qua(20);
    assert.ok(soLan('GET /api/v1/jobs/7') > cu);
});

test('việc cũ vừa xong ở máy chủ mà trang chưa hỏi lại, bấm lần nữa: chỉ theo dõi việc mới', async () => {
    await moKyThi('DA_KET_THUC');
    await bam();
    traLoiBam = () => json({ jobId: 8 }, 202);
    await bam();
    const cu = soLan('GET /api/v1/jobs/7');
    await qua(20);
    assert.equal(soLan('GET /api/v1/jobs/7'), cu);
    assert.ok(soLan('GET /api/v1/jobs/8') > 1);
});

test('UI-25 · việc dựng lại tạm nghỉ, hỏng hay bị huỷ: hiện trạng thái kèm lý do; tạm nghỉ thì theo dõi tiếp, hai trạng thái kia thì thôi', async () => {
    const lyDo = 'Đề A còn bài của kỳ thi chưa chấm lại.';
    for (const [status, nhan, conHoi] of [['PAUSED', 'Tạm nghỉ — sẽ tự chạy tiếp', true],
        ['FAILED', 'Thất bại', false], ['CANCELLED', 'Đã huỷ', false]]) {
        await moKyThi('DA_KET_THUC');
        viec = { ...viec, status, errorMessage: lyDo };
        await bam();
        await troi(0);
        assert.ok(nut(`Việc #7 · ${nhan}`, tienDo()), status);
        assert.ok(nut(lyDo, tienDo()), status);
        const daHoi = soLan('GET /api/v1/jobs/7');
        await qua(20);
        assert.equal(soLan('GET /api/v1/jobs/7') > daHoi, conHoi, status);
    }
});

test('kỳ thi chưa kết thúc thì không có nút; người không phải ADMIN thì không thấy cả khu', async () => {
    for (const trangThai of ['SAP_DIEN_RA', 'DANG_CHAY']) {
        await moKyThi(trangThai);
        assert.equal(id('khu-dung-lai').hidden, true, trangThai);
    }
    for (const role of ['USER', 'SETTER']) {
        await moKyThi('DA_KET_THUC', role);
        assert.equal(id('khu-cong-bo').hidden, true, role);
    }
});
