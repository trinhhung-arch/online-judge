// Đủ DOM để các trang trong static/js chạy dưới `node --test`. Không phải trình duyệt: không bố cục, không CSS.
import { mock } from 'node:test';

const theoId = {};
const cuaSo = {};
const kho = {};

export function phanTu() {
    const nghe = {};
    const nutGui = { disabled: false };
    return {
        children: [], elements: {}, files: [], style: {}, hidden: false, value: '', textContent: '', className: '',
        addEventListener(ten, fn) { (nghe[ten] ??= []).push(fn); },
        async ban(ten, them = {}) {
            for (const fn of nghe[ten] ?? []) await fn({ preventDefault() {}, target: this, ...them });
        },
        append(...c) { this.children.push(...c); },
        replaceChildren(...c) { this.children = c; },
        get childElementCount() { return this.children.length; },
        querySelector: () => nutGui,
        prepend() {}, remove() {}, reset() {}, click() {}, focus() {}, setAttribute() {}, removeAttribute() {},
        scrollIntoView() {}, insertAdjacentElement() {},
    };
}

export const id = (ma) => theoId[ma] ??= phanTu();
export const json = (than, status = 200, header = {}) => new Response(JSON.stringify(than),
    { status, headers: { 'content-type': 'application/json', ...header } });
export const phienDaLuu = () => JSON.parse(kho['oj.phien'] ?? 'null');
export const nhapDaLuu = (de, ngonNgu) => kho[`oj.nhap.${de}.${ngonNgu}`];
export const luuNhap = (de, ngonNgu, ma) => { kho[`oj.nhap.${de}.${ngonNgu}`] = ma; };
export const dangNhap = (role = 'USER') => {
    kho['oj.phien'] = JSON.stringify({ accessToken: 't', refreshToken: 'r', userId: 1, handle: 'a', role });
};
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
    mock.timers.enable({ apis: ['setTimeout', 'setInterval'] });
    globalThis.fetch = async (url, tuyChon = {}) => traLoi(String(url), tuyChon);
    globalThis.location = new URL(diaChi, 'http://oj.test');
    globalThis.confirm = () => true;
    globalThis.document = {
        getElementById: id, createElement: phanTu, querySelectorAll: () => [], body: phanTu(), title: '',
    };
    globalThis.window = { addEventListener: (ten, fn) => (cuaSo[ten] ??= []).push(fn) };
    globalThis.localStorage = {
        getItem: (k) => kho[k] ?? null,
        setItem: (k, v) => { kho[k] = v; },
        removeItem: (k) => { delete kho[k]; },
    };
    const trang = await import(`../../main/resources/static/js/${tep}`);
    await lang();
    return trang;
}
