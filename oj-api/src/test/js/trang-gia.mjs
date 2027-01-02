// Đủ DOM để các trang trong static/js chạy dưới `node --test`. Không phải trình duyệt: không bố cục, không CSS.
import { mock } from 'node:test';

const theoId = {};
const cuaSo = {};
const kho = new (class {   // như localStorage thật: Object.keys() chỉ thấy khoá đã lưu, không thấy hàm
    getItem(k) { return this[k] ?? null; }
    setItem(k, v) { this[k] = v; }
    removeItem(k) { delete this[k]; }
})();

export function phanTu() {
    const nghe = {};
    const nutGui = { disabled: false, after: (...c) => pt.children.unshift(...c) };
    const pt = {
        children: [], elements: {}, files: [], style: {}, hidden: false, value: '', textContent: '', className: '',
        addEventListener(ten, fn) { (nghe[ten] ??= []).push(fn); },
        async ban(ten, them = {}) {
            for (const fn of nghe[ten] ?? []) await fn({ preventDefault() {}, target: this, ...them });
        },
        append(...c) { this.children.push(...c); },
        replaceChildren(...c) { this.children = c; },
        get childElementCount() { return this.children.length; },
        querySelector: () => nutGui,
        remove() {}, reset() {}, click() {}, focus() {}, setAttribute() {}, removeAttribute() {},
        scrollIntoView() {}, insertAdjacentElement() {},
    };
    return pt;
}

export const id = (ma) => theoId[ma] ??= phanTu();
export const json = (than, status = 200, header = {}) => new Response(JSON.stringify(than),
    { status, headers: { 'content-type': 'application/json', ...header } });
export const phienDaLuu = () => JSON.parse(kho['oj.phien'] ?? 'null');
export const nhapDaLuu = (de, ngonNgu) => kho[`oj.nhap.${de}.${ngonNgu}`];
export const luuNhap = (de, ngonNgu, ma) => { kho[`oj.nhap.${de}.${ngonNgu}`] = ma; };
export const dangNhap = (role = 'USER', userId = 1) => {
    kho['oj.phien'] = JSON.stringify({ accessToken: 't', refreshToken: 'r', userId, handle: 'a', role });
};
export const nut = (chu, goc = document.body) => (goc.textContent === chu ? goc
    : goc.children?.map((con) => nut(chu, con)).find(Boolean));
export const banCuaSo = (ten, ev = {}) => (cuaSo[ten] ?? []).forEach((fn) => fn(ev));

// Để các lời hứa đang chờ (fetch giả, đọc luồng) chạy hết.
export async function lang() {
    for (let i = 0; i < 20; i++) await new Promise(setImmediate);
}
export async function troi(ms) {
    mock.timers.tick(ms);
    await lang();
}

export async function moTrang(tep, diaChi, traLoi) {
    mock.timers.reset();
    mock.timers.enable({ apis: ['setTimeout', 'setInterval', 'Date'], now: Date.now() });
    globalThis.fetch = async (url, tuyChon = {}) => traLoi(String(url), tuyChon);
    const { pathname, search, href, origin } = new URL(diaChi, 'http://oj.test');
    globalThis.location = { pathname, search, href, origin };
    globalThis.confirm = () => true;
    globalThis.document = {
        getElementById: id, createElement: (the) => Object.assign(phanTu(), { tagName: the.toUpperCase() }),
        querySelectorAll: () => [], body: phanTu(), title: '',
    };
    globalThis.window = { addEventListener: (ten, fn) => (cuaSo[ten] ??= []).push(fn) };
    globalThis.localStorage = kho;
    const trang = await import(`../../main/resources/static/js/${tep}`);
    await lang();
    return trang;
}
