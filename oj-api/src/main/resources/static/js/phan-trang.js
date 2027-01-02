import { goi, LoiApi } from './api.js';
import { bao } from './khung.js';

export function taoPhanTrang({ ds, boLoc, veDong, vao, nutThem, o, khiTrong, loiChung }) {
    let cursor = null;
    let loc;
    let luot = 0;

    async function tai(noiTiep = false) {
        const lanNay = ++luot;
        nutThem.disabled = true;

        if (!noiTiep) {
            cursor = null;
            vao.replaceChildren();
        }
        bao(o, '');

        try {
            // "Tải thêm" nối tiếp đúng danh sách đang hiện, kể cả khi ô lọc đã đổi mà chưa bấm lọc.
            if (!noiTiep) loc = boLoc();
            if (cursor) loc.set('cursor', cursor);
            const trang = await goi(`${ds.url}?${loc}`);
            if (lanNay !== luot) return;

            for (const item of trang.items) vao.append(veDong(item));

            cursor = trang.nextCursor || null;

            if (!vao.childElementCount) bao(o, khiTrong);
        } catch (e) {
            if (lanNay === luot) bao(o, e instanceof LoiApi ? e.message : loiChung, 'loi');
        } finally {
            nutThem.hidden = !cursor;
            nutThem.disabled = false;
        }
    }

    nutThem.addEventListener('click', () => tai(true));

    return {
        lamMoi: () => tai(false),
        khoaSize: ds.khoaSize,
    };
}
