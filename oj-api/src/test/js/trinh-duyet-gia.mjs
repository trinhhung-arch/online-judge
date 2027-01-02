// Đủ trình duyệt để chạy trang thật dưới `node --test`: đọc đúng tệp HTML, nạp đúng JS.
// Chỉ mạng, đồng hồ và localStorage là giả. Không bố cục, không CSS.
import assert from 'node:assert/strict';
import { cpSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { afterEach, mock } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';

const TINH = fileURLToPath(new URL('../../main/resources/static/', import.meta.url));
const TAM = mkdtempSync(join(tmpdir(), 'trang-thi-sinh-'));
writeFileSync(join(TAM, 'package.json'), '{"type":"module"}');
process.on('exit', () => rmSync(TAM, { recursive: true, force: true }));

// HopDongTrangThiSinhIT giữ cho API thật trả đúng những trường ghi trong tệp này.
export const MAU = JSON.parse(readFileSync(new URL('mau-tra-loi.json', import.meta.url), 'utf8'));

const THE_RONG = new Set(['br', 'hr', 'img', 'input', 'link', 'meta']);
const nutChu = (s) => ({ textContent: String(s) });

class PhanTu {
    constructor(the) {
        Object.assign(this, { the, con: [], thuoc: {}, nghe: {}, className: '', hidden: false, disabled: false });
    }
    get children() { return this.con.filter((c) => c instanceof PhanTu); }
    get childElementCount() { return this.children.length; }
    get textContent() { return this.con.map((c) => c.textContent).join(''); }
    set textContent(v) { this.con = [nutChu(v)]; }
    get value() {
        if (this.the !== 'select') return this.giaTri ?? '';
        const cac = this.children.map((c) => c.value);
        return (cac.includes(this.giaTri) ? this.giaTri : cac[0]) ?? '';
    }
    set value(v) {
        this.giaTri = String(v);
        // Như trình duyệt thật: chọn mục chưa có trong ô thì không được, mục ấy tới sau cũng không tự được chọn.
        if (this.the === 'select' && this.value !== this.giaTri) this.giaTri = undefined;
    }
    append(...c) { this.con.push(...c); }
    appendChild(c) { this.con.push(c); return c; }
    after(...c) {
        const { con } = [document.body, ...moi(document.body)].find((e) => e.con.includes(this));
        con.splice(con.indexOf(this) + 1, 0, ...c);
    }
    replaceChildren(...c) { this.con = c; }
    insertAdjacentElement(_, c) { this.keBen = c; }
    setAttribute(k, v) { this.thuoc[k] = String(v); }
    removeAttribute(k) { delete this.thuoc[k]; }
    addEventListener(ten, f) { (this.nghe[ten] ??= []).push(f); }
    focus() { document.activeElement = this; }
    querySelector(q) { return tim(this, q)[0] ?? null; }
}

export const moi = (goc) => goc.children.flatMap((c) => [c, ...moi(c)]);

function tim(goc, q) {
    const [, the, lop, thuoc, giaTri] = q.match(/^(\w+)(?:\.([\w-]+))?(?:\[(\w+)=(\w+)\])?$/);
    return moi(goc).filter((e) => e.the === the
        && (!lop || e.className.split(' ').includes(lop)) && (!thuoc || e.thuoc[thuoc] === giaTri));
}

function docHtml(html) {
    const chong = [new PhanTu('goc')];
    for (const [, dong, the, thuoc, chu] of html.matchAll(/<(\/?)([a-z]\w*)([^>]*)>|([^<]+)/gi)) {
        if (chu !== undefined) {
            if (chu.trim()) chong.at(-1).append(nutChu(chu));
        } else if (dong) {
            chong.pop();
        } else {
            const e = new PhanTu(the);
            for (const [, k, v = ''] of thuoc.matchAll(/([\w-]+)(?:="([^"]*)")?/g)) e.thuoc[k] = v;
            Object.assign(e, { hidden: 'hidden' in e.thuoc, disabled: 'disabled' in e.thuoc, className: e.thuoc.class ?? '', pattern: e.thuoc.pattern });
            if ('value' in e.thuoc) e.value = e.thuoc.value;
            chong.at(-1).append(e);
            if (!THE_RONG.has(the)) chong.push(e);
        }
    }
    for (const form of tim(chong[0], 'form')) {
        const cac = Object.fromEntries(moi(form).filter((e) => e.thuoc.name).map((e) => [e.thuoc.name, e]));
        for (const [ten, e] of Object.entries(cac)) Object.defineProperty(form, ten, { value: e });
        const reset = () => Object.values(cac).forEach((e) => { e.giaTri = e.thuoc.value; });
        Object.assign(form, { elements: cac, reset, requestSubmit: () => ban(form, 'submit') });
    }
    return chong[0];
}

export const docTrang = (tep) => docHtml(readFileSync(join(TINH, tep), 'utf8'));

let may;

function ban(dich, ten, them = {}) {
    for (const f of dich.nghe[ten] ?? []) {
        try {
            f({ target: dich, preventDefault() {}, ...them })?.catch?.((e) => may.loiLot.push(e));
        } catch (e) {
            may.loiLot.push(e);
        }
    }
}

const datToanCuc = (cac) => {
    for (const [ten, value] of Object.entries(cac)) {
        Object.defineProperty(globalThis, ten, { value, configurable: true, writable: true });
    }
};

export const json = (than, ma = 200, dau = {}) => new Response(JSON.stringify(than),
    { status: ma, headers: { 'content-type': 'application/json', ...dau } });
export const loi = (ma, code, message, dau) => json({ code, message }, ma, dau);
export const matMang = () => { throw new TypeError('Failed to fetch'); };

export function treo() {
    let xong;
    const hen = new Promise((r) => { xong = r; });
    return { traLoi: () => hen, xong };
}

/** Như máy chủ thật: luồng còn mở thì mỗi 15 giây có một nhịp giữ kết nối; `im` là luồng đã chết ngầm. */
export function luongGia({ im = false } = {}) {
    const l = { soLanMo: 0, dangMo: false };
    l.traLoi = ({ signal }) => {
        Object.assign(l, { soLanMo: l.soLanMo + 1, dangMo: true });
        if (!im) setInterval(() => { if (l.dangMo) l.guiTho(':ping\n\n'); }, 15_000);
        return new Response(new ReadableStream({
            start(c) {
                l.c = c;
                signal.addEventListener('abort', () => {
                    l.dangMo = false;
                    try { c.error(new DOMException('', 'AbortError')); } catch { }
                });
            },
        }), { headers: { 'content-type': 'text/event-stream' } });
    };
    l.guiTho = (s) => l.c.enqueue(typeof s === 'string' ? new TextEncoder().encode(s) : s);
    l.gui = (d) => l.guiTho(`event:submission\ndata:${JSON.stringify({ ...MAU.suKien, ...d })}\n\n`);
    l.dong = () => { l.dangMo = false; l.c.close(); };
    return l;
}

export async function lang(n = 20) {
    while (n--) await new Promise(setImmediate);
}

export async function troi(ms) {
    for (let t = 0; t < ms; t += 100) {
        mock.timers.tick(Math.min(100, ms - t));
        await lang(3);
    }
    await lang();
}

class BieuMau {
    constructor(form) { this.cac = Object.entries(form.elements).map(([ten, e]) => [ten, e.value]); }
    entries() { return this.cac; }
}

async function traLoi(duong, { method = 'GET', headers = {}, body, signal } = {}) {
    const url = new URL(duong, 'http://oj.test');
    const khoa = `${method} ${url.pathname}`;
    const yeuCau = { khoa, q: url.searchParams, headers, body: body && JSON.parse(body), signal };
    may.daGoi.push(yeuCau);
    const cac = may.tuyen.get(khoa);
    if (!cac) {
        may.loiLot.push(new Error(`trang gọi đường chưa khai trong test: ${khoa}`));
        return loi(404, 'gia.chua_khai', khoa);
    }
    const c = cac.length > 1 ? cac.shift() : cac[0];
    if (c instanceof Response) return c.clone();
    const kq = typeof c === 'function' ? await c(yeuCau) : c;
    return kq instanceof Response ? kq : json(kq);
}

export function trinhDuyet({ phien = MAU.phien, webLocks = true } = {}) {
    mock.timers.reset();
    mock.timers.enable({ apis: ['setTimeout', 'setInterval'] });
    AbortSignal.timeout = (ms) => {   // bản của Node chạy đồng hồ thật
        const c = new AbortController();
        setTimeout(() => c.abort(new DOMException('', 'TimeoutError')), ms);
        return c.signal;
    };
    const kho = new Map();
    if (phien) kho.set('oj.phien', JSON.stringify(phien));
    const hangKhoa = new Map();
    const request = (ten, viec) => {
        const luot = (hangKhoa.get(ten) ?? Promise.resolve()).then(viec);
        hangKhoa.set(ten, luot.catch(() => {}));
        return luot;
    };
    may = {
        kho, daGoi: [], daGhi: [], loiLot: [], tuyen: new Map(), hoi: [], mo, khoHong: null,
        tra(khoa, ...cac) { this.tuyen.set(khoa, cac); return this; },
        daGui: (khoa) => may.daGoi.filter((y) => y.khoa === khoa),
        phien: () => JSON.parse(kho.get('oj.phien') ?? 'null'),
        nhap: (de, ngonNgu) => [...kho].find(([k]) => k.startsWith('oj.nhap.') && k.endsWith(`${de}.${ngonNgu}`))?.[1],
    };
    datToanCuc({
        fetch: traLoi, FormData: BieuMau, navigator: webLocks ? { locks: { request } } : {},
        confirm: (cau) => { may.hoi.push(cau); return true; },
        localStorage: {
            getItem(k) { if (may.khoHong === 'chặn') throw new Error('SecurityError'); return kho.get(k) ?? null; },
            setItem(k, v) {
                if (may.khoHong) throw new Error('QuotaExceededError');
                may.daGhi.push(k);
                kho.set(k, String(v));
            },
            removeItem: (k) => kho.delete(k),
        },
    });
    console.warn = () => {};   // không có CodeMirror ở đây nên trang dùng textarea thường; CodeMirror thử ở editor.test.mjs
    return may;
}

let soTrang = 0;

async function mo(diaChi, window = {}) {
    const url = new URL(diaChi, 'http://oj.test');
    const html = docHtml(readFileSync(join(TINH, url.pathname), 'utf8'));
    const o = (ma) => moi(html).find((e) => e.thuoc.id === ma) ?? null;
    const cuaSo = { nghe: {} };
    const trang = {
        o, den: null, soLanTaiLai: 0,
        chu: (ma) => o(ma).textContent,
        dong: (ma) => o(ma).children.map((tr) => tr.children.map((td) => td.textContent)),
        async bam(dich) {
            const e = typeof dich === 'string' ? o(dich) : dich;
            assert.equal(e.hidden, false, 'người dùng không bấm được nút đang ẩn');
            if (!e.disabled) ban(e, 'click');
            await lang();
        },
        async go(ma, chu, ten = 'input') { o(ma).value = chu; ban(o(ma), ten); await lang(); },
        chon: (ma, giaTri) => trang.go(ma, giaTri, 'change'),
        async guiForm(ma, giaTri = {}) {
            for (const [ten, v] of Object.entries(giaTri)) o(ma).elements[ten].value = v;
            if (!tim(o(ma), 'button[type=submit]')[0].disabled) ban(o(ma), 'submit');
            await lang();
        },
        async roi() { ban(cuaSo, 'pagehide', { persisted: true }); await lang(); },
        async quayLai() { ban(cuaSo, 'pageshow', { persisted: true }); await lang(); },
        len: () => datToanCuc({ window, document: trang.document, location: trang.location }),
    };
    trang.document = {
        title: '', body: tim(html, 'body')[0], head: tim(html, 'head')[0], activeElement: null,
        getElementById: o, createElement: (the) => new PhanTu(the), createTextNode: nutChu,
        querySelectorAll: (q) => tim(html, q),
    };
    trang.location = {
        pathname: url.pathname, search: url.search, origin: url.origin,
        get href() { return url.href; },
        set href(v) {
            const dich = new URL(v, url);
            trang.den = dich.origin === url.origin ? dich.pathname + dich.search : dich.href;
        },
        reload() { trang.soLanTaiLai++; },
    };
    window.addEventListener = (ten, f) => (cuaSo.nghe[ten] ??= []).push(f);
    trang.len();

    // Mỗi trang một bản JS riêng: biến ở mức module không sống sót qua lần mở trang.
    const js = join(TAM, String(++soTrang));
    cpSync(join(TINH, 'js'), js, { recursive: true });
    trang.nap = (tep) => import(pathToFileURL(join(js, tep)));
    for (const s of tim(html, 'script[type=module]')) await trang.nap(s.thuoc.src.replace('/js/', ''));
    await lang();
    return trang;
}

afterEach(() => assert.deepEqual(may?.loiLot ?? [], [], 'trang ném lỗi mà không báo cho người dùng'));

export const { phien: PHIEN, de: DE, ngonNgu: NGON_NGU, heThong: HE_THONG } = MAU;
export const baiNop = (o = {}) => ({ ...MAU.baiNop, ...o });

export const TRANG_DE = '/problem.html?code=A-PLUS-B';
export const NOP = 'POST /api/v1/submissions';

export function mayCoDe(tuyChon) {
    return trinhDuyet(tuyChon)
        .tra('GET /api/v1/problems/A-PLUS-B', DE)
        .tra('GET /api/v1/languages', NGON_NGU)
        .tra('GET /api/v1/status', HE_THONG)
        .tra('GET /api/v1/me', MAU.hoSo)
        .tra(NOP, json(MAU.nhanBai, 202));
}

export const CAC_TRANG = ['/index.html', '/contests.html', '/contest.html?slug=thi-thu', TRANG_DE, '/submission.html?id=77',
    '/bai-nop.html', '/login.html', '/ho-so.html', '/trang-thai.html'];

/** Máy chủ trả đủ dữ liệu cho mọi trang của thí sinh đang trong giờ thi. */
export function mayDuDuLieu() {
    return mayCoDe()
        .tra('GET /api/v1/problems', { items: [MAU.dongDe, { ...MAU.dongDe, code: 'B', daGiai: true }], nextCursor: '1' })
        .tra('GET /api/v1/contests', { items: [MAU.dongKyThi], nextCursor: '1' })
        .tra('GET /api/v1/contests/thi-thu', { ...MAU.kyThi, trangThai: 'DANG_CHAY', daDangKy: true })
        .tra('GET /api/v1/contests/5/standings', MAU.bang)
        .tra('GET /api/v1/contests/5/standings/stream', luongGia().traLoi)
        .tra('GET /api/v1/submissions', { items: [MAU.dongBaiNop], nextCursor: '1' })
        .tra('GET /api/v1/submissions/77', baiNop({ status: 'DONE', verdict: 'CE', compileLog: 'lỗi' }))
        .tra('GET /api/v1/auth/captcha', MAU.captcha).tra('GET /api/v1/me/2fa', MAU.haiLop);
}
