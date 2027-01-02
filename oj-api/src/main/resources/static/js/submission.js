import { goi, accessToken, LoiApi } from './api.js';
import { veThanh, bao, chu, lienKetDangNhap, thamSo, canDangNhap } from './khung.js';
import { moLuong } from './sse.js';
import { DUONG } from './duong-dan.js';

veThanh();

const id = thamSo('id');
const o = document.getElementById('thong-bao');
const oTrangThai = document.getElementById('trang-thai');
const oVerdict = document.getElementById('verdict');
const oTienDo = document.getElementById('tien-do');
const oGiaiThich = document.getElementById('giai-thich');
const oChiTiet = document.getElementById('chi-tiet');

let dongLuong = null;
let henPoll = null;

const NHAN_TRANG_THAI = {
    QUEUED: 'Đang chờ chấm',
    JUDGING: 'Đang chấm',
    DONE: 'Đã chấm xong',
};

function xong(trangThai) {
    return trangThai === 'DONE';
}

function veTrangThai(e) {
    oTrangThai.textContent = NHAN_TRANG_THAI[e.status] || e.status;
    oVerdict.textContent = e.verdict || '';
    oVerdict.className = `verdict ${e.verdict || 'cho'}`;

    if (e.status === 'JUDGING' && e.totalTests) {
        oTienDo.textContent = `Đã chạy ${e.testsDone}/${e.totalTests} test.`;
    } else if (!xong(e.status)) {
        oTienDo.textContent = 'Chưa có kết quả. Trang tự cập nhật khi chấm xong.';
    } else {
        oTienDo.textContent = '';
    }
}

function hang(nhan, giaTri) {
    const tr = chu('tr');
    const th = chu('th', nhan);
    th.scope = 'row';
    tr.append(th, chu('td', giaTri));
    return tr;
}

function veChiTiet(ct) {
    oGiaiThich.textContent = ct.explanation || '';
    document.getElementById('tinh-cho').textContent = ct.inContest
        ? 'Bài này tính vào kỳ thi.'
        : 'Bài luyện tập, không tính vào kỳ thi nào.';

    const hangs = [];
    hangs.push(hang('Trạng thái', NHAN_TRANG_THAI[ct.status] || ct.status));
    if (ct.verdict) hangs.push(hang('Kết quả', ct.verdict));
    if (ct.score !== null && ct.maxScore !== null) {
        hangs.push(hang('Điểm', `${ct.score} / ${ct.maxScore}`));
    }
    if (ct.timeMs !== null) hangs.push(hang('Thời gian', `${ct.timeMs} ms`));
    if (ct.memoryKb !== null) {
        hangs.push(hang('Bộ nhớ', `${Math.round(ct.memoryKb / 1024)} MB`));
    }
    if (ct.measurementNote) hangs.push(hang('Ghi chú đo', ct.measurementNote));
    if (ct.failedTestOrdinal !== null && ct.failedTestOrdinal !== undefined) {
        hangs.push(hang('Sai từ test', String(ct.failedTestOrdinal)));
    }
    hangs.push(hang('Lần chấm', String(ct.attempt)));
    oChiTiet.replaceChildren(...hangs);

    const khuCompile = document.getElementById('khu-compile');
    if (ct.compileLog) {
        document.getElementById('compile-log').replaceChildren(...noiDongLoi(ct.compileLog));
        khuCompile.hidden = false;
    } else {
        khuCompile.hidden = true;
    }

    document.getElementById('tieu-de').textContent = `Bài nộp #${ct.submissionId}`;
    document.title = `Bài nộp #${ct.submissionId} · Online Judge`;
}

function noiDongLoi(log) {
    return log.split(/(^.*\berror:.*$)/m)
        .map((doan, i) => (i % 2 ? chu('mark', doan) : document.createTextNode(doan)));
}

async function taiChiTiet() {
    const ct = await goi(DUONG.baiNop.theoId(id));
    const dangHien = oTrangThai.textContent;
    // Để yên khi luồng vừa viết "Đã chạy 20/50 test.", hoặc khi câu trả lời cũ về sau tin "chấm xong".
    if (!xong(ct.status) && (dangHien === NHAN_TRANG_THAI.DONE
        || (dongLuong && dangHien === NHAN_TRANG_THAI[ct.status]))) return ct;
    veChiTiet(ct);
    veTrangThai(ct);
    return ct;
}

function ngungTheoDoi() {
    dongLuong?.();
    dongLuong = null;
    clearTimeout(henPoll);
}

async function hoiKetQua() {
    try {
        const ct = await taiChiTiet();
        if (xong(ct.status)) ngungTheoDoi();
        else poll();
    } catch (e) {
        const khongConXem = e instanceof LoiApi && (e.status === 401 || e.status === 404);
        if (!khongConXem) {
            poll();
            return;
        }
        ngungTheoDoi();
        if (e.status === 401) baoHetPhien();
        else khongMoDuoc(e.message);
    }
}

function poll() {
    clearTimeout(henPoll);
    // Luồng còn mở chưa chắc tin còn tới: Redis trục trặc hay mạng giữ gói lại thì trang không hay biết.
    henPoll = setTimeout(hoiKetQua, dongLuong ? 30_000 : 3000);
}

function baoHetPhien() {
    bao(o, 'Bạn không còn đăng nhập. ', 'loi');
    o.append(lienKetDangNhap('Đăng nhập lại để xem kết quả'));
    oTienDo.textContent = '';
}

function khongMoDuoc(cau) {
    bao(o, cau, 'loi');
    oTrangThai.textContent = 'Không mở được bài nộp';
    oTienDo.textContent = '';
    oChiTiet.replaceChildren();
}

function theoDoi() {
    dongLuong = moLuong(DUONG.baiNop.luong(id), accessToken(), {
        onSuKien: (ten, e) => {
            if (!e) return;
            veTrangThai(e);
            if (xong(e.status)) {
                ngungTheoDoi();
                hoiKetQua();
            }
        },
        onDut: () => {
            dongLuong = null;
            poll();
        },
    });
    poll();
}

(async () => {
    if (!id) {
        khongMoDuoc('Thiếu mã bài nộp trên đường dẫn.');
        return;
    }
    if (!canDangNhap()) return;
    try {
        const ct = await taiChiTiet();
        if (!xong(ct.status)) theoDoi();
    } catch (e) {
        khongMoDuoc(e instanceof LoiApi ? e.message : 'Không tải được bài nộp.');
    }
})();

window.addEventListener('pagehide', ngungTheoDoi);
