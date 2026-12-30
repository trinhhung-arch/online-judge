// Tài khoản ngay trước giờ thi: đăng ký, hồ sơ, đổi mật khẩu, xác thực hai lớp, xác minh email.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, NGON_NGU, PHIEN, TRANG_DE, json, lang, loi, matMang, mayCoDe, treo, trinhDuyet, troi } from './trinh-duyet-gia.mjs';

const CAPTCHA = 'GET /api/v1/auth/captcha';
const DANG_KY = 'POST /api/v1/auth/register';
const DANG_NHAP = 'POST /api/v1/auth/login';
const XONG = new Response(null, { status: 204 });
const MOT = 'x'.repeat(12);
const HAI = 'y'.repeat(12);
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

const HO_SO = 'GET /api/v1/me';
const LUU = 'PATCH /api/v1/me';
const DOI = 'POST /api/v1/me/password';
const HAI_LOP = '/api/v1/me/2fa';
const EMAIL = 'POST /api/v1/me/xac-minh-email';
const mayHoSo = (hoSo = {}, haiLop = MAU.haiLop) => mayCoDe().tra(HO_SO, { ...MAU.hoSo, ...hoSo })
    .tra(`GET ${HAI_LOP}`, haiLop).tra(LUU, XONG).tra(DOI, XONG);

test('TK-09 · hồ sơ: hiện đúng tên, email, vai trò và ngôn ngữ đang chọn', async () => {
    const trang = await mayHoSo({ preferredLanguageId: 2 }).mo('/ho-so.html');
    const dong = trang.o('chi-so-doc').children.map((e) => e.textContent);
    assert.deepEqual(dong.slice(0, 7), ['Tên đăng nhập', 'thi-sinh', 'Email', 'thi-sinh@example.test', 'Vai trò', 'Người dùng', 'Tham gia']);
    assert.match(dong[7], /12\/26$/);
    assert.deepEqual(dien(trang, 'form-ho-so'), { displayName: 'Thí sinh', preferredLanguageId: '2' });
    assert.deepEqual(trang.o('ngon-ngu').children.map((e) => e.textContent), ['Chưa chọn', 'C++20', 'Python 3']);
});

test('TK-10 · lưu hồ sơ: gửi tên đã cắt khoảng trắng và đúng ngôn ngữ; "Chưa chọn" thì bỏ ngôn ngữ ưa dùng', async () => {
    const may = mayHoSo({ preferredLanguageId: 2 });
    const trang = await may.mo('/ho-so.html');
    await trang.guiForm('form-ho-so', { displayName: '  Nguyễn Ất  ' });
    assert.equal(trang.chu('thong-bao'), 'Đã lưu hồ sơ.');
    await trang.guiForm('form-ho-so', { preferredLanguageId: '' });
    assert.deepEqual(may.daGui(LUU).map((y) => y.body),
        [{ displayName: 'Nguyễn Ất', preferredLanguageId: 2 }, { displayName: 'Nguyễn Ất', preferredLanguageId: null }]);
});

test('TK-10 · lưu hồ sơ bị từ chối hoặc rớt mạng: hiện đúng câu, giữ chữ đã gõ, bấm lại được', async () => {
    const may = mayHoSo().tra(LUU, loi(400, 'identity.ten_hien_thi_khong_hop_le', 'Tên hiển thị phải có từ 1 đến 64 ký tự.'), matMang, XONG);
    const trang = await may.mo('/ho-so.html');
    for (const cau of ['Tên hiển thị phải có từ 1 đến 64 ký tự.', 'Không lưu được hồ sơ.', 'Đã lưu hồ sơ.']) {
        await trang.guiForm('form-ho-so', { displayName: 'Tên mới' });
        assert.equal(trang.chu('thong-bao'), cau);
        assert.equal(trang.o('ten-hien-thi').value, 'Tên mới');
    }
});

test('TK-12 · đổi mật khẩu: hai ô lệch nhau thì không gửi; sai mật khẩu cũ thì vẫn đăng nhập; đúng thì sang đăng nhập lại, nháp còn', async () => {
    const may = mayHoSo().tra(DOI, loi(400, 'identity.sai_mat_khau_cu', 'Mật khẩu hiện tại không đúng.'), XONG);
    may.kho.set('oj.nhap.7.A-PLUS-B.cpp20', 'mã dở');
    const trang = await may.mo('/ho-so.html');
    await trang.guiForm('form-mat-khau', { matKhauCu: MOT, matKhauMoi: HAI, matKhauLai: MOT });
    assert.equal(trang.chu('thong-bao'), 'Hai ô mật khẩu mới không giống nhau.');
    assert.equal(trang.document.activeElement, trang.o('mat-khau-lai'));
    assert.equal(may.daGui(DOI).length, 0);
    await trang.guiForm('form-mat-khau', { matKhauLai: HAI });
    assert.equal(trang.chu('thong-bao'), 'Mật khẩu hiện tại không đúng.');
    assert.equal(may.phien().accessToken, 't1');
    await trang.guiForm('form-mat-khau');
    assert.deepEqual(may.daGui(DOI)[1].body, { matKhauCu: MOT, matKhauMoi: HAI });
    assert.equal(may.phien(), null);
    assert.equal(trang.den, '/login.html?vi-sao=doi-mat-khau');
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), 'mã dở');
});

test('TK-12 · sang trang đăng nhập sau khi đổi mật khẩu hoặc bật hai lớp: nói rõ vì sao phải đăng nhập lại', async () => {
    for (const [ly, cau] of [['doi-mat-khau', /^Đã đổi mật khẩu/], ['bat-hai-lop', /^Đã bật xác thực hai lớp/], ['<b>', /^$/]]) {
        const trang = await mayKhach().mo(`/login.html?vi-sao=${encodeURIComponent(ly)}`);
        assert.match(trang.chu('thong-bao'), cau);
    }
});

test('TK-13 · bật hai lớp: hiện khoá và mã QR, gõ sai mã thì thử lại, xong thì hiện mã dự phòng rồi mới đăng nhập lại', async () => {
    const may = mayHoSo().tra(`POST ${HAI_LOP}/bat-dau`, MAU.haiLopKhoa)
        .tra(`POST ${HAI_LOP}/xac-nhan`, loi(401, 'identity.totp_sai', 'Mã không đúng.'), MAU.haiLopMa);
    let daVe;
    const trang = await may.mo('/ho-so.html', { qrcode: () => ({ addData: (u) => { daVe = u; }, make() {}, createDataURL: () => 'data:x' }) });
    assert.match(trang.chu('hai-lop-trang-thai'), /^Đang TẮT/);
    await trang.guiForm('form-hai-lop-bat', { password: MOT });
    assert.deepEqual([trang.chu('hai-lop-bi-mat'), daVe], [MAU.haiLopKhoa.secretBase32, MAU.haiLopKhoa.otpauthUri]);
    assert.equal(trang.o('hai-lop-bat-mat-khau').value, '', 'mật khẩu không nằm lại trên trang');
    await trang.guiForm('form-hai-lop-xac-nhan', { ma: '000000' });
    assert.equal(trang.chu('thong-bao'), 'Mã không đúng.');
    assert.equal(trang.o('hai-lop-dang-ky').hidden, false);
    await trang.guiForm('form-hai-lop-xac-nhan', { ma: ' 123456 ' });
    assert.equal(may.daGui(`POST ${HAI_LOP}/xac-nhan`)[1].body.ma, '123456');
    assert.deepEqual(trang.o('hai-lop-danh-sach-ma').children.map((e) => e.textContent), MAU.haiLopMa.maDuPhong);
    assert.deepEqual([trang.chu('hai-lop-bi-mat'), may.phien(), trang.den], ['', null, null], 'chưa cất mã dự phòng thì chưa rời trang');
    await trang.bam('nut-da-luu-ma');
    assert.equal(trang.den, '/login.html?vi-sao=bat-hai-lop');
});

test('TK-13 · không nạp được bộ vẽ mã QR: vẫn gõ tay khoá được', async () => {
    const trang = await mayHoSo().tra(`POST ${HAI_LOP}/bat-dau`, MAU.haiLopKhoa).mo('/ho-so.html');
    await trang.guiForm('form-hai-lop-bat', { password: MOT });
    assert.equal(trang.o('hai-lop-qr').hidden, true);
    assert.equal(trang.chu('hai-lop-bi-mat'), MAU.haiLopKhoa.secretBase32);
});

test('TK-14 · tắt hai lớp: cần cả mật khẩu lẫn mã; sai thì vẫn đang bật', async () => {
    const may = mayHoSo({}, { daBat: true }).tra(`DELETE ${HAI_LOP}`, loi(401, 'identity.totp_sai', 'Mã không đúng.'), XONG);
    const trang = await may.mo('/ho-so.html');
    assert.match(trang.chu('hai-lop-trang-thai'), /^Đang BẬT/);
    await trang.guiForm('form-hai-lop-tat', { password: MOT, ma: '000000' });
    assert.equal(trang.o('hai-lop-bat').hidden, false);
    await trang.guiForm('form-hai-lop-tat', { password: MOT, ma: ' 123456 ' });
    assert.deepEqual(may.daGui(`DELETE ${HAI_LOP}`)[1].body, { password: MOT, ma: '123456' });
    assert.match(trang.chu('hai-lop-trang-thai'), /^Đang TẮT/);
    assert.equal(may.phien().accessToken, 't1');
});

test('TK-15 · xác minh email: xin mã, gõ sai thì gõ lại được, xin lại quá sớm thì nói phải chờ', async () => {
    const may = mayHoSo({ emailVerified: false })
        .tra(EMAIL, XONG, loi(429, 'identity.gui_lai_qua_nhanh', 'Thử lại sau 60 giây.', { 'Retry-After': '60' }))
        .tra(`${EMAIL}/xac-nhan`, loi(400, 'identity.ma_xac_minh_sai', 'Mã không đúng.'), XONG);
    const trang = await may.mo('/ho-so.html');
    assert.equal(trang.o('xac-minh-chua').hidden, false);
    assert.equal(trang.o('form-xac-minh').hidden, true);
    await trang.bam('nut-gui-ma');
    assert.match(trang.chu('thong-bao'), /^Đã gửi mã/);
    await trang.bam('nut-gui-ma');
    assert.equal(trang.chu('thong-bao'), 'Thử lại sau 60 giây.');
    assert.equal(trang.o('form-xac-minh').hidden, false, 'mã đã xin vẫn gõ được');
    await trang.guiForm('form-xac-minh', { ma: '000000' });
    assert.equal(trang.chu('thong-bao'), 'Mã không đúng.');
    await trang.guiForm('form-xac-minh', { ma: '123456' });
    assert.equal(trang.chu('xac-minh-trang-thai'), 'Email của bạn đã được xác minh.');
    assert.equal(trang.o('xac-minh-chua').hidden, true);
});

test('TK-16 · hồ sơ tải hỏng một phần: phần còn lại vẫn dùng được, chỗ hỏng nói rõ', async () => {
    const trang = await mayHoSo().tra('GET /api/v1/languages', matMang).tra(`GET ${HAI_LOP}`, loi(503, 'x', 'x')).mo('/ho-so.html');
    assert.equal(trang.o('ten-hien-thi').value, 'Thí sinh');
    assert.equal(trang.o('ngon-ngu').disabled, true);
    assert.equal(trang.chu('hai-lop-trang-thai'), 'Không đọc được trạng thái xác thực hai lớp.');
});

test('TK-17 · chưa đăng nhập mà mở hồ sơ: sang đăng nhập rồi quay lại hồ sơ', async () => {
    const chua = loi(401, 'auth.chua_dang_nhap', 'Cần đăng nhập.');
    const trang = await trinhDuyet({ phien: null }).tra(HO_SO, chua).tra(`GET ${HAI_LOP}`, chua).mo('/ho-so.html');
    assert.equal(trang.den, `/login.html?tiep=${encodeURIComponent('/ho-so.html')}`);
});

test('TK-18 · đổi ngôn ngữ ưa dùng ở hồ sơ: đề mở sau đó chọn sẵn ngôn ngữ ấy', async () => {
    const may = mayHoSo();
    may.tra(LUU, ({ body }) => { may.tra(HO_SO, { ...MAU.hoSo, ...body }); return XONG.clone(); });
    await (await may.mo('/ho-so.html')).guiForm('form-ho-so', { preferredLanguageId: '2' });
    const trang = await may.mo(TRANG_DE);
    await troi(100);
    assert.equal(trang.o('ngon-ngu').value, NGON_NGU[1].code);
});
