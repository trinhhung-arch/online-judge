import { goi, LoiApi, phien } from './api.js';
import { veThanh, bao, chu, thamSo, canDangNhap } from './khung.js';
import { gan } from './editor.js';
import * as nhap from './nhap.js';
import { DUONG } from './duong-dan.js';

veThanh();

const o = document.getElementById('thong-bao');
const tieuDe = document.getElementById('tieu-de');
const chonNgonNgu = document.getElementById('ngon-ngu');
const nutNop = document.getElementById('nop');
const demNguoc = document.getElementById('dem-nguoc');
const chonTep = document.getElementById('tep');
const baoTep = document.getElementById('bao-tep');
const code = thamSo('code');

let de = null;
let soan = null;

async function taiDe() {
    de = await goi(DUONG.de.theoMa(code));
    document.title = `${de.code} · ${de.title}`;
    tieuDe.textContent = `${de.code} · ${de.title}`;
    document.getElementById('gioi-han').textContent =
        `Giới hạn: ${de.timeLimitMs} ms · ${Math.round(de.memoryLimitKb / 1024)} MB`;

    const khung = document.getElementById('de-bai');
    khung.innerHTML = de.statementHtml;

    if (window.renderMathInElement) {
        window.renderMathInElement(khung, {
            delimiters: [
                { left: '$$', right: '$$', display: true },
                { left: '$', right: '$', display: false },
            ],
            throwOnError: false,
        });
    }
}

const NHIP_HOI_BAO_TRI_MS = 10_000;

// Đã khoá nút thì hỏi lại tới khi hết bảo trì, kể cả lúc máy chủ đang khởi động lại và không trả lời.
async function kiemBaoTri(dangKhoa = false) {
    let nhanBai = !dangKhoa;
    try {
        nhanBai = (await goi(DUONG.trangThai)).dangNhanBai;
    } catch {
    }
    if (!nhanBai) {
        nutNop.disabled = true;
        if (!dangKhoa) {
            demNguoc.textContent = 'Hệ thống đang bảo trì, tạm ngừng nhận bài nộp. '
                + 'Mã nguồn của bạn vẫn được giữ trong trình duyệt.';
        }
        setTimeout(kiemBaoTri, NHIP_HOI_BAO_TRI_MS, true);
    } else if (dangKhoa) {
        nutNop.disabled = !chonNgonNgu.value;
        demNguoc.textContent = 'Hệ thống đã nhận bài trở lại.';
    }
}

// Trả về mã các ngôn ngữ, ngôn ngữ ưa dùng trong hồ sơ đứng đầu.
async function taiNgonNgu() {
    const [ds, hoSo] = await Promise.all([
        goi(DUONG.ngonNgu), phien() && goi(DUONG.toi.hoSo).catch(() => null)]);
    for (const l of ds) {
        const opt = chu('option', `${l.displayName} — ${l.versionLabel}`);
        opt.value = l.code;
        chonNgonNgu.append(opt);
    }
    if (!ds.length) bao(o, 'Hệ thống chưa bật ngôn ngữ chấm nào.', 'loi');
    const uaDung = ds.filter((l) => l.id === hoSo?.preferredLanguageId);
    return [...uaDung, ...ds].map((l) => l.code);
}

// Ngôn ngữ của mã đang nằm trong khung soạn; ô chọn đổi trước, khung soạn đổi sau.
let ngonNguDangSoan = null;
const luuNhap = nhap.hoanLai(() => {
    const duoc = nhap.luu(de.code, ngonNguDangSoan, soan.doc());
    const nhan = document.getElementById('trang-thai-nhap');
    nhan.className = duoc ? 'goi-y' : 'goi-y loi';
    nhan.textContent = duoc
        ? 'Nháp đã lưu trong trình duyệt này, và bị xoá khi bạn đăng xuất.'
        : 'Trình duyệt không lưu được nháp. Chép mã ra chỗ khác trước khi đóng trang.';
});

async function dungTrinhSoan(cacMa) {
    chonNgonNgu.value = nhap.ngonNguChonSan(de.code, cacMa);
    chonNgonNgu.addEventListener('change', () => nhap.nhoNgonNgu(de.code, chonNgonNgu.value));

    soan = await gan(
        document.getElementById('khung-soan'),
        document.getElementById('ma-nguon'),
        { onThayDoi: luuNhap.sau, ngonNguBanDau: chonNgonNgu.value });
    ngonNguDangSoan = chonNgonNgu.value;
    soan.dat(nhap.doc(de.code, ngonNguDangSoan));

    chonNgonNgu.addEventListener('change', () => {
        luuNhap.ngay();
        ngonNguDangSoan = chonNgonNgu.value;
        soan.doiNgonNgu(ngonNguDangSoan);
        soan.dat(nhap.doc(de.code, ngonNguDangSoan));
    });
    window.addEventListener('pagehide', luuNhap.ngay);
}

function demNguocLai(giay) {
    nutNop.disabled = true;
    let conLai = giay;
    const nhip = setInterval(() => {
        demNguoc.textContent = conLai > 0 ? `Nộp lại được sau ${conLai} giây.` : '';
        if (conLai-- <= 0) {
            clearInterval(nhip);
            nutNop.disabled = false;
        }
    }, 1000);
    demNguoc.textContent = `Nộp lại được sau ${conLai} giây.`;
}

async function nop() {
    if (!canDangNhap()) return;
    const ma = soan.doc();
    if (!ma.trim()) {
        bao(o, 'Chưa có mã nguồn nào để nộp.', 'loi');
        return;
    }
    if (new Blob([ma]).size > TRAN_MA_NGUON) {
        bao(o, 'Mã nguồn lớn hơn 64KB.', 'loi');
        return;
    }
    nutNop.disabled = true;
    demNguoc.textContent = '';
    bao(o, 'Đang gửi…');
    try {
        const kq = await goi(DUONG.baiNop.nop, {
            method: 'POST',
            body: { problemId: de.problemId, languageCode: chonNgonNgu.value, source: ma },
        });
        location.href = `/submission.html?id=${kq.submissionId}`;
        window.addEventListener('pagehide', () => {
            bao(o, '');
            nutNop.disabled = false;
        }, { once: true });
    } catch (e) {
        // Lỗi không có mã là máy chủ chưa trả lời: rớt mạng hay cổng mạng hỏng, không rõ bài đã tới nơi chưa.
        const xemLai = 'Xem "Bài nộp của tôi" trước khi nộp lại.';
        const lyDo = !(e instanceof LoiApi && e.code) ? `Mất kết nối khi gửi, bài có thể đã được nhận. ${xemLai}`
            : e.code === 'internal.error' ? `${e.message} Bài có thể chưa được nhận. ${xemLai}` : e.message;
        bao(o, lyDo, 'loi');
        if (e instanceof LoiApi && e.status === 429 && e.code !== 'submission.qua_nhieu_bai_cho') {
            demNguocLai(Number(e.retryAfter) || 10);
        } else {
            demNguoc.textContent = lyDo;
            nutNop.disabled = false;
        }
    }
}

const TRAN_MA_NGUON = 65536;

async function docTep() {
    const tep = chonTep.files[0];
    chonTep.value = '';
    if (!tep.size || tep.size > TRAN_MA_NGUON) {
        bao(baoTep, `${tep.name} ${tep.size ? 'lớn hơn 64KB' : 'là tệp trống'}.`, 'loi');
        return;
    }
    bao(baoTep, `Đang đọc ${tep.name}…`);
    let ma;
    try {
        ma = new TextDecoder('utf-8', { fatal: true }).decode(await tep.arrayBuffer());
    } catch {
        bao(baoTep, `Không đọc được ${tep.name}. Tệp phải là văn bản UTF-8. `
            + 'Lưu lại tệp ở dạng UTF-8, hoặc dán mã vào khung soạn.', 'loi');
        return;
    }
    if (soan.doc().trim()
        && !confirm(`Thay mã trong khung soạn bằng nội dung ${tep.name}? Mã đang có sẽ mất.`)) {
        bao(baoTep, 'Giữ nguyên mã trong khung soạn.');
        return;
    }
    soan.dat(ma);
    luuNhap.sau();
    bao(baoTep, `Đã đưa ${tep.name} vào khung soạn. Xem lại ngôn ngữ và mã rồi bấm "Nộp bài".`);
}

nutNop.addEventListener('click', nop);
chonTep.addEventListener('change', docTep);

function khongMoDuoc(cau) {
    bao(o, cau, 'loi');
    if (!de) tieuDe.textContent = 'Không mở được đề bài';
}

(async () => {
    if (!code) {
        khongMoDuoc('Thiếu mã đề trên đường dẫn.');
        return;
    }
    try {
        const [, cacMa] = await Promise.all([taiDe(), taiNgonNgu()]);
        await dungTrinhSoan(cacMa);
        nutNop.disabled = !chonNgonNgu.value;
        chonTep.disabled = false;
        await kiemBaoTri();
    } catch (e) {
        khongMoDuoc(e instanceof LoiApi ? e.message : 'Không tải được đề bài.');
    }
})();
