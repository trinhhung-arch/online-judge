// Trang hồ sơ: thông tin, ngôn ngữ ưa dùng, mật khẩu, xác thực hai lớp, xác minh email.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAU, NGON_NGU, TRANG_DE, json, lang, loi, matMang, mayCoDe, treo, trinhDuyet, troi } from './trinh-duyet-gia.mjs';

const XONG = new Response(null, { status: 204 });
const MOT = 'x'.repeat(12);
const HAI = 'y'.repeat(12);
const dien = (trang, form) => Object.fromEntries(Object.entries(trang.o(form).elements).map(([ten, e]) => [ten, e.value]));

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

test('TK-21 · lưu tên khi danh sách ngôn ngữ chưa tải xong hoặc tải hỏng: ngôn ngữ ưa dùng giữ nguyên; tải xong thì đổi được', async () => {
    for (const hong of [false, true]) {
        const cham = treo();
        const may = mayHoSo({ preferredLanguageId: 2 }).tra('GET /api/v1/languages', hong ? matMang : cham.traLoi);
        const trang = await may.mo('/ho-so.html');
        assert.equal(trang.o('ngon-ngu').disabled, true);
        await trang.guiForm('form-ho-so', { displayName: 'Tên mới' });
        assert.deepEqual(may.daGui(LUU)[0].body, { displayName: 'Tên mới', preferredLanguageId: 2 });
        if (hong) continue;
        cham.xong(json(MAU.ngonNgu));
        await lang();
        assert.deepEqual([trang.o('ngon-ngu').disabled, trang.o('ngon-ngu').value], [false, '2']);
        await trang.guiForm('form-ho-so', { preferredLanguageId: '1' });
        assert.equal(may.daGui(LUU)[1].body.preferredLanguageId, 1);
    }
});

test('TK-21 · hồ sơ chưa tải xong hoặc tải hỏng: chưa lưu được, kẻo ghi đè bằng ô trống', async () => {
    for (const hoSo of [treo().traLoi, matMang]) {
        const may = mayHoSo().tra(HO_SO, hoSo);
        const trang = await may.mo('/ho-so.html');
        await trang.guiForm('form-ho-so', { displayName: 'Tên mới' });
        assert.equal(may.daGui(LUU).length, 0);
    }
});
