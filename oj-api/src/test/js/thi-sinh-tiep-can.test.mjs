// Tiếp cận mức A (nfrplan 6.3): bàn phím và trình đọc màn hình dùng được mọi trang của thí sinh.
import assert from 'node:assert/strict';
import { readFileSync, readdirSync } from 'node:fs';
import { test } from 'node:test';
import { CAC_TRANG, docTrang, mayDuDuLieu, moi } from './trinh-duyet-gia.mjs';

const TINH = new URL('../../main/resources/static/', import.meta.url);
const CSS = readFileSync(new URL('css/app.css', TINH), 'utf8');
const O_NHAP = ['input', 'select', 'textarea'];
const tep = (trang) => trang.split('?')[0].slice(1);
const thuoc = (e, ten) => e[ten] || e.thuoc[ten];
const ten = (e) => e.thuoc['aria-label'] ?? e.textContent.trim();

function voiMoiTrang(kiem) {
    for (const trang of CAC_TRANG) kiem(moi(docTrang(tep(trang))), tep(trang));
}

test('TC-01 · mỗi trang khai tiếng Việt, có tên riêng, không cấm phóng to', () => {
    const tenTrang = new Set();
    voiMoiTrang((cac, trang) => {
        const mot = (the) => cac.find((e) => e.the === the);
        assert.equal(mot('html').thuoc.lang, 'vi', trang);
        assert.match(mot('title').textContent, / · Online Judge$/, trang);
        assert.doesNotMatch(cac.find((e) => e.thuoc.name === 'viewport').thuoc.content, /user-scalable|maximum-scale/, trang);
        tenTrang.add(mot('title').textContent);
    });
    assert.ok(tenTrang.size >= CAC_TRANG.length - 2, 'trang đề và trang kỳ thi tự đổi tên sau khi tải');
});

test('TC-02 · mỗi trang đúng một tiêu đề lớn, tiêu đề nhỏ không nhảy cấp', () => {
    voiMoiTrang((cac, trang) => {
        const cap = cac.filter((e) => /^h[1-6]$/.test(e.the)).map((e) => Number(e.the[1]));
        assert.equal(cap.filter((c) => c === 1).length, 1, trang);
        cap.forEach((c, i) => assert.ok(c <= (cap[i - 1] ?? 0) + 1, `${trang}: h${c} đứng ngay sau h${cap[i - 1]}`));
    });
});

test('TC-03 · mọi chỗ trỏ tới một mã trong trang đều có thật, và không mã nào trùng', () => {
    voiMoiTrang((cac, trang) => {
        const ma = cac.map((e) => e.thuoc.id).filter(Boolean);
        assert.deepEqual(ma.filter((m, i) => ma.indexOf(m) !== i), [], trang);
        for (const e of cac) {
            const tro = ['for', 'list', 'aria-labelledby', 'aria-describedby', 'aria-controls'].flatMap((k) => (e.thuoc[k] ?? '').split(' '));
            if (/^#./.test(e.thuoc.href ?? '')) tro.push(e.thuoc.href.slice(1));
            for (const m of tro.filter(Boolean)) assert.ok(ma.includes(m), `${trang}: không có #${m}`);
        }
    });
});

test('TC-04 · mỗi trang có liên kết "Bỏ qua tới nội dung chính" và nó dẫn đúng tới phần nội dung', () => {
    voiMoiTrang((cac, trang) => {
        const boQua = cac.find((e) => e.thuoc.class === 'bo-qua');
        assert.equal(cac.find((e) => e.thuoc.id === boQua.thuoc.href.slice(1)).the, 'main', trang);
    });
});

test('TC-05 · câu báo hiện ra sau khi bấm được đọc lên: ô thông báo, đếm ngược, kết quả chấm', () => {
    voiMoiTrang((cac, trang) => assert.equal(cac.find((e) => e.thuoc.id === 'thong-bao')?.thuoc['aria-live'], 'polite', trang));
    const doc = (trang, ma) => {
        const vung = moi(docTrang(trang)).filter((e) => e.thuoc['aria-live'] || e.thuoc.role === 'alert');
        return vung.some((v) => [v, ...moi(v)].some((e) => e.thuoc.id === ma));
    };
    for (const [trang, ma] of [['problem.html', 'dem-nguoc'], ['problem.html', 'bao-tep'], ['submission.html', 'trang-thai'],
        ['submission.html', 'verdict'], ['submission.html', 'giai-thich'], ['login.html', 'loi-handle'],
        ['ho-so.html', 'hai-lop-trang-thai'], ['ho-so.html', 'xac-minh-trang-thai']]) assert.ok(doc(trang, ma), `${trang} #${ma}`);
});

test('TC-06 · bảng có hàng đầu khai rõ là đầu cột, ảnh có chữ thay thế', () => {
    voiMoiTrang((cac, trang) => {
        assert.deepEqual(cac.filter((e) => e.the === 'th' && !e.thuoc.scope).map((e) => e.textContent), [], trang);
        assert.deepEqual(cac.filter((e) => e.the === 'img' && !e.thuoc.alt).map((e) => e.thuoc.id), [], trang);
    });
});

test('TC-07 · trang đã có dữ liệu: ô nhập nào cũng có nhãn, nút và liên kết nào cũng có tên', async () => {
    for (const trang of CAC_TRANG) {
        const cac = moi((await mayDuDuLieu().mo(trang)).document.body);
        const nhan = new Set(cac.filter((e) => e.the === 'label' && e.textContent.trim()).map((e) => e.thuoc.for));
        for (const e of cac.filter((o) => O_NHAP.includes(o.the) && o.thuoc.type !== 'hidden')) {
            assert.ok(nhan.has(e.thuoc.id) || e.thuoc['aria-label'], `${trang}: ô #${e.thuoc.id} không có nhãn`);
        }
        for (const e of cac.filter((o) => ['a', 'button'].includes(o.the))) assert.ok(ten(e), `${trang}: ${e.the} không có tên`);
    }
});

test('TC-08 · trang đã có dữ liệu: chỗ nào bấm chuột được thì phím Tab và Enter cũng tới được', async () => {
    for (const trang of CAC_TRANG) {
        for (const e of moi((await mayDuDuLieu().mo(trang)).document.body)) {
            const bamDuoc = e.the === 'button' || (e.the === 'a' && thuoc(e, 'href'));
            assert.ok(!e.nghe.click || bamDuoc, `${trang}: <${e.the}> nghe bấm chuột mà bàn phím không tới`);
            assert.ok(e.the !== 'a' || thuoc(e, 'href'), `${trang}: liên kết "${ten(e)}" không có đích`);
            assert.ok(!(Number(thuoc(e, 'tabindex') ?? thuoc(e, 'tabIndex')) > 0), `${trang}: tabindex làm sai thứ tự đi`);
        }
    }
});

test('TC-09 · đi bằng bàn phím thì luôn thấy mình đang ở đâu: không chỗ nào tắt viền chọn', () => {
    assert.match(CSS, /:focus-visible \{\s*outline: 3px solid/);
    assert.doesNotMatch(CSS, /outline(-width|-style)?:\s*(none|0)\b/);
});

test('TC-10 · mở trang rồi bấm Tab: tới ngay "Bỏ qua tới nội dung chính", không phải đi hết thanh đầu trang', async () => {
    for (const trang of CAC_TRANG) {
        const { body } = (await mayDuDuLieu().mo(trang)).document;
        assert.equal(moi(body).find((e) => ['a', 'button', ...O_NHAP].includes(e.the)).textContent, 'Bỏ qua tới nội dung chính', trang);
        assert.equal(body.children[1].the, 'header', `${trang}: thanh đầu trang vẫn phải ở trên cùng`);
    }
    for (const t of readdirSync(TINH).filter((ten) => ten.endsWith('.html'))) {
        assert.equal(moi(docTrang(t)).find((e) => e.the === 'body').children[0].className, 'bo-qua', `${t}: thanh đầu trang chèn sau liên kết này`);
    }
});

const [SANG, TOI] = [...CSS.matchAll(/:root \{([^}]*)\}/g)].map(([, khoi]) =>
    Object.fromEntries([...khoi.matchAll(/--([\w-]+):\s*(#[0-9a-f]{6}|rgba\([^)]*\))/g)].map(([, bien, mau]) => [bien, mau])));
const HAI_NEN = [['nền sáng', SANG], ['nền tối', { ...SANG, ...TOI }]];

const rgba = (mau) => (mau[0] !== '#' ? mau.match(/[\d.]+/g).map(Number)
    : (mau.length === 4 ? [...mau.slice(1)].map((c) => c + c) : mau.match(/\w\w/g)).map((c) => parseInt(c, 16)));
const chong = (tren, duoi) => duoi.map((d, i) => tren[i] * (tren[3] ?? 1) + d * (1 - (tren[3] ?? 1)));

function tuongPhan(a, b) {
    const [thap, cao] = [a, b].map((mau) => {
        const [r, g, bl] = mau.map((c) => (c / 255 <= 0.03928 ? c / 255 / 12.92 : ((c / 255 + 0.055) / 1.055) ** 2.4));
        return 0.2126 * r + 0.7152 * g + 0.0722 * bl;
    }).sort((x, y) => x - y);
    return (cao + 0.05) / (thap + 0.05);
}

/** Màu chữ và màu nền đọc thẳng từ quy tắc CSS, để đổi bên nào thì test cũng hiểu. */
const quyTac = (boChon) => ['color', 'background'].map((ten) =>
    CSS.split(`\n${boChon} {`)[1].split('}')[0].match(new RegExp(`(?<![\\w-])${ten}: (?:var\\(--)?([#\\w-]+)`))[1]);

test('TC-11, TC-12 · chữ đọc được ở cả nền sáng lẫn nền tối: tương phản ít nhất 4,5:1 (nfrplan 6.3)', () => {
    assert.equal(tuongPhan(rgba('#767676'), rgba('#ffffff')).toFixed(2), '4.54', 'công thức phải khớp ví dụ chuẩn của WCAG');
    const CHU_TREN_NEN = {
        'chữ thường': ['chu', 'nen'], 'chữ phụ': ['chu-nhat', 'nen'], 'chữ phụ trong khung con': ['chu-nhat', 'nen-phu'],
        'liên kết': ['nhan', 'nen'], 'câu báo thường': ['chu', 'tin-nen'], 'câu báo lỗi': ['sai', 'sai-nen'], 'câu báo xong': ['ac', 'ac-nen'],
        'nhãn "đang chấm", "Chưa bắt đầu"': ['cho', 'cho-nen'], 'nút': ['nut-chu', 'nut-nen'], 'nút đang trỏ chuột': ['nut-chu', 'nut-nen-hover'],
        'nút nguy hiểm': ['nguy-chu', 'nguy-nen'], 'nút nguy hiểm đang trỏ chuột': ['nguy-chu', 'nguy-nen-hover'],
        'đầu bảng': ['bang-dau-chu', 'bang-dau-nen'], 'thanh đầu trang': ['thanh-chu', 'thanh-nen'],
        'liên kết trong dòng đang trỏ chuột': ['nhan', 'noi-bat'], 'con số trong mã, dòng đang gõ': ['cho', 'noi-bat'],
        'chuỗi trong mã, dòng đang gõ': ['ac', 'noi-bat'], 'chú thích trong mã, dòng đang gõ': ['chu-nhat', 'noi-bat'],
        'mục đang mở trên thanh đầu trang': quyTac('header.thanh nav a[aria-current="page"]'),
        '"Bỏ qua tới nội dung chính"': quyTac('.bo-qua'), 'chữ đang bôi chọn': quyTac('::selection'), 'dòng lỗi trong log': quyTac('mark'),
        // Phải tự đặt màu: màu mặc định của Chrome vẫn là rgb(117, 117, 117) ở nền tối, khai color-scheme cũng vậy.
        'chữ gợi ý trong ô nhập': [CSS.match(/::placeholder\s*\{[^}]*\bcolor:\s*var\(--([\w-]+)\)/)?.[1] ?? '#757575', 'nen'],
    };
    const khongDat = [];
    for (const [nen, bang] of HAI_NEN) {
        for (const [cho, [chu, duoi]] of Object.entries(CHU_TREN_NEN)) {
            const ti = tuongPhan(rgba(bang[chu] ?? chu), chong(rgba(bang[duoi] ?? duoi), rgba(bang.nen)));
            if (ti < 4.5) khongDat.push(`${nen}: ${cho} ${ti.toFixed(2)}`);
        }
    }
    assert.deepEqual(khongDat, []);
});
