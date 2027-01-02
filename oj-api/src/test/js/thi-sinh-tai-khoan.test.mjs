// Trang đăng nhập và đăng ký, ngay trước giờ thi.
import assert from 'node:assert/strict';
import { readdirSync } from 'node:fs';
import { test } from 'node:test';
import { MAU, PHIEN, docTrang, json, lang, loi, matMang, moi, treo, trinhDuyet } from './trinh-duyet-gia.mjs';

const CAPTCHA = 'GET /api/v1/auth/captcha';
const DANG_KY = 'POST /api/v1/auth/register';
const DANG_NHAP = 'POST /api/v1/auth/login';
const MOT = 'x'.repeat(12);
const DON = { handle: 'thi-sinh', email: 'thi-sinh@example.test', displayName: 'Thí sinh', password: MOT };

const mayKhach = () => trinhDuyet({ phien: null }).tra(CAPTCHA, MAU.captcha)
    .tra(DANG_KY, json(MAU.dangKy, 201)).tra(DANG_NHAP, PHIEN);
const nutCua = (trang, form) => trang.o(form).querySelector('button[type=submit]');
const dien = (trang, form) => Object.fromEntries(Object.entries(trang.o(form).elements).map(([ten, e]) => [ten, e.value]));

test('TK-01 · đăng ký: gửi đủ các ô một lần, tự đăng nhập bằng đúng tên và mật khẩu ấy, về đúng kỳ thi đang xem', async () => {
    const may = mayKhach();
    const trang = await may.mo(`/login.html?tiep=${encodeURIComponent('/contest.html?slug=thi-thu')}`);
    await trang.guiForm('form-dang-ky', DON);
    assert.deepEqual(may.daGui(DANG_KY).map((y) => y.body), [{ ...DON, captchaToken: '' }]);
    assert.deepEqual(may.daGui(DANG_NHAP).map((y) => y.body), [{ dinhDanh: DON.handle, password: MOT, maHaiLop: '' }]);
    assert.equal(may.phien().accessToken, 't1');
    assert.equal(trang.den, '/contest.html?slug=thi-thu');
});

test('TK-02 · tên đăng nhập sai kiểu nào thì nói đúng kiểu ấy, đưa con trỏ về ô, không gửi gì', async () => {
    const may = mayKhach();
    const trang = await may.mo('/login.html');
    for (const [ten, cau] of [['', /^Chưa nhập/], ['  ', /^Chưa nhập/], ['a@b.vn', /không phải email/], ['nguyen van a', /khoảng trắng/],
        ['ab', /^Ngắn quá/], ['a'.repeat(33), /^Dài quá/], ['đức', /chữ có dấu/], ['a!b', /^Chỉ dùng được/]]) {
        trang.document.activeElement = null;
        await trang.guiForm('form-dang-ky', { ...DON, handle: ten });
        assert.match(trang.chu('loi-handle'), cau, ten);
        assert.equal(trang.o('loi-handle').hidden, false);
        assert.equal(trang.o('handle').thuoc['aria-invalid'], 'true');
        assert.equal(trang.document.activeElement, trang.o('handle'));
    }
    assert.equal(may.daGui(DANG_KY).length, 0);
});

test('TK-03 · gõ họ tên có dấu vào ô tên đăng nhập: có nút dùng tên gợi ý, bấm là đăng ký được', async () => {
    const may = mayKhach();
    const trang = await may.mo('/login.html');
    await trang.guiForm('form-dang-ky', { ...DON, handle: 'Nguyễn Văn Đức' });
    const nut = trang.o('loi-handle').children.at(-1);
    assert.equal(nut.textContent, 'Dùng "Nguyen-Van-Duc"');
    await trang.bam(nut);
    assert.equal(trang.o('loi-handle').hidden, true);
    assert.equal(trang.document.activeElement, trang.o('handle'));
    await trang.guiForm('form-dang-ky');
    assert.equal(may.daGui(DANG_KY)[0].body.handle, 'Nguyen-Van-Duc');
});

test('TK-03 · không gợi ý được tên nào hợp lệ thì chỉ báo lỗi, không có nút hỏng', async () => {
    const trang = await mayKhach().mo('/login.html');
    for (const ten of ['', '!!', '😅😅😅', 'ạ']) {
        await trang.guiForm('form-dang-ky', { ...DON, handle: ten });
        assert.equal(trang.o('loi-handle').childElementCount, 0, ten);
    }
});

test('TK-04 · rời ô thì báo ngay; sửa xong câu lỗi tự biến mất, chưa xong thì còn', async () => {
    const trang = await mayKhach().mo('/login.html');
    const loiCon = () => !trang.o('loi-handle').hidden;
    await trang.go('handle', 'a', 'input');
    assert.equal(loiCon(), false, 'đang gõ dở thì chưa mắng');
    await trang.go('handle', 'a', 'blur');
    assert.equal(loiCon(), true);
    await trang.go('handle', 'an', 'input');
    assert.equal(loiCon(), true);
    await trang.go('handle', 'an1', 'input');
    assert.equal(loiCon(), false);
    assert.equal('aria-invalid' in trang.o('handle').thuoc, false);
});

test('TK-05 · máy chủ từ chối hoặc rớt mạng: hiện đúng câu, giữ nguyên các ô đã điền, bấm lại được', async () => {
    const may = mayKhach().tra(DANG_KY, loi(409, 'identity.da_ton_tai', 'Đã có người dùng.'),
        loi(400, 'identity.mat_khau_qua_ngan', 'Quá ngắn.'),
        loi(429, 'identity.dang_ky_qua_nhieu', 'Quá nhiều tài khoản.', { 'Retry-After': '900' }), matMang, json(MAU.dangKy, 201));
    const trang = await may.mo('/login.html');
    for (const cau of ['Đã có người dùng.', 'Quá ngắn.', 'Quá nhiều tài khoản.', 'Không kết nối được máy chủ.']) {
        await trang.guiForm('form-dang-ky', DON);
        assert.equal(trang.chu('thong-bao'), cau);
        assert.deepEqual(dien(trang, 'form-dang-ky'), { ...DON, captchaToken: '' });
    }
    assert.equal(may.phien(), null);
    await trang.guiForm('form-dang-ky');
    assert.equal(trang.den, '/');
});

test('TK-06 · bấm "Tạo tài khoản" ba lần liền khi mạng chậm: chỉ một yêu cầu', async () => {
    const cham = treo();
    const may = mayKhach().tra(DANG_KY, cham.traLoi);
    const trang = await may.mo('/login.html');
    for (let i = 0; i < 3; i++) await trang.guiForm('form-dang-ky', DON);
    cham.xong(json(MAU.dangKy, 201));
    await lang();
    assert.equal(may.daGui(DANG_KY).length, 1);
    assert.equal(trang.den, '/');
});

test('TK-07 · tạo xong tài khoản mà rớt mạng ở bước đăng nhập: bấm "Đăng nhập" là vào, không tạo lần hai', async () => {
    const may = mayKhach().tra(DANG_NHAP, matMang, PHIEN);
    const trang = await may.mo('/login.html');
    await trang.guiForm('form-dang-ky', DON);
    assert.equal(trang.chu('thong-bao'), 'Không kết nối được máy chủ.');
    await trang.guiForm('form-dang-ky');
    assert.equal(may.daGui(DANG_KY).length, 1);
    await trang.guiForm('form-dang-nhap');
    assert.equal(trang.den, '/');
});

const BOT = loi(400, 'identity.captcha_khong_hop_le', 'Xác minh chống bot không thành công.');

function captchaBat(may) {
    const c = { soLanVe: 0, soLanGiaiLai: 0 };
    may.tra(CAPTCHA, { enabled: true, siteKey: 'khoa-trang' });
    c.cuaSo = { turnstile: { render: (o, tuyChon) => { Object.assign(c, { o, tuyChon, soLanVe: c.soLanVe + 1 }); return 'o1'; },
        reset: (ma) => { assert.equal(ma, 'o1'); c.soLanGiaiLai++; } } };
    c.napXong = async (trang, ten = 'onload') => { trang.document.head.children.at(-1)[ten](); await lang(); };
    return c;
}

test('TK-08 · captcha bật: gửi kèm mã đã giải; mã quá hạn thì bỏ; máy chủ từ chối thì cho giải lại', async () => {
    const may = mayKhach().tra(DANG_KY, BOT, json(MAU.dangKy, 201));
    const c = captchaBat(may);
    const trang = await may.mo('/login.html', c.cuaSo);
    await c.napXong(trang);
    assert.deepEqual([c.o, c.tuyChon.sitekey, c.soLanVe], ['#captcha-dang-ky', 'khoa-trang', 1]);
    c.tuyChon.callback('m1');
    c.tuyChon['expired-callback']();
    assert.equal(trang.o('captcha-token').value, '');
    c.tuyChon.callback('m2');
    await trang.guiForm('form-dang-ky', DON);
    assert.equal(may.daGui(DANG_KY)[0].body.captchaToken, 'm2');
    assert.deepEqual([c.soLanGiaiLai, trang.o('captcha-token').value], [1, ''], 'mã captcha chỉ dùng được một lần');
    c.tuyChon.callback('m3');
    await trang.guiForm('form-dang-ky');
    assert.equal(may.daGui(DANG_KY)[1].body.captchaToken, 'm3');
});

test('TK-08 · captcha bị mạng của trường chặn, hoặc không hỏi được cấu hình: form vẫn dùng được, máy chủ nói vì sao', async () => {
    for (const hong of ['onerror', null]) {
        const may = mayKhach();
        const c = captchaBat(may);
        if (!hong) may.tra(CAPTCHA, matMang);
        may.tra(DANG_KY, BOT);
        const trang = await may.mo('/login.html');
        if (hong) await c.napXong(trang, hong);
        await trang.guiForm('form-dang-ky', DON);
        assert.equal(trang.chu('thong-bao'), 'Xác minh chống bot không thành công.');
        assert.equal(nutCua(trang, 'form-dang-ky').disabled, false);
    }
});

test('TK-12 · sang trang đăng nhập sau khi đổi mật khẩu hoặc bật hai lớp: nói rõ vì sao phải đăng nhập lại', async () => {
    for (const [ly, cau] of [['doi-mat-khau', /^Đã đổi mật khẩu/], ['bat-hai-lop', /^Đã bật xác thực hai lớp/], ['<b>', /^$/]]) {
        const trang = await mayKhach().mo(`/login.html?vi-sao=${encodeURIComponent(ly)}`);
        assert.match(trang.chu('thong-bao'), cau);
    }
});

test('TK-20 · bàn phím điện thoại tự thêm dấu cách sau tên đăng nhập: gửi và đăng nhập bằng tên đã cắt', async () => {
    const may = mayKhach();
    const trang = await may.mo('/login.html');
    await trang.guiForm('form-dang-ky', { ...DON, handle: ' thi-sinh ' });
    assert.equal(may.daGui(DANG_KY)[0].body.handle, 'thi-sinh');
    assert.equal(may.daGui(DANG_NHAP)[0].body.dinhDanh, 'thi-sinh');
});

test('TK-22 · trình duyệt không cho lưu dữ liệu: đăng nhập đúng mà không vào được thì nói đúng lý do, bấm lại được', async () => {
    const may = mayKhach();
    const trang = await may.mo('/login.html');
    for (const hong of ['chặn', 'đầy']) {
        may.khoHong = hong;
        await trang.guiForm('form-dang-nhap', { dinhDanh: 'thi-sinh', password: MOT });
        assert.match(trang.chu('thong-bao'), /^Trình duyệt không cho trang lưu dữ liệu/);
        assert.equal(trang.den, null);
    }
    may.khoHong = null;
    await trang.guiForm('form-dang-nhap');
    assert.equal(trang.den, '/');
});

test('TK-23 · bấm gửi lúc script chưa tải xong thì trình duyệt tự gửi form: mật khẩu và mã một lần không nằm trên đường dẫn', () => {
    const cacForm = readdirSync(new URL('../../main/resources/static/', import.meta.url)).filter((tep) => tep.endsWith('.html'))
        .flatMap((tep) => moi(docTrang(tep)).filter((e) => e.the === 'form'));
    const coBiMat = cacForm.filter((f) => moi(f).some((e) => e.thuoc.type === 'password' || e.thuoc.autocomplete === 'one-time-code'));
    assert.equal(coBiMat.length, 7);
    assert.deepEqual(coBiMat.filter((f) => f.thuoc.method !== 'post').map((f) => f.thuoc.id), []);
});
