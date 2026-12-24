import { goi, LoiApi, accessToken, damBaoPhienConHan, phien } from './api.js';
import { chu, bao } from './khung.js';
import { DUONG } from './duong-dan.js';
import { moLuong } from './sse.js';

const NHIP_POLL_MS = 10_000;
const CHO_NOI_LAI_MS = 2000;

export function gan(contestId, { o }) {
    const than = document.getElementById('bang-xep-hang');
    const khuDongBang = document.getElementById('bang-dong-bang');
    const nguon = document.getElementById('nguon-bang');

    let dongLuong = null;
    let hen = null;
    const toiLaAi = phien()?.userId ?? null;

    function penalty(d, theThuc) {
        if (theThuc === 'IOI' || !d.soBaiDat) return '—';
        return `${Math.round(d.penaltyGiay / 60)} phút`;
    }

    function veDong(d, theThuc) {
        const tr = chu('tr');
        const laToi = toiLaAi !== null && d.userId === toiLaAi;

        tr.append(chu('td', d.hang ?? '—'));

        const oTen = chu('td');
        oTen.append(chu('span', d.displayName || d.handle));
        if (laToi) {
            oTen.append(chu('span', ' — bạn', 'goi-y'));
            tr.setAttribute('aria-current', 'true');
        }
        tr.append(oTen);

        tr.append(chu('td', d.soBaiDat));
        tr.append(chu('td', d.tongDiem));
        tr.append(chu('td', penalty(d, theThuc)));

        tr.append(chu('td', d.soBaiChoSauFreeze || '—'));
        return tr;
    }

    function dongNgat() {
        const tr = chu('tr');
        const o = chu('td', '…');
        o.colSpan = 6;
        tr.append(o);
        return tr;
    }

    function ve(b) {
        khuDongBang.hidden = !b.dongBang;
        if (b.dongBang) {
            khuDongBang.className = 'thong-bao';
            khuDongBang.textContent =
                'Bảng đã ĐÓNG BĂNG. Đây là bản chụp — các bài nộp sau thời điểm đóng băng '
                + 'không được tính vào thứ hạng hiển thị, nhưng cột "Chờ" cho biết có bao '
                + 'nhiêu bài đang đợi.';
        }

        const cac = [...b.top];
        const coTrongTop = (d) => cac.some((t) => t.userId === d.userId);
        const quanh = (b.quanhToi ?? []).filter((d) => !coTrongTop(d));
        if (quanh.length) {
            if (quanh[0].hang > cac.length + 1) cac.push(null);
            cac.push(...quanh);
        } else if (b.cuaToi && !coTrongTop(b.cuaToi)) {
            cac.push(b.cuaToi);
        }
        than.replaceChildren(...cac.map((d) => (d ? veDong(d, b.format) : dongNgat())));

        if (!cac.length) {
            const tr = chu('tr');
            tr.append(chu('td', 'Chưa có ai ghi điểm.'));
            than.append(tr);
        }
    }

    let loiDaBao = '';

    function baoLoi(cau) {
        if (o.textContent && o.textContent !== loiDaBao) return;
        loiDaBao = cau;
        bao(o, cau, 'loi');
    }

    async function taiRest(imLang = false) {
        try {
            ve(await goi(DUONG.kyThi.bangXepHang(contestId)));
            baoLoi('');
            return true;
        } catch (e) {
            if (!imLang) baoLoi(e instanceof LoiApi ? e.message : 'Không tải được bảng xếp hạng.');
            return false;
        }
    }

    function hoiLai(lyDo) {
        nguon.textContent = `Cập nhật mỗi ${NHIP_POLL_MS / 1000} giây (${lyDo}).`;
        hen = setTimeout(async () => {
            await taiRest(true);
            theoDoi();
        }, NHIP_POLL_MS);
    }

    async function theoDoi() {
        if (accessToken()) await damBaoPhienConHan().catch(() => {});
        if (!accessToken()) {
            hoiLai('bạn chưa đăng nhập');
            return;
        }
        let daNhan = false;
        dongLuong = moLuong(DUONG.kyThi.luongBang(contestId), accessToken(), {
            onSuKien: (_ten, duLieu) => {
                if (!duLieu) return;
                daNhan = true;
                nguon.textContent = 'Cập nhật trực tiếp.';
                ve(duLieu);
            },
            onDut: () => {
                dongLuong = null;
                if (daNhan) hen = setTimeout(theoDoi, CHO_NOI_LAI_MS);
                else hoiLai('chưa mở được luồng trực tiếp');
            },
        });
    }

    const batDau = () => taiRest().then((duoc) => {
        if (duoc) theoDoi();
        else hen = setTimeout(batDau, NHIP_POLL_MS);
    });
    batDau();

    window.addEventListener('pagehide', () => {
        dongLuong?.();
        clearTimeout(hen);
    });

    return { taiLai: () => taiRest(true) };
}
