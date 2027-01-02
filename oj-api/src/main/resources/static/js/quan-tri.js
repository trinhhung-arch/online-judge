import { goi, LoiApi } from './api.js';
import { chu, bao, vaiTroItNhat } from './khung.js';
import { khoiDong, gio } from './trang.js';
import { DUONG, DS } from './duong-dan.js';
import { taoPhanTrang } from './phan-trang.js';
import { theoDoi } from './tien-do-job.js';

const o = khoiDong({ doiDangNhap: true });

const bangSo = document.getElementById('bang-so');
const capNhatLuc = document.getElementById('cap-nhat-luc');
const oTienDo = document.getElementById('tien-do');
const oBaoTri = document.getElementById('trang-thai-bao-tri');
const oCongTac = document.getElementById('cong-tac');

let dangTheoDoi = null;

const SO_LIEU = [
    ['hangDoiDangCho', 'Đang chờ chấm', (v) => v],
    ['hangDoiDangCham', 'Đang chấm', (v) => v],
    ['rejudgeDangCho', 'Chấm lại đang chờ', (v) => v],
    ['choLauNhatMs', 'Chờ lâu nhất', (v) => `${(v / 1000).toFixed(1)} giây`],
    ['mayChamSong', 'Máy chấm sống', (v) => v],
    ['baiDaCham', 'Đã chấm từ lúc API khởi động', (v) => v],
    ['tiLeIe', 'Tỉ lệ IE từ lúc API khởi động', (v) => `${(v * 100).toFixed(2)}%`],
    ['drift', 'Lệch bảng xếp hạng', (v) => v],
    ['apiP95Ms', 'API p95', (v) => `${Math.round(v)} ms`],
];

function themKyThiLech(oSo, soDongTheoSlug) {
    for (const [slug, soDong] of Object.entries(soDongTheoSlug ?? {})) {
        const link = chu('a', `${slug}: ${soDong} dòng`);
        link.href = `/contest.html?slug=${encodeURIComponent(slug)}`;
        oSo.append(' · ', link);
    }
}

async function taiBangSo() {
    bao(o, '');
    try {
        const so = await goi(DUONG.quanTri.bangDieuKhien);
        bangSo.replaceChildren();
        for (const [khoa, nhan, doc] of SO_LIEU) {
            const v = so[khoa];
            bangSo.append(chu('dt', nhan));
            const oSo = chu('dd', v === null || v === undefined ? '—' : doc(v));
            if (khoa === 'drift') themKyThiLech(oSo, so.kyThiLech);
            bangSo.append(oSo);
        }
        capNhatLuc.textContent = `Số liệu lúc ${gio(new Date().toISOString())}.`;
    } catch (e) {
        bao(o, e instanceof LoiApi ? e.message : 'Không đọc được bảng điều khiển.', 'loi');
    }
}

async function taiBaoTri() {
    try {
        const tt = await goi(DUONG.trangThai);
        oBaoTri.className = tt.dangNhanBai ? 'thong-bao on' : 'thong-bao loi';
        oBaoTri.textContent = tt.dangNhanBai
            ? 'Đang nhận bài bình thường.'
            : 'ĐANG BẢO TRÌ — máy chủ từ chối bài nộp mới. Bài đang chấm vẫn chấm xong.';
    } catch {
        oBaoTri.className = 'thong-bao';
        oBaoTri.textContent = 'Không đọc được trạng thái nhận bài.';
    }
}

function duocPhepDoi(ct, batMoi) {
    if (batMoi) return true;
    return confirm(`Tắt "${ct.moTa}"\n\nĐiều này ảnh hưởng tới mọi người dùng ngay lập tức. `
        + 'Tiếp tục?');
}

async function doiCongTac(ct, batMoi) {
    if (!duocPhepDoi(ct, batMoi)) return;
    bao(o, '');
    try {
        await goi(DUONG.quanTri.datCongTac(ct.khoa), {
            method: 'POST',
            body: { bat: batMoi },
        });
        bao(o, `Đã ${batMoi ? 'bật' : 'tắt'}: ${ct.khoa}.`, batMoi ? 'on' : 'loi');
        await Promise.all([taiCongTac(), taiBaoTri()]);
    } catch (e) {
        bao(o, e instanceof LoiApi ? e.message : 'Không đổi được công tắc.', 'loi');
    }
}

function veCongTac(ct) {
    const khoi = chu('div', null, 'the');

    const tieu = chu('p');
    tieu.append(chu('code', ct.khoa));
    tieu.append(chu('span', ct.bat ? ' · ĐANG BẬT' : ' · ĐANG TẮT',
        ct.bat ? 'verdict AC' : 'verdict WA'));
    khoi.append(tieu);

    khoi.append(chu('p', ct.moTa, 'goi-y'));

    const nut = chu('button', ct.bat ? 'Tắt' : 'Bật', ct.bat ? 'nguy-hiem' : '');
    nut.type = 'button';
    nut.addEventListener('click', () => doiCongTac(ct, !ct.bat));
    khoi.append(nut);

    return khoi;
}

async function taiCongTac() {
    try {
        const ds = await goi(DUONG.quanTri.congTac);
        oCongTac.replaceChildren(...ds.map(veCongTac));
    } catch (e) {
        oCongTac.replaceChildren(chu('p',
            e instanceof LoiApi ? e.message : 'Không đọc được danh sách công tắc.', 'loi'));
    }
}

async function bam(duongDan, than, xong, taiLai) {
    bao(o, '');
    let ketQua = [xong, 'on'];
    try {
        await goi(duongDan, { method: 'POST', ...(than ? { body: than } : {}) });
    } catch (e) {
        ketQua = [e instanceof LoiApi ? e.message : 'Thao tác không thành công.', 'loi'];
    }
    // Tải lại danh sách sẽ xoá vùng thông báo, nên báo kết quả sau cùng.
    await taiLai?.();
    bao(o, ...ketQua);
}

const VAI_TRO = ['USER', 'SETTER', 'ADMIN'];

function veNguoiDung(u) {
    const tr = chu('tr');
    tr.append(chu('td', u.id));
    tr.append(chu('td', u.handle));
    const oTen = chu('td');
    oTen.append(chu('bdi', u.displayName));
    tr.append(oTen);

    const oVaiTro = chu('td');
    const chon = document.createElement('select');
    chon.setAttribute('aria-label', `Vai trò của ${u.handle}`);
    for (const v of VAI_TRO) {
        const opt = document.createElement('option');
        opt.value = v;
        opt.textContent = v;
        opt.selected = v === u.vaiTro;
        chon.append(opt);
    }
    oVaiTro.append(chon);
    tr.append(oVaiTro);

    const hoatDong = u.trangThai === 'ACTIVE';
    tr.append(chu('td', hoatDong ? 'Đang hoạt động' : u.trangThai,
        hoatDong ? 'verdict AC' : 'verdict WA'));

    const oNut = chu('td');
    const hang = chu('div', null, 'hang');

    const datVaiTro = chu('button', 'Đặt vai trò', 'phu');
    datVaiTro.type = 'button';
    datVaiTro.addEventListener('click', () => bam(DUONG.quanTri.vaiTro(u.id),
        { vaiTro: chon.value }, `${u.handle} giờ là ${chon.value}.`, taiNguoiDung));
    hang.append(datVaiTro);

    const doiKhoa = chu('button', hoatDong ? 'Vô hiệu hoá' : 'Cho hoạt động', 'phu');
    doiKhoa.type = 'button';
    doiKhoa.addEventListener('click', () => bam(DUONG.quanTri.hoatDong(u.id),
        { hoatDong: !hoatDong },
        `${u.handle} ${hoatDong ? 'đã bị vô hiệu hoá' : 'đã hoạt động lại'}.`, taiNguoiDung));
    hang.append(doiKhoa);

    const anDanh = chu('button', 'Ẩn danh hoá', 'nguy-hiem');
    anDanh.type = 'button';
    anDanh.addEventListener('click', () => {
        const traLoi = prompt(`Ẩn danh hoá KHÔNG hoàn tác được.\n`
            + `Gõ lại tên đăng nhập "${u.handle}" để xác nhận:`);
        if (traLoi === null) return;
        if (traLoi.trim() !== u.handle) {
            bao(o, 'Tên đăng nhập không khớp. Không làm gì cả.', 'loi');
            return;
        }
        bam(DUONG.quanTri.anDanh(u.id), null, `Đã ẩn danh hoá tài khoản #${u.id}.`,
            taiNguoiDung);
    });
    hang.append(anDanh);

    oNut.append(hang);
    tr.append(oNut);
    return tr;
}

const trangNguoiDung = taoPhanTrang({
    ds: DS.nguoiDung,
    boLoc: () => {
        const q = new URLSearchParams();
        const tim = document.getElementById('tim-nguoi').value.trim();
        if (tim) q.set('tim', tim);
        return q;
    },
    veDong: veNguoiDung,
    vao: document.getElementById('bang-nguoi-dung'),
    nutThem: document.getElementById('them-nguoi'),
    o,
    khiTrong: 'Không có người dùng nào khớp.',
    loiChung: 'Không đọc được danh sách người dùng.',
});

function taiNguoiDung() {
    return trangNguoiDung.lamMoi();
}

if (o) {
    if (!vaiTroItNhat('ADMIN')) {
        bao(o, 'Trang này dành cho ADMIN. Máy chủ sẽ từ chối mọi thao tác ở đây.', 'loi');
    }

    document.getElementById('lam-moi').addEventListener('click', taiBangSo);

    document.getElementById('form-cham-lai').addEventListener('submit', async (ev) => {
        ev.preventDefault();
        const id = Number(ev.target.problemId.value);
        bao(o, '');
        try {
            const kq = await goi(DUONG.quanTri.chamLai(id), { method: 'POST' });
            bao(o, `Đã tạo việc #${kq.jobId}. Nó chạy ở nền, rời trang cũng không dừng.`, 'on');
            dangTheoDoi?.dung();
            dangTheoDoi = theoDoi(kq.jobId, {
                vao: oTienDo,
                khiXong: (job) => bao(o,
                    `Việc #${job.id} kết thúc: ${job.status}.`,
                    job.status === 'DONE' ? 'on' : 'loi'),
            });
        } catch (e) {
            bao(o, e instanceof LoiApi ? e.message : 'Không bắt đầu được việc chấm lại.', 'loi');
        }
    });

    document.getElementById('form-bai-nop').addEventListener('submit', (ev) => {
        ev.preventDefault();
        const id = Number(ev.target.submissionId.value);
        const an = ev.submitter?.value !== 'hien';
        bam(an ? DUONG.quanTri.anBai(id) : DUONG.quanTri.hienBai(id), null,
            an ? `Đã ẩn bài nộp #${id}.` : `Đã hiện lại bài nộp #${id}.`);
    });

    window.addEventListener('pagehide', () => dangTheoDoi?.dung());

    document.getElementById('form-tim-nguoi').addEventListener('submit', (ev) => {
        ev.preventDefault();
        taiNguoiDung();
    });

    taiBangSo();
    taiBaoTri();
    taiCongTac();
    taiNguoiDung();
}
