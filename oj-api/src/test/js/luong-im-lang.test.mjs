import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { MAU, NOP, TRANG_DE, baiNop, lang, luongGia, mayCoDe, trinhDuyet, troi } from './trinh-duyet-gia.mjs';

const BANG = { contestId: 5, format: 'ICPC', dongBang: false, top: [], cuaToi: null, hangCuaToi: null, quanhToi: [] };
const khongTraLoi = ({ signal }) => new Promise((_, hong) => {
    signal?.addEventListener('abort', () => hong(signal.reason));
});
const CAC_TRANG = {
    'bảng xếp hạng': {
        url: '/contest.html?slug=thi-thu', hoi: 'GET /api/v1/contests/5/standings', suKien: BANG,
        may: () => trinhDuyet().tra('GET /api/v1/contests/thi-thu', { ...MAU.kyThi, trangThai: 'DANG_CHAY', cacDe: [] })
            .tra('GET /api/v1/contests/5/standings', BANG).tra('GET /api/v1/me', {}),
    },
    'chi tiết bài nộp': {
        url: '/submission.html?id=77', hoi: 'GET /api/v1/submissions/77', suKien: { submissionId: 77, attempt: 1, status: 'JUDGING' },
        may: () => trinhDuyet().tra('GET /api/v1/submissions/77', baiNop()),
    },
};

for (const [ten, { url, hoi, suKien, may: dung }] of Object.entries(CAC_TRANG)) {
    test(`UI-23 · trang ${ten}: máy chủ nhận yêu cầu mở luồng mà không trả lời → trang vẫn phải hỏi lại, không đứng im`, async () => {
        const may = dung().tra(`${hoi}/stream`, khongTraLoi);
        await may.mo(url);
        await troi(120_000);
        assert.ok(may.daGui(hoi).length > 1, `sau 2 phút chỉ hỏi ${may.daGui(hoi).length} lần`);
    });

    test(`UI-24 · trang ${ten}: luồng im bặt, mất cả nhịp giữ kết nối 15 giây → trang phải nhận ra rồi nối lại hoặc hỏi lại`, async () => {
        const luong = luongGia({ im: true });
        const may = dung().tra(`${hoi}/stream`, luong.traLoi);
        await may.mo(url);
        luong.guiTho(`event:submission\ndata:${JSON.stringify(suKien)}\n\n`);
        await lang();
        await troi(120_000);
        assert.ok(luong.soLanMo > 1 || may.daGui(hoi).length > 1, 'im lặng 2 phút mà không nối lại, không hỏi lại');
    });

    test(`UI-34 · trang ${ten}: mạng chết ngầm, yêu cầu kế tiếp cũng rơi vào kết nối chết → trang bỏ yêu cầu ấy rồi tự nối lại`, async () => {
        const luong = luongGia({ im: true });
        const may = dung().tra(`${hoi}/stream`, luong.traLoi);
        const trang = await may.mo(url);
        luong.guiTho(`event:submission\ndata:${JSON.stringify(suKien)}\n\n`);
        await lang();
        for (const duong of [hoi, 'GET /api/v1/me']) may.tra(duong, khongTraLoi, ...(may.tuyen.get(duong) ?? []));
        await troi(60_000);
        assert.notEqual(trang.o('nguon-bang')?.textContent, 'Cập nhật trực tiếp.', 'đang mất kết nối mà vẫn ghi là trực tiếp');
        const daHoi = may.daGui(hoi).length;
        await troi(60_000);
        assert.ok(luong.soLanMo > 1 || may.daGui(hoi).length > daHoi, 'kẹt mãi ở một yêu cầu không ai trả lời');
    });
}

test('UI-34 · nộp bài mà máy chủ hai phút chưa trả lời: chờ tiếp, không tự cắt rồi báo hỏng một bài có thể đã được nhận', async () => {
    const may = mayCoDe().tra(NOP, khongTraLoi);
    const trang = await may.mo(TRANG_DE);
    await trang.go('ma-nguon', 'int main() {}');
    await trang.bam('nop');
    await troi(120_000);
    assert.equal(trang.chu('thong-bao'), 'Đang gửi…');
    assert.equal(may.daGui(NOP).length, 1);
});

test('UI-24 · hạn im lặng của trang dài ít nhất gấp đôi nhịp giữ kết nối của máy chủ: đổi một bên thì không cắt nhầm luồng đang khoẻ', () => {
    const doc = (tep) => readFileSync(new URL(`../../main/resources/${tep}`, import.meta.url), 'utf8');
    const nhip = Number(/heartbeat: (\d+)s/.exec(doc('application.yml'))[1]);
    const imLang = Number(/IM_LANG_MS = ([\d_]+)/.exec(doc('static/js/sse.js'))[1].replaceAll('_', '')) / 1000;
    assert.ok(imLang >= 2 * nhip, `trang chờ ${imLang} giây, máy chủ gửi mỗi ${nhip} giây`);
});
