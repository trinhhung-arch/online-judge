import { phien } from './api.js';

const TIEN_TO = 'oj.nhap.';
// Chốt lúc mở trang: phiên hết giữa chừng thì mã đang gõ vẫn thuộc người đã mở trang.
const cuaToi = phien() ? `${TIEN_TO}${phien().userId}.` : TIEN_TO;
let daDangXuat = false;

function khoa(problemCode, languageCode) {
    return `${cuaToi}${problemCode}.${languageCode}`;
}

export function doc(problemCode, languageCode) {
    try {
        return localStorage.getItem(khoa(problemCode, languageCode))
            || nhanNhapVoChu(problemCode, languageCode);
    } catch {
        return '';
    }
}

// Nháp gõ lúc chưa đăng nhập, hoặc lưu từ trước khi nháp có chủ: người đăng nhập đầu tiên mở đề đó nhận.
function nhanNhapVoChu(problemCode, languageCode) {
    const khoaCu = `${TIEN_TO}${problemCode}.${languageCode}`;
    const ma = localStorage.getItem(khoaCu) || '';
    if (ma && cuaToi !== TIEN_TO) {
        localStorage.setItem(khoa(problemCode, languageCode), ma);
        localStorage.removeItem(khoaCu);
    }
    return ma;
}

export function luu(problemCode, languageCode, ma) {
    if (daDangXuat) return false;   // rời trang sau khi đăng xuất vẫn gọi vào đây, không được lưu lại nháp vừa xoá
    try {
        if (ma.trim()) localStorage.setItem(khoa(problemCode, languageCode), ma);
        else localStorage.removeItem(khoa(problemCode, languageCode));
        return true;
    } catch {
        return false;
    }
}

export function xoaKhiDangXuat() {
    daDangXuat = true;
    try {
        Object.keys(localStorage).filter((k) => k.startsWith(cuaToi)).forEach((k) => localStorage.removeItem(k));
    } catch {
    }
}

export function hoanLai(fn, cho = 800) {
    let hen = null;
    const chay = () => { hen = null; fn(); };
    return {
        sau() {
            clearTimeout(hen);
            hen = setTimeout(chay, cho);
        },
        ngay() {
            if (hen === null) return;
            clearTimeout(hen);
            chay();
        },
    };
}

const NGON_NGU = 'ngon-ngu';

export function ngonNguChonSan(problemCode, cacMa) {
    const daNho = doc(problemCode, NGON_NGU);
    const cac = cacMa.includes(daNho) ? [daNho, ...cacMa] : cacMa;
    return cac.find((ma) => doc(problemCode, ma)) ?? cac[0];
}

export function nhoNgonNgu(problemCode, languageCode) {
    luu(problemCode, NGON_NGU, languageCode);
}
