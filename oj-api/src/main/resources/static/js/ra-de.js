import { goi, LoiApi } from './api.js';
import { chu, bao, vaiTroItNhat } from './khung.js';
import { khoiDong } from './trang.js';
import { DUONG } from './duong-dan.js';
import { ganTestdata } from './testdata.js';
import { nhoLai, veGanDay as veDsGanDay } from './de-gan-day.js';
import { ganXoaDe } from './xoa-de.js';
import { theoDoi } from './tien-do-job.js';
import { GIAI_THICH_PHAN_HOI, NHAN_TRANG_THAI } from './nhan-de.js';

const o = khoiDong({ doiDangNhap: true });

const form = document.getElementById('form-de');
const khuKyThi = document.getElementById('khu-ky-thi');
const nhanKyThi = document.getElementById('nhan-ky-thi');

const kyThiDich = (() => {
    const v = new URLSearchParams(location.search).get('kyThi');
    return v && /^[0-9]+$/.test(v) ? Number(v) : null;
})();
const slugKyThi = new URLSearchParams(location.search).get('slug');
const tieuDeForm = document.getElementById('tieu-de-form');
const nutLuu = document.getElementById('luu');
const nutXuatBan = document.getElementById('xuat-ban');
const nutGoXuong = document.getElementById('go-xuong');
const khuTestdata = document.getElementById('khu-testdata');
const khuTrangThai = document.getElementById('trang-thai-de');
const canhBaoPhanHoi = document.getElementById('canh-bao-phan-hoi');
const ganDay = document.getElementById('gan-day');
const oChamLai = document.getElementById('tien-do-cham-lai');

let deHienTai = null;
let banGoc = null;      // dấu của bản đang sửa: máy chủ so nó để biết có ai lưu chen vào giữa không
let daLuu = null;       // nội dung form ở lần mở hoặc lưu gần nhất
let dangChamLai = null;

const xoaDe = ganXoaDe({
    o,
    khiXong: () => {
        form.reset();
        datCheDo(null, null, null);
        veGiaiThichPhanHoi();
    },
});

function veTrangThai(id, trangThai) {
    nutXuatBan.hidden = !id || trangThai === 'PUBLISHED';
    nutGoXuong.hidden = !id || trangThai !== 'PUBLISHED';

    khuTrangThai.hidden = !id;
    if (id) {
        khuTrangThai.className = 'thong-bao';
        khuTrangThai.textContent = NHAN_TRANG_THAI[trangThai] || trangThai || '';
    }
}

const chuaLuu = () => JSON.stringify(docTuForm()) !== daLuu;

// Gọi ngay trước lúc ghi đè form, không phải lúc bấm: trong khi chờ máy chủ người ta vẫn gõ tiếp.
function choRoiDi() {
    if (nutLuu.disabled) {
        bao(o, 'Đang lưu. Đợi xong rồi mở đề khác.', 'loi');
        return false;
    }
    return !chuaLuu() || confirm('Bỏ những thay đổi chưa lưu?');
}

function datCheDo(id, code, trangThai, noiDung = docTuForm()) {
    deHienTai = id;
    banGoc = null;
    daLuu = JSON.stringify(noiDung);
    dangChamLai?.dung();
    oChamLai.replaceChildren();
    tieuDeForm.textContent = id ? `Sửa đề #${id}${code ? ` · ${code}` : ''}` : 'Đề mới';
    nutLuu.textContent = id ? 'Lưu thay đổi' : 'Tạo đề';
    khuTestdata.hidden = !id;
    veTrangThai(id, trangThai);
    xoaDe.dat(id, code);
}

function doVaoForm(de) {
    form.code.value = de.code || '';
    form.elements.title.value = de.title || '';
    form.statementMd.value = de.statementMd || '';
    form.timeLimitMs.value = de.timeLimitMs;
    form.memoryLimitKb.value = de.memoryLimitKb;
    form.checkerType.value = de.checkerType || 'token';
    form.checkerEpsilon.value = de.checkerEpsilon ?? '';
    form.allowPublicSolutions.checked = Boolean(de.allowPublicSolutions);
    form.feedbackLevel.value = de.feedbackLevel || 'TEST_INDEX';
    veGiaiThichPhanHoi();
}

function docTuForm() {
    const eps = form.checkerEpsilon.value.trim();
    return {
        code: form.code.value.trim(),
        title: form.elements.title.value.trim(),
        statementMd: form.statementMd.value,
        timeLimitMs: Number(form.timeLimitMs.value),
        memoryLimitKb: Number(form.memoryLimitKb.value),
        checkerType: form.checkerType.value,
        checkerEpsilon: eps === '' ? null : eps,
        feedbackLevel: form.feedbackLevel.value,
        allowPublicSolutions: form.allowPublicSolutions.checked,
    };
}

const docViTri = () => ({ label: form.label.value.trim(), points: Number(form.points.value) });

async function timTrongKyThi(id) {
    if (!slugKyThi) return undefined;   // liên kết mở từ trước chỉ mang ?kyThi=
    const { cacDe } = await goi(DUONG.kyThi.theoSlug(slugKyThi));
    return cacDe.find((d) => d.problemId === id);
}

// Chạy TRƯỚC khi lưu hay xuất bản, để hỏng giữa chừng thì đề vẫn kín. Hỏi lại mỗi lần vì đề có
// thể vừa bị gỡ ở tab khác; không đổi gì thì thôi, mỗi lượt gắn là một dòng trong nhật ký.
async function ganVaoKyThi(id, viTri) {
    const dangCo = await timTrongKyThi(id);
    if (dangCo?.label === viTri.label && dangCo.points === viTri.points) return;
    await goi(DUONG.kyThi.themDe(kyThiDich), { method: 'POST', body: { problemId: id, ...viTri } });
}

function veGiaiThichPhanHoi() {
    canhBaoPhanHoi.textContent = GIAI_THICH_PHAN_HOI[form.feedbackLevel.value] || '';
}

async function moDe(id) {
    bao(o, '');
    try {
        const de = await goi(DUONG.de.soan(id));
        const trongKyThi = kyThiDich === null ? null : await timTrongKyThi(id);
        if (!choRoiDi()) return;
        doVaoForm(de);
        form.label.value = trongKyThi?.label ?? '';
        form.points.value = trongKyThi?.points ?? 100;
        datCheDo(id, de.code, de.status);
        banGoc = de.revision;
        nhoLai(id, de.code);
        veDsGanDay(ganDay, moDe);
        ganTestdata(id, { o });
        bao(o, `Đã mở đề #${id}.${kyThiDich === null || trongKyThi ? ''
            : ' Đề chưa nằm trong kỳ thi: điền nhãn rồi bấm “Lưu thay đổi”.'}`, 'on');
    } catch (e) {
        bao(o, e instanceof LoiApi ? e.message : 'Không mở được đề.', 'loi');
    }
}

async function vuaTao(id, than) {
    datCheDo(id, than.code, 'DRAFT', than);
    nhoLai(id, than.code);
    veDsGanDay(ganDay, moDe);
    ganTestdata(id, { o });
    // Vừa tạo nên chưa ai kịp sửa: bản đọc lại chính là bản vừa gửi.
    banGoc = (await goi(DUONG.de.soan(id)).catch(() => null))?.revision;
}

async function luu(ev) {
    ev.preventDefault();
    nutLuu.disabled = true;
    bao(o, '');
    try {
        const than = docTuForm();
        const viTri = docViTri();
        const id = deHienTai;
        if (id) {
            if (kyThiDich !== null) await ganVaoKyThi(id, viTri);
            let dau;
            await goi(DUONG.de.sua(id), {
                method: 'PUT', body: { ...than, revision: banGoc }, nhanHeader: (h) => { dau = h; },
            });
            banGoc = dau.get('X-Revision');
            daLuu = JSON.stringify(than);
            nhoLai(id, than.code);
            veDsGanDay(ganDay, moDe);
            const viecChamLai = dau.get('X-Rejudge-Job');
            bao(o, (kyThiDich === null ? 'Đã lưu.'
                : `Đã lưu. Đề nằm trong kỳ thi #${kyThiDich} với nhãn ${viTri.label}.`
                    + (nutXuatBan.hidden ? '' : ' Nhớ xuất bản trước giờ mở.'))
                + (viecChamLai ? ' Cách chấm đã đổi nên mọi bài đã nộp đang được chấm lại.' : ''), 'on');
            if (viecChamLai) {
                dangChamLai?.dung();
                dangChamLai = theoDoi(viecChamLai, { vao: oChamLai });
            }
        } else if (kyThiDich !== null) {
            const kq = await goi(DUONG.kyThi.soanDe(kyThiDich), {
                method: 'POST',
                body: { de: than, ...viTri },
            });
            await vuaTao(kq.problemId, than);
            bao(o, `Đã tạo đề #${kq.problemId} và gắn vào kỳ thi với nhãn `
                + `${viTri.label}. Nạp bộ test rồi xuất bản thì thí sinh mới `
                + 'mở được.', 'on');
        } else {
            const kq = await goi(DUONG.de.tao, { method: 'POST', body: than });
            await vuaTao(kq.problemId, than);
            bao(o, `Đã tạo đề #${kq.problemId}. Ghi lại số này — máy chủ không có danh sách `
                + 'bản nháp để tra lại.', 'on');
        }
    } catch (e) {
        bao(o, e instanceof LoiApi ? e.message : 'Không lưu được đề.', 'loi');
    } finally {
        nutLuu.disabled = false;
    }
}

async function doiTrangThai(duongDan, hoi, xong, trangThaiMoi) {
    if (trangThaiMoi === 'PUBLISHED' && chuaLuu()) {
        bao(o, 'Còn thay đổi chưa lưu. Bấm “Lưu thay đổi” trước, rồi hãy xuất bản.', 'loi');
        return;
    }
    if (!confirm(hoi)) return;
    const id = deHienTai;
    bao(o, '');
    try {
        if (trangThaiMoi === 'PUBLISHED' && kyThiDich !== null) await ganVaoKyThi(id, docViTri());
        await goi(duongDan, { method: 'POST' });
        if (id === deHienTai) veTrangThai(id, trangThaiMoi);
        bao(o, xong, 'on');
    } catch (e) {
        bao(o, e instanceof LoiApi ? e.message : 'Không đổi được trạng thái đề.', 'loi');
    }
}

function batCheDoKyThi() {
    if (kyThiDich === null) return;
    khuKyThi.hidden = false;
    form.label.required = true;
    nhanKyThi.textContent = `Bạn đang soạn đề cho kỳ thi #${kyThiDich}. Tạo, lưu hay xuất bản ở đây `
        + 'là đưa đề vào kỳ thi với nhãn và điểm dưới đây, và đề kín tới giờ mở.';
    document.getElementById('tieu-de-form').textContent = 'Đề mới cho kỳ thi';
}

async function moTheoDuongDan() {
    const q = new URLSearchParams(location.search);
    const id = q.get('id');
    if (id && /^[0-9]+$/.test(id)) {
        await moDe(Number(id));
        return;
    }
    const ma = q.get('ma');
    if (!ma) return;
    try {
        const de = await goi(DUONG.de.theoMa(ma));
        await moDe(de.problemId);
    } catch (e) {
        bao(o, e instanceof LoiApi ? e.message
            : `Không mở được đề có mã \u201c${ma}\u201d.`, 'loi');
    }
}

if (o) {
    if (!vaiTroItNhat('SETTER')) {
        bao(o, 'Tài khoản của bạn không có quyền soạn đề. Máy chủ sẽ từ chối mọi thao tác ở '
            + 'trang này.', 'loi');
    }

    veDsGanDay(ganDay, moDe);
    veGiaiThichPhanHoi();
    datCheDo(null, null, null);
    batCheDoKyThi();
    moTheoDuongDan();

    form.addEventListener('submit', luu);
    // Gõ tiếp thì “Đã lưu.” không còn đúng, mà câu báo bám đáy màn hình nên còn che chữ.
    form.addEventListener('input', () => bao(o, ''));
    form.feedbackLevel.addEventListener('change', veGiaiThichPhanHoi);

    document.getElementById('form-mo').addEventListener('submit', (ev) => {
        ev.preventDefault();
        moDe(Number(ev.target.problemId.value));
    });

    document.getElementById('de-moi').addEventListener('click', () => {
        if (!choRoiDi()) return;
        form.reset();
        datCheDo(null, null, null);
        veGiaiThichPhanHoi();
        bao(o, 'Đang soạn một đề mới.', 'on');
    });

    window.addEventListener('beforeunload', (ev) => {
        if (chuaLuu()) ev.preventDefault();
    });

    nutXuatBan.addEventListener('click', () => doiTrangThai(
        DUONG.de.xuatBan(deHienTai),
        kyThiDich === null ? 'Xuất bản đề này? Sau đó mọi người thấy đề và nộp bài được.'
            : 'Xuất bản đề này cho kỳ thi? Thí sinh đọc được từ giờ mở kỳ thi, trước đó đề vẫn kín.',
        'Đã xuất bản.', 'PUBLISHED'));

    nutGoXuong.addEventListener('click', () => doiTrangThai(
        DUONG.de.goXuong(deHienTai),
        'Gỡ đề xuống? Đề sẽ không nhận bài nộp mới nữa. Bài đã nộp giữ nguyên.',
        'Đã gỡ đề xuống.', 'RETIRED'));
}
