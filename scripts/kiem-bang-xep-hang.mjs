import { cpSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const day = dirname(fileURLToPath(import.meta.url));
const maThat = resolve(process.argv[2] ?? join(day, '../oj-api/src/main/resources/static/js'));
const tam = mkdtempSync(join(tmpdir(), 'bang-xep-hang-'));
cpSync(maThat, join(tam, 'js'), { recursive: true });
writeFileSync(join(tam, 'package.json'), '{"type":"module"}');
writeFileSync(join(tam, 'js/api.js'), `
export class LoiApi extends Error {}
export const goi = (d) => globalThis.may.goi(d);
export const accessToken = () => globalThis.may.token;
export const phien = () => globalThis.may?.phien ?? null;
export const damBaoPhienConHan = async () => {};
export const dangXuat = async () => {};
export const xoaPhien = () => {};
`);

class PhanTu {
    constructor(the) {
        Object.assign(this, { the, con: [], thuoc: {}, nghe: {}, hidden: false, className: '', chu: '' });
    }
    set textContent(v) { this.chu = String(v); this.con = []; }
    get textContent() { return this.chu + this.con.map((c) => c.textContent).join(''); }
    append(...c) { this.con.push(...c); }
    prepend(...c) { this.con.unshift(...c); }
    replaceChildren(...c) { this.chu = ''; this.con = c; }
    setAttribute(k, v) { this.thuoc[k] = v; }
    addEventListener(t, f) { this.nghe[t] = f; }
}

const theoId = {};
let nghe = {};
let nhip = [];
let luong;
globalThis.document = {
    body: Object.assign(new PhanTu('body'), { querySelector: () => ({ after() {} }) }),
    createElement: (t) => new PhanTu(t),
    getElementById: (id) => theoId[id] ??= new PhanTu(id),
    addEventListener() {}, querySelector: () => null, querySelectorAll: () => [],
};
globalThis.window = { addEventListener: (t, f) => (nghe[t] ??= []).push(f) };
let soLanTaiLai = 0;
globalThis.location = { pathname: '/contest.html', search: '?slug=thi-thu', href: '', reload: () => soLanTaiLai++ };
globalThis.localStorage = { getItem: () => null, setItem() {}, removeItem() {} };
const henGio = (motLan) => (f, ms) => {
    const h = { f, ms, motLan, song: true };
    nhip.push(h);
    return h;
};
const huyHen = (h) => { if (h) h.song = false; };
Object.assign(globalThis, {
    setInterval: henGio(false), setTimeout: henGio(true), clearInterval: huyHen, clearTimeout: huyHen,
});
globalThis.fetch = async (_, { signal }) => {
    const l = { huy: false };
    luong.push(l);
    const body = new ReadableStream({
        start(c) {
            l.c = c;
            signal.addEventListener('abort', () => {
                l.huy = true;
                try { c.error(new Error('abort')); } catch { }
            });
        },
    });
    return { ok: true, body };
};

const { gan } = await import(pathToFileURL(join(tam, 'js/bang-xep-hang.js')));
const ngheLucNap = nghe;

const nghi = (n = 12) => new Promise((xong) => {
    const buoc = () => (n-- > 0 ? setImmediate(buoc) : xong());
    buoc();
});
const dong = (hang, userId, o = {}) => ({
    hang, userId, handle: `h${userId}`, displayName: `Ten ${userId}`, tongDiem: 1,
    penaltyGiay: 60, soBaiDat: 1, soBaiChoSauFreeze: 0, ...o,
});
const bang = (o = {}) => ({
    contestId: 1, format: 'ICPC', dongBang: false, top: [], cuaToi: null, hangCuaToi: null,
    quanhToi: [], ...o,
});
const trenTrang = () => theoId['bang-xep-hang'].con.map((r) => r.con.map((c) => c.textContent));
const chuTrenTrang = () => trenTrang().map((r) => r.join('|'));
const suKien = (b) => `event:standings\ndata:${JSON.stringify(b)}\n\n`;
const gui = (s) => luong.at(-1).c.enqueue(new TextEncoder().encode(s));
// Đồng hồ canh luồng im lặng (sse.js) đi theo luồng, không phải một nhịp hỏi định kỳ.
const nhipSong = () => nhip.filter((h) => h.song && !String(h.f).includes('abort()'));
const luongMo = () => luong.filter((l) => !l.huy);
const soNguon = () => luongMo().length + nhipSong().length;

async function choNhipChay(soVong) {
    for (let i = 0; i < soVong; i++) {
        for (const h of nhipSong()) {
            h.song = !h.motLan;
            h.f();
        }
        await nghi();
    }
}

async function moTrang({ toi = null, dau = bang(), hong = null } = {}) {
    for (const k of Object.keys(theoId)) delete theoId[k];
    [nghe, nhip, luong] = [{}, [], []];
    for (const [k, v] of Object.entries(ngheLucNap)) nghe[k] = [...v];
    const token = toi ? 't' : null;
    globalThis.may = {
        token, hong, dau,
        phien: toi ? { userId: toi, accessToken: token, role: 'USER' } : null,
        async goi() {
            if (this.hong) throw this.hong;
            return structuredClone(this.dau);
        },
    };
    gan(1, { o: document.getElementById('o') });
    await nghi();
}

let dat = 0;
let hong = 0;
function kiem(ten, dung, them = '') {
    dung ? dat++ : hong++;
    console.log(`${dung ? 'ĐẠT ' : 'HỎNG'}  ${ten}${them ? `  → ${them}` : ''}`);
}

await moTrang();
kiem('UI-01 bảng trống: một dòng "Chưa có ai ghi điểm."',
    chuTrenTrang().join() === 'Chưa có ai ghi điểm.');
kiem('UI-40 câu báo bảng trống trải hết sáu cột',
    document.getElementById('bang-xep-hang').con[0].con[0].colSpan === 6);
kiem('UI-02 khách: hỏi lại định kỳ, không mở luồng', nhip.length === 1 && luong.length === 0);
kiem('TT-22 khách hỏi lại thưa, ít nhất 10 giây một lần', nhip[0].ms >= 10_000, `${nhip[0].ms} ms`);

await moTrang({ toi: 2, dau: bang({ top: [dong(1, 1), dong(2, 2)], cuaToi: dong(2, 2) }) });
kiem('UI-03 đã đăng nhập: một luồng, không hỏi định kỳ', luong.length === 1 && !nhipSong().length);
kiem('UI-06 mình trong top: đánh dấu, không lặp dòng',
    chuTrenTrang().length === 2 && chuTrenTrang()[1].includes('— bạn')
    && theoId['bang-xep-hang'].con[1].thuoc['aria-current'] === 'true');

await moTrang({ dau: bang({ top: [dong(1, 1, { penaltyGiay: 1200 }), dong(2, 2, { penaltyGiay: 0 })] }) });
kiem('UI-04 phạt 1200 giây hiện "20 phút"', trenTrang()[0][4] === '20 phút');
kiem('UI-05 đạt bài ở phút 0: cột phạt hiện 0 phút', trenTrang()[1][4] === '0 phút', trenTrang()[1][4]);
await moTrang({ dau: bang({ top: [dong(1, 1, { penaltyGiay: 0, soBaiDat: 0 })] }) });
kiem('UI-20 chưa đạt đề nào: cột phạt là "—"', trenTrang()[0][4] === '—');
await moTrang({ dau: bang({ format: 'IOI', top: [dong(1, 1, { penaltyGiay: 0, tongDiem: 100 })] }) });
kiem('UI-20 IOI không có phạt: cột phạt là "—"', trenTrang()[0][4] === '—', trenTrang()[0][4]);

const top50 = Array.from({ length: 50 }, (_, i) => dong(i + 1, i + 1));
const quanh = (tu, den) => Array.from({ length: den - tu + 1 }, (_, i) => dong(tu + i, tu + i));
await moTrang({ toi: 80, dau: bang({ top: top50, cuaToi: dong(80, 80), quanhToi: quanh(78, 82) }) });
kiem('UI-07 mình hạng 80: 50 dòng, "…", 5 dòng quanh mình',
    chuTrenTrang().length === 56 && chuTrenTrang()[50] === '…' && chuTrenTrang()[53].includes('— bạn'));
await moTrang({ toi: 52, dau: bang({ top: top50, cuaToi: dong(52, 52), quanhToi: quanh(50, 54) }) });
kiem('UI-07 mình hạng 52: liền mạch, không có "…", không lặp hạng 50',
    chuTrenTrang().length === 54 && !chuTrenTrang().includes('…'));
const dongHang = [...top50.slice(0, 47), dong(48, 48), dong(48, 49), dong(48, 50)];
await moTrang({ toi: 52, dau: bang({ top: dongHang, cuaToi: dong(52, 52), quanhToi: quanh(51, 52) }) });
kiem('UI-08 ba người cùng hạng 48 cuối top, rồi hạng 51: không có "…"',
    !chuTrenTrang().includes('…'), trenTrang().slice(47).map((r) => r[0]).join(' '));

await moTrang({ dau: bang({ top: [dong(1, 1, { displayName: '<img src=x onerror=1>' }),
    dong(2, 2, { handle: null, displayName: '[đã xoá #2]' })] }) });
kiem('UI-09 tên chứa thẻ HTML hiện y như chữ', trenTrang()[0][1] === '<img src=x onerror=1> @h1');
kiem('UI-10 người đã ẩn danh hiện "[đã xoá #2]"', trenTrang()[1][1] === '[đã xoá #2]');

await moTrang({ dau: bang({ top: [dong(1, 1, { displayName: 'Trần Khoa' }), dong(2, 2, { displayName: 'Trần Khoa' }),
    dong(3, 3, { displayName: 'h3' }), dong(4, 4, { displayName: null })] }) });
kiem('UI-22 hai người trùng tên: có tên đăng nhập kèm theo để phân biệt',
    trenTrang()[0][1] === 'Trần Khoa @h1' && trenTrang()[1][1] === 'Trần Khoa @h2');
kiem('UI-22 tên trùng với tên đăng nhập hoặc không có tên: không ghi hai lần',
    trenTrang()[2][1] === 'h3' && trenTrang()[3][1] === 'h4');
kiem('UI-21 ô tên được phép ngắt giữa chữ, để tên dài không đẩy cột điểm ra ngoài',
    theoId['bang-xep-hang'].con[0].con[1].className === 'ten'
    && /\.xep-hang \.ten \{[^}]*overflow-wrap: anywhere/.test(readFileSync(join(maThat, '../css/app.css'), 'utf8'))
    && readFileSync(join(maThat, '../contest.html'), 'utf8').includes('<table class="xep-hang">'));
kiem('UI-32, UI-33 tên nằm trong khung riêng: ký tự đảo chiều hay dấu chồng dấu không lan sang tên đăng nhập, sang hàng khác',
    theoId['bang-xep-hang'].con[0].con[1].con[0].the === 'bdi'
    && /^bdi \{ display: inline-block; overflow: clip; \}/m.test(readFileSync(join(maThat, '../css/app.css'), 'utf8')));

await moTrang({ toi: 1, dau: bang({ dongBang: true, dongBangLuc: '2026-12-23T08:17:09Z', top: [dong(1, 1, { soBaiChoSauFreeze: 3 })] }) });
kiem('UI-11 đóng băng: có dải thông báo và cột Chờ = 3',
    !theoId['bang-dong-bang'].hidden && trenTrang()[0][5] === '3');
gui(suKien(bang({ top: [dong(1, 1, { tongDiem: 9 })] })));
await nghi();
kiem('UI-11 công bố qua luồng: dải biến mất, điểm mới hiện ra',
    theoId['bang-dong-bang'].hidden && trenTrang()[0][3] === '9');

const tungByte = new TextEncoder().encode(suKien(bang({ top: [dong(1, 5, { displayName: 'Nguyễn Ất 🏆' })] })));
for (const b of tungByte) luong[0].c.enqueue(new Uint8Array([b]));
await nghi(tungByte.length + 40);
kiem('UI-12 dữ liệu tới từng byte: ghép đúng chữ có dấu và emoji', trenTrang()[0][1] === 'Nguyễn Ất 🏆 @h5');
gui(':ping\n\n');
gui('event:standings\ndata:hỏng{\n\n');
await nghi();
kiem('UI-13 khung giữ kết nối và khung hỏng: bảng giữ nguyên', trenTrang()[0][1] === 'Nguyễn Ất 🏆 @h5');
luong[0].c.close();
luong[0].huy = true;
await nghi();
kiem('UI-14 luồng đứt: vẫn còn nguồn cập nhật', soNguon() > 0);
await choNhipChay(5);
kiem('TT-16 luồng đứt rồi thì trang tự mở lại luồng', luong.length > 1);

await moTrang({ toi: 1 });
nghe.pagehide.forEach((f) => f({ persisted: true }));
await nghi();
kiem('UI-15 rời trang: luồng bị huỷ, không chuyển sang hỏi lại', !luongMo().length && !nhip.some((h) => h.song));
(nghe.pageshow ?? []).forEach((f) => f({ persisted: true }));
await nghi();
kiem('TT-18 bấm Back quay lại trang: bảng chạy tiếp hoặc trang tự tải lại', soNguon() + soLanTaiLai > 0);
await moTrang();
nghe.pagehide.forEach((f) => f({ persisted: false }));
kiem('UI-15 khách rời trang: ngừng hỏi', !nhipSong().length);

await moTrang({ hong: new Error('502') });
kiem('UI-16 lần tải đầu hỏng: có báo lỗi', theoId.o.textContent.includes('Không tải được'));
globalThis.may.hong = null;
await choNhipChay(5);
kiem('UI-16 lần tải đầu hỏng, máy chủ sống lại: trang tự tải lại', chuTrenTrang().length > 0);
kiem('UI-16 tải lại được rồi thì lời báo lỗi biến mất', !theoId.o.textContent, theoId.o.textContent);

await moTrang();
const traLoi = [];
globalThis.may.goi = () => new Promise((r) => traLoi.push(r));
await choNhipChay(2);
traLoi.at(-1)(bang({ top: [dong(1, 1, { tongDiem: 2 })] }));
await nghi();
if (traLoi.length > 1) traLoi[0](bang({ top: [dong(1, 1, { tongDiem: 1 })] }));
await nghi();
kiem('UI-17 hai lượt hỏi về ngược thứ tự: bảng cũ không đè bảng mới', trenTrang()[0]?.[3] === '2');

await moTrang({ toi: 1 });
luongMo().forEach((l) => { l.huy = true; });
globalThis.may.goi = async (duong) => {
    if (duong.includes('/standings')) return bang();
    if (duong.includes('/problems')) return { items: [], problemId: 7 };
    return { id: 1, title: 'Thi thử', format: 'ICPC', trangThai: 'SAP_DIEN_RA', duocSoan: true, cacDe: [] };
};
await import(pathToFileURL(join(tam, 'js/contest.js')));
await nghi(40);
const bieuMau = {
    elements: { code: { value: 'DE-A' } }, label: { value: 'A' }, points: { value: '1' },
    querySelector: () => new PhanTu('button'),
};
for (let i = 0; i < 3; i++) {
    await theoId['form-them-de'].nghe.submit({ preventDefault() {}, target: bieuMau });
    await nghi(40);
}
kiem('UI-19 thêm 3 đề trên trang kỳ thi: vẫn chỉ một nguồn cập nhật bảng',
    // Nhịp còn lại là đồng hồ chờ giờ thi của contest.js, đặt một lần lúc nạp trang.
    theoId['thong-bao'].textContent === 'Đã thêm đề.' && luongMo().length === 1 && nhipSong().length === 1,
    `${luongMo().length} luồng, ${nhipSong().length} nhịp`);

rmSync(tam, { recursive: true, force: true });
console.log(`\nđạt ${dat} · hỏng ${hong}`);
process.exitCode = hong ? 1 : 0;
