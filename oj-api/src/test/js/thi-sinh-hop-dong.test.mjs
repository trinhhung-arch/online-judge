// Hợp đồng giữa trang và API: trường nào trang đọc, và mỗi phút trang gọi bao nhiêu lần.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import {
    CAC_TRANG, MAU, PHIEN, TRANG_DE, baiNop, loi, luongGia, mayDuDuLieu, troi,
} from './trinh-duyet-gia.mjs';

const MOT = 'x'.repeat(12);
const TRANG_KY_THI = '/contest.html?slug=thi-thu';
const TRANG_BAI = '/submission.html?id=77';

const VIEC = {
    [TRANG_DE]: async (trang) => { await trang.go('ma-nguon', 'int main(){}'); await trang.bam('nop'); },
    '/login.html': (trang) => trang.guiForm('form-dang-nhap', { dinhDanh: 'thi-sinh', password: MOT }),
    '/ho-so.html': async (trang) => {
        await trang.guiForm('form-hai-lop-bat', { password: MOT });
        await trang.guiForm('form-hai-lop-xac-nhan', { ma: '123456' });
    },
};

test('HD-04 · trang chỉ đọc trường có trong mẫu; mẫu thì HopDongTrangThiSinhIT đối chiếu với máy chủ thật', async (t) => {
    const thieu = new Set();
    const soi = (v, duong) => (v && typeof v === 'object' ? new Proxy(v, {
        get(o, k, nhan) {
            if (typeof k === 'string' && !(k in o) && !['then', 'toJSON'].includes(k)) thieu.add(`${duong}.${k}`);
            return soi(Reflect.get(o, k, nhan), `${duong}.${k}`);
        },
    }) : v);
    let dangMo;
    t.mock.method(Response.prototype, 'json', async function () { return soi(JSON.parse(await this.text()), dangMo); });
    for (dangMo of CAC_TRANG) {
        const may = mayDuDuLieu().tra('POST /api/v1/auth/login', PHIEN)
            .tra('POST /api/v1/me/2fa/bat-dau', MAU.haiLopKhoa).tra('POST /api/v1/me/2fa/xac-nhan', MAU.haiLopMa);
        const trang = await may.mo(dangMo);
        await VIEC[dangMo]?.(trang);
    }
    assert.deepEqual([...thieu], []);
});

const TRAN = Number(readFileSync(new URL('../../main/resources/application.yml', import.meta.url), 'utf8')
    .match(/OJ_API_RATE_LIMIT_USER:(\d+)/)[1]);

// Tổng số yêu cầu trong một phút, khi mỗi trang mở từng ấy tab và bài số 77 chưa chấm xong.
async function motPhut(soTab, luongMo) {
    let tong = 0;
    for (const [diaChi, tab] of Object.entries(soTab)) {
        const may = mayDuDuLieu().tra('GET /api/v1/submissions/77', baiNop());
        for (const bang of ['submissions/77', 'contests/5/standings']) {
            may.tra(`GET /api/v1/${bang}/stream`, luongMo ? luongGia().traLoi : loi(503, 'x', 'x'));
        }
        await may.mo(diaChi);
        await troi(60_000);
        tong += tab * may.daGoi.length;
    }
    return tong;
}

test('NG-01 · phút bận nhất của một thí sinh: xem bảng, đọc 8 đề, nộp 6 bài, xem lịch sử 3 lần, vẫn dưới trần', async () => {
    const tong = 6 + await motPhut({ [TRANG_KY_THI]: 1, [TRANG_DE]: 8, [TRANG_BAI]: 6, '/bai-nop.html': 3 }, true);
    assert.ok(tong <= TRAN, `${tong} yêu cầu, trần ${TRAN}`);
});

test('NG-02 · mạng của trường chặn luồng trực tiếp nên trang phải hỏi lại liên tục: hai bài cùng chờ cả phút vẫn dưới trần', async () => {
    const tong = 2 + await motPhut({ [TRANG_KY_THI]: 1, [TRANG_DE]: 4, [TRANG_BAI]: 2, '/bai-nop.html': 1 }, false);
    assert.ok(tong <= TRAN, `${tong} yêu cầu, trần ${TRAN}`);
});
