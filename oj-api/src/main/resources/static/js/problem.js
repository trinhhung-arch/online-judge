import { goi, LoiApi } from './api.js';
import { veThanh, bao, chu, thamSo, canDangNhap } from './khung.js';
import { gan } from './editor.js';
import * as nhap from './nhap.js';
import { DUONG } from './duong-dan.js';

veThanh();

const o = document.getElementById('thong-bao');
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
    document.getElementById('tieu-de').textContent = `${de.code} · ${de.title}`;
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

async function kiemBaoTri() {
    try {
        const t = await goi(DUONG.trangThai);
        if (t.dangNhanBai) return;

        nutNop.disabled = true;
        demNguoc.textContent = 'Hệ thống đang bảo trì, tạm ngừng nhận bài nộp. '
            + 'Mã nguồn của bạn vẫn được giữ trong trình duyệt.';
    } catch {
    }
}

async function taiNgonNgu() {
    const ds = await goi(DUONG.ngonNgu);
    for (const l of ds) {
        const opt = chu('option', `${l.displayName} — ${l.versionLabel}`);
        opt.value = l.code;
        chonNgonNgu.append(opt);
    }
    if (!ds.length) bao(o, 'Hệ thống chưa bật ngôn ngữ chấm nào.', 'loi');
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

async function dungTrinhSoan() {
    chonNgonNgu.value = nhap.ngonNguChonSan(de.code, Array.from(chonNgonNgu.children, (x) => x.value));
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
        const lyDo = e instanceof LoiApi ? e.message : 'Không gửi được bài nộp.';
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

(async () => {
    if (!code) {
        bao(o, 'Thiếu mã đề trên đường dẫn.', 'loi');
        return;
    }
    try {
        await Promise.all([taiDe(), taiNgonNgu()]);
        await dungTrinhSoan();
        nutNop.disabled = !chonNgonNgu.value;
        chonTep.disabled = false;
        await kiemBaoTri();
    } catch (e) {
        bao(o, e instanceof LoiApi ? e.message : 'Không tải được đề bài.', 'loi');
    }
})();
