import { DUONG } from './duong-dan.js';

const KHOA_PHIEN = 'oj.phien';

export function phien() {
    try {
        return JSON.parse(localStorage.getItem(KHOA_PHIEN) || 'null');
    } catch {
        return null;
    }
}

export function luuPhien(p) {
    try {
        localStorage.setItem(KHOA_PHIEN, JSON.stringify(p));
    } catch {
        throw new LoiApi(0, 'trang.khong_luu_duoc_phien', 'Trình duyệt không cho trang lưu dữ liệu '
            + '(đang chặn hoặc đã đầy), nên không giữ được phiên đăng nhập.');
    }
}

export function xoaPhien() {
    localStorage.removeItem(KHOA_PHIEN);
}

export class LoiApi extends Error {
    constructor(status, code, message, retryAfter) {
        super(message);
        this.status = status;
        this.code = code;
        this.retryAfter = retryAfter;
    }
}

async function doc(res) {
    if (res.status === 204) return null;
    const kieu = res.headers.get('content-type') || '';
    if (!kieu.includes('json')) return null;
    return res.json().catch(() => null);
}

async function loiTu(res) {
    const than = await doc(res);
    return new LoiApi(
        res.status,
        than?.code,
        than?.message || 'Có lỗi xảy ra. Thử lại sau.',
        res.headers.get('Retry-After'));
}

const KHOA_LAM_MOI = 'oj.lam-moi-phien';
let lamMoiDangChay = null;

function lamMoi(accessTokenBiTuChoi) {
    if (navigator.locks) {
        return navigator.locks.request(KHOA_LAM_MOI, () => lamMoiMotLan(accessTokenBiTuChoi));
    }
    lamMoiDangChay ??= lamMoiMotLan(accessTokenBiTuChoi)
        .finally(() => { lamMoiDangChay = null; });
    return lamMoiDangChay;
}

async function lamMoiMotLan(accessTokenBiTuChoi) {
    const p = phien();
    if (!p?.refreshToken) return false;
    if (p.accessToken && p.accessToken !== accessTokenBiTuChoi) return true;
    luuPhien({ ...p, expiresIn: 0 });
    const res = await fetch(DUONG.auth.lamMoi, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ refreshToken: p.refreshToken }),
    });
    if (res.status === 401) {
        xoaPhien();
        return false;
    }
    // 429 và 5xx không nói gì về refresh token: giữ phiên, lần gọi sau thử lại.
    if (!res.ok) throw await loiTu(res);
    luuPhien(await res.json());
    return true;
}

// Đọc quá lâu là kết nối đã chết: bỏ đi để lần sau hỏi qua kết nối khác. Lệnh ghi thì không cắt: máy chủ có thể đã nhận.
const HAN_DOC_MS = 30_000;

export async function goi(duongDan, tuyChon = {}) {
    const p = phien();
    const headers = { ...(tuyChon.headers || {}) };
    if (p?.accessToken) headers.Authorization = `Bearer ${p.accessToken}`;
    if (tuyChon.body !== undefined && !(tuyChon.body instanceof FormData)) {
        headers['Content-Type'] = 'application/json';
    }

    const res = await fetch(duongDan, {
        method: tuyChon.method || 'GET',
        headers,
        body: tuyChon.body instanceof FormData
            ? tuyChon.body
            : (tuyChon.body !== undefined ? JSON.stringify(tuyChon.body) : undefined),
        signal: tuyChon.method ? undefined : AbortSignal.timeout?.(HAN_DOC_MS),
    });

    if (res.ok) {
        tuyChon.nhanHeader?.(res.headers);
        return doc(res);
    }

    const loi = await loiTu(res);
    if (loi.code !== 'auth.token_het_han' || tuyChon.khongLamMoi) throw loi;
    const conPhien = await lamMoi(p?.accessToken);
    // Phiên mất hẳn thì hỏi lại như khách: trang công khai vẫn mở được, chỗ cần đăng nhập thì vẫn báo hết phiên.
    return goi(duongDan, { ...tuyChon, khongLamMoi: true })
        .catch((e) => { throw conPhien ? e : loi; });
}

export function damBaoPhienConHan() {
    return goi(DUONG.toi.hoSo);
}

export function accessToken() {
    return phien()?.accessToken || null;
}

// Trang trước bị rời giữa lúc đổi phiên: đổi tiếp ngay, vì token cũ chỉ còn đổi lại được trong 30 giây.
const dangDo = phien();
if (dangDo?.expiresIn === 0) lamMoi(dangDo.accessToken).catch(() => {});
