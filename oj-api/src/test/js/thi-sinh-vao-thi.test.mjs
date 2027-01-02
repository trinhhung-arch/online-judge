import assert from 'node:assert/strict';
import { test } from 'node:test';
import { HE_THONG, MAU, PHIEN, json, lang, loi, luongGia, matMang, treo, trinhDuyet, troi } from './trinh-duyet-gia.mjs';

const TRANG = '/contest.html?slug=thi-thu';
const KY_THI = 'GET /api/v1/contests/thi-thu';
const DANG_KY = 'POST /api/v1/contests/5/register';
const DANG_NHAP = 'POST /api/v1/auth/login';
const chiTiet = (o = {}) => ({ ...MAU.kyThi, cacDe: [], ...o });
const BANG = { contestId: 5, format: 'ICPC', dongBang: false, top: [], cuaToi: null, hangCuaToi: null, quanhToi: [] };

const DANG_THI = { trangThai: 'DANG_CHAY', cacDe: MAU.kyThi.cacDe };
const HET_HAN = loi(401, 'auth.token_het_han', 'Hết hạn.');
const LAM_MOI = 'POST /api/v1/auth/refresh';
const nhacNho = (trang) => (trang.o('vi-sao-trong').hidden ? '' : trang.chu('vi-sao-trong'));
const lienKet = (trang) => trang.o('vi-sao-trong').children.at(-1).href;

const mayThi = (tuyChon, ...kyThi) => trinhDuyet(tuyChon)
    .tra(KY_THI, ...kyThi)
    .tra('GET /api/v1/contests/5/standings', BANG)
    .tra('GET /api/v1/contests/5/standings/stream', luongGia().traLoi)
    .tra('GET /api/v1/me', {});

test('VP-01 · lịch thi: tên, thể thức, trạng thái, nhắc kỳ nào cần đăng ký; thí sinh không thấy form tạo', async () => {
    const may = trinhDuyet().tra('GET /api/v1/contests', {
        items: [MAU.dongKyThi, { ...MAU.dongKyThi, slug: 'mo', title: 'Mở', registrationRequired: false, trangThai: 'DANG_CHAY' },
            { ...MAU.dongKyThi, title: 'Xong', format: 'IOI', trangThai: 'DA_KET_THUC' }], nextCursor: null,
    });
    const trang = await may.mo('/contests.html');
    const cac = trang.dong('bang');
    assert.deepEqual(cac.map((d) => [d[0], d[1], d[4]]), [
        ['Thi thửCần đăng ký trước', 'ICPC', 'Chưa bắt đầu'],
        ['Mở', 'ICPC', 'Đang diễn ra'],
        ['XongCần đăng ký trước', 'IOI', 'Đã kết thúc'],
    ]);
    assert.equal(trang.o('bang').children[1].children[0].children[0].href, '/contest.html?slug=mo');
    assert.equal(trang.o('khu-tao').hidden, true);
});

test('VP-02 · chưa tới giờ: không lộ đề nào, ghi rõ giờ mở', async () => {
    const trang = await mayThi({}, chiTiet({ daDangKy: true })).mo(TRANG);
    assert.match(trang.chu('vi-sao-trong'), /^Kỳ thi chưa bắt đầu\. Đề bài mở lúc .*\d/);
    assert.deepEqual(trang.dong('bang-de'), []);
    assert.match(trang.chu('tom-tat'), /Bạn đã đăng ký\./);
    assert.equal(trang.o('dang-ky').hidden, true);
});

test('VP-03 · đăng ký: gửi đúng kỳ thi một lần dù bấm ba lần, báo thành công, nút biến mất', async () => {
    const cham = treo();
    const may = mayThi({}, chiTiet()).tra(DANG_KY, cham.traLoi);
    const trang = await may.mo(TRANG);
    for (let i = 0; i < 3; i++) await trang.bam('dang-ky');
    assert.equal(may.daGui(DANG_KY).length, 1);
    cham.xong(new Response(null, { status: 204 }));
    await lang();
    assert.equal(trang.chu('thong-bao'), 'Đã đăng ký. Hẹn gặp bạn lúc bắt đầu.');
    assert.equal(trang.o('dang-ky').hidden, true);
});

test('VP-04 · đăng ký không được (đã bắt đầu, mất mạng): nói rõ vì sao, bấm lại được', async () => {
    const may = mayThi({}, chiTiet()).tra(DANG_KY,
        loi(409, 'contest.da_bat_dau', 'Kỳ thi đã bắt đầu, không đăng ký được nữa.'), matMang);
    const trang = await may.mo(TRANG);
    await trang.bam('dang-ky');
    assert.equal(trang.chu('thong-bao'), 'Kỳ thi đã bắt đầu, không đăng ký được nữa.');
    await trang.bam('dang-ky');
    assert.equal(trang.chu('thong-bao'), 'Không đăng ký được.');
    assert.equal(trang.o('dang-ky').disabled, false);
});

test('VP-05 · trong giờ thi: đủ đề theo nhãn, liên kết đúng, không có cột của người ra đề', async () => {
    const trang = await mayThi({}, chiTiet({ daDangKy: true, trangThai: 'DANG_CHAY', cacDe: MAU.kyThi.cacDe })).mo(TRANG);
    assert.deepEqual(trang.dong('bang-de').map((d) => d.slice(0, 3)), [['A', 'A-PLUS-B', '100'], ['B', 'C&D', '200']]);
    const cac = trang.o('bang-de').children;
    assert.deepEqual(cac.map((tr) => tr.children[1].children[0].href),
        ['/problem.html?code=A-PLUS-B', '/problem.html?code=C%26D']);
    assert.ok(cac.every((tr) => tr.children.slice(3).every((td) => td.hidden)));
    assert.ok(trang.document.querySelectorAll('th.chi-ra-de').every((th) => th.hidden));
    assert.deepEqual([trang.o('khu-ra-de').hidden, trang.o('khu-cong-bo').hidden], [true, true]);
});

// Như máy chủ thật: trang kỳ thi là trang công khai nhưng token quá hạn vẫn bị trả 401.
function mayCoHanToken(o) {
    const may = { conHan: PHIEN.accessToken, chiTiet: o, hong: null };
    may.may = mayThi({}, ({ headers }) => (headers.Authorization === `Bearer ${may.conHan}`
        ? json(chiTiet({ ...may.chiTiet, daDangKy: true })) : HET_HAN.clone()))
        .tra(LAM_MOI, () => may.hong?.() ?? json({ ...PHIEN, accessToken: may.conHan }));
    return may;
}

test('VP-06 · token quá hạn khi mở trang kỳ thi: tự làm mới, vẫn nhận ra thí sinh đã đăng ký', async () => {
    for (const o of [{}, DANG_THI]) {
        const m = mayCoHanToken(o);
        m.conHan = 't2';
        const trang = await m.may.mo(TRANG);
        assert.match(trang.chu('tom-tat'), /Bạn đã đăng ký\./);
        assert.equal(trang.o('dang-ky').hidden, true);
        assert.doesNotMatch(nhacNho(trang), /đăng ký/);
    }
});

test('VP-22 · token hết hạn trong lúc chờ mở đề, máy chủ còn đang nghẽn: không bao giờ báo người đã đăng ký là chưa đăng ký', async () => {
    const m = mayCoHanToken({ bayGio: MAU.kyThi.startsAt });
    const trang = await m.may.mo(TRANG);
    m.conHan = 't2';
    m.chiTiet = DANG_THI;
    m.hong = () => loi(503, 'x', 'x');
    await troi(5000);
    assert.match(nhacNho(trang), /^Kỳ thi chưa bắt đầu/, 'chưa chắc là ai thì giữ nguyên trang rồi hỏi lại');
    m.hong = null;
    await troi(5000);
    assert.equal(nhacNho(trang), '');
    assert.match(trang.chu('tom-tat'), /Đang diễn ra.*Bạn đã đăng ký\./);
    assert.equal(trang.dong('bang-de').length, 2);
});

test('VP-07, GD-04 · kỳ thi không có, mất mạng hoặc đường dẫn thiếu tham số: đầu trang nói không mở được', async () => {
    for (const [hong, cau, diaChi] of [
        [loi(404, 'contest.not_found', 'Không tìm thấy kỳ thi này.'), 'Không tìm thấy kỳ thi này.', TRANG],
        [matMang, 'Không tải được kỳ thi.', TRANG], [null, 'Thiếu tham số kỳ thi trên đường dẫn.', '/contest.html']]) {
        const trang = await mayThi({}, hong).mo(diaChi);
        assert.equal(trang.chu('thong-bao'), cau);
        assert.equal(trang.chu('tieu-de'), 'Không mở được kỳ thi');
    }
});

test('GD-06 · khách mở kỳ thi cần đăng ký: được mời đăng nhập, xong thì về đúng kỳ thi', async () => {
    for (const [kyThi, cau] of [[chiTiet(), /^Kỳ thi chưa bắt đầu\..* Phải đăng ký trước giờ đó mới vào thi được\. Đăng nhập để đăng ký$/],
        [chiTiet(DANG_THI), /^Đề chỉ mở cho thí sinh đã đăng ký\. Bạn chưa đăng nhập\. Đăng nhập để vào thi$/]]) {
        const trang = await mayThi({ phien: null }, kyThi).mo(TRANG);
        assert.match(nhacNho(trang), cau);
        assert.equal(lienKet(trang), `/login.html?tiep=${encodeURIComponent(TRANG)}`);
    }
    assert.match(nhacNho(await mayThi({}, chiTiet()).mo(TRANG)), /Trang tự hiện đề khi tới giờ\. $/, 'đã đăng nhập thì có nút đăng ký, không mời nữa');
});

test('GD-10 · chưa đăng ký mà kỳ thi đang chạy: nói vì sao không mở được đề', async () => {
    const trang = await mayThi({}, chiTiet(DANG_THI)).mo(TRANG);
    assert.equal(nhacNho(trang), 'Bạn chưa đăng ký kỳ thi này nên không mở được đề. Đăng ký đã đóng khi kỳ thi bắt đầu.');
    assert.equal(trang.dong('bang-de').length, 2);
});

test('GD-06, GD-10 · người mở được đề thì không bị nhắc: kỳ thi tự do, đã hết giờ, đã đăng ký, người ra đề', async () => {
    for (const [phien, o] of [[null, { registrationRequired: false }], [null, { trangThai: 'DA_KET_THUC' }],
        [PHIEN, { trangThai: 'DA_KET_THUC' }], [PHIEN, { daDangKy: true }], [PHIEN, { duocSoan: true }]]) {
        const trang = await mayThi({ phien }, chiTiet({ ...DANG_THI, ...o })).tra(DS_DE, trangDe([])).mo(TRANG);
        assert.equal(nhacNho(trang), '', JSON.stringify(o));
    }
});

test('MP-20 · mất hẳn phiên, trong lúc chờ mở đề hay từ trước khi mở trang: kỳ thi vẫn hiện, kèm lời mời đăng nhập lại', async () => {
    const luotSau = [HET_HAN, chiTiet(DANG_THI)];
    for (const kyThi of [[chiTiet({ daDangKy: true, bayGio: MAU.kyThi.startsAt }), ...luotSau], luotSau]) {
        const may = mayThi({}, ...kyThi).tra(LAM_MOI, loi(401, 'identity.phien_khong_hop_le', 'x'));
        const trang = await may.mo(TRANG);
        if (kyThi !== luotSau) assert.match(nhacNho(trang), /^Kỳ thi chưa bắt đầu/);
        await troi(10_000);
        assert.equal(may.phien(), null);
        assert.equal(nhacNho(trang), 'Đề chỉ mở cho thí sinh đã đăng ký. Bạn không còn đăng nhập. Đăng nhập để vào thi');
        assert.doesNotMatch(trang.chu('tom-tat'), /đã đăng ký/);
    }
});

const captcha = (may) => may.tra('GET /api/v1/auth/captcha', { enabled: false, siteKey: null });
const mayKhach = () => captcha(trinhDuyet({ phien: null }));
const GO = { dinhDanh: 'thi-sinh', password: 'x'.repeat(12) };

test('VP-08 · đăng nhập xong quay lại đúng đề đang làm dở, nháp còn nguyên', async () => {
    const may = mayKhach().tra(DANG_NHAP, PHIEN);
    may.kho.set('oj.nhap.A-PLUS-B.cpp20', 'mã dở');
    const trang = await may.mo(`/login.html?tiep=${encodeURIComponent('/problem.html?code=A-PLUS-B')}`);
    await trang.guiForm('form-dang-nhap', GO);
    assert.equal(trang.den, '/problem.html?code=A-PLUS-B');
    assert.equal(may.phien().accessToken, 't1');
    assert.equal(may.nhap('A-PLUS-B', 'cpp20'), 'mã dở');
});

test('GD-06 · nút Đăng nhập trên thanh đầu trang cũng đưa về trang đang xem; ở trang đăng nhập thì không tự quay vòng', async () => {
    for (const [diaChi, dich] of [[TRANG, `/login.html?tiep=${encodeURIComponent(TRANG)}`],
        [`/login.html?tiep=${encodeURIComponent(TRANG)}`, '/login.html']]) {
        const trang = await captcha(mayThi({ phien: null }, chiTiet())).mo(diaChi);
        const nut = trang.document.body.querySelector('header').children[2].children[0];
        assert.deepEqual([nut.textContent, nut.href], ['Đăng nhập', dich]);
    }
});

test('VP-09 · đường quay lại trỏ ra ngoài: đưa về trang chủ, không đưa thí sinh sang nơi khác', async () => {
    for (const tiep of ['https://evil.example/', '//evil.example', '/\\evil.example', 'javascript:alert(1)', 'data:text/html,x']) {
        const trang = await mayKhach().tra(DANG_NHAP, PHIEN).mo(`/login.html?tiep=${encodeURIComponent(tiep)}`);
        await trang.guiForm('form-dang-nhap', GO);
        assert.equal(trang.den, '/', tiep);
    }
});

test('VP-10 · sai mật khẩu, bị khoá tạm, mất mạng: đúng câu báo, không lưu phiên, thử lại được', async () => {
    const may = mayKhach().tra(DANG_NHAP, loi(401, 'identity.sai_dang_nhap', 'Sai tên đăng nhập hoặc mật khẩu.'),
        loi(429, 'identity.thu_qua_nhieu', 'Thử quá nhiều lần. Chờ 15 phút.', { 'Retry-After': '900' }), matMang);
    const trang = await may.mo('/login.html');
    for (const cau of ['Sai tên đăng nhập hoặc mật khẩu.', 'Thử quá nhiều lần. Chờ 15 phút.', 'Không kết nối được máy chủ.']) {
        await trang.guiForm('form-dang-nhap', GO);
        assert.equal(trang.chu('thong-bao'), cau);
        assert.equal(trang.o('form-dang-nhap').querySelector('button[type=submit]').disabled, false);
    }
    assert.equal(may.phien(), null);
    assert.equal(trang.den, null);
});

test('VP-11 · tài khoản bật hai lớp: hiện ô nhập mã, gửi lại kèm mã là vào', async () => {
    const may = mayKhach().tra(DANG_NHAP, loi(401, 'identity.can_totp', 'Cần mã.'), PHIEN);
    const trang = await may.mo('/login.html');
    assert.equal(trang.o('nhom-hai-lop').hidden, true);
    await trang.guiForm('form-dang-nhap', GO);
    assert.equal(trang.o('nhom-hai-lop').hidden, false);
    assert.equal(trang.document.activeElement, trang.o('ma-hai-lop'));
    await trang.guiForm('form-dang-nhap', { maHaiLop: '123456' });
    assert.equal(may.daGui(DANG_NHAP)[1].body.maHaiLop, '123456');
    assert.equal(trang.den, '/');
});

test('VP-12 · bấm đăng nhập ba lần liền: một yêu cầu, không tự làm mình bị khoá', async () => {
    const cham = treo();
    const may = mayKhach().tra(DANG_NHAP, cham.traLoi);
    const trang = await may.mo('/login.html');
    for (let i = 0; i < 3; i++) await trang.guiForm('form-dang-nhap', GO);
    cham.xong(json(PHIEN));
    await lang();
    assert.equal(may.daGui(DANG_NHAP).length, 1);
    assert.equal(trang.den, '/');
});

const DS_DE = 'GET /api/v1/problems';
const trangDe = (items, nextCursor = null) => json({ items, nextCursor });

test('VP-13 · danh sách đề: đủ cột, đánh dấu đề đã giải cho cả trình đọc màn hình, không có cột của người ra đề', async () => {
    const trang = await trinhDuyet().tra(DS_DE, trangDe([MAU.dongDe, { ...MAU.dongDe, code: 'C&D', daGiai: true }])).mo('/index.html');
    assert.deepEqual(trang.dong('bang').map((d) => d.slice(0, 5)),
        [['A-PLUS-B', 'A cộng B', '1000 ms', '256 MB', '—'], ['C&D', 'A cộng B', '1000 ms', '256 MB', '✔']]);
    const cac = trang.o('bang').children;
    assert.equal(cac[1].children[0].children[0].href, '/problem.html?code=C%26D');
    assert.deepEqual(cac.map((tr) => tr.children[4].children[0].thuoc['aria-label']), ['Chưa giải', 'Đã giải']);
    assert.ok(cac.every((tr) => tr.children[5].hidden));
});

test('VP-14 · lọc đề: gửi đúng tag và trạng thái, "Tải thêm" giữ nguyên bộ lọc, không có đề nào thì nói', async () => {
    const may = trinhDuyet().tra(DS_DE, trangDe([MAU.dongDe]), trangDe([MAU.dongDe], '9'), trangDe([]), trangDe([]));
    const trang = await may.mo('/index.html');
    await trang.guiForm('loc', { tag: ' đồ thị ', daGiai: 'false' });
    await trang.bam('them');
    assert.deepEqual(may.daGui(DS_DE).map((y) => Object.fromEntries(y.q)),
        [{}, { tag: 'đồ thị', daGiai: 'false' }, { tag: 'đồ thị', daGiai: 'false', cursor: '9' }]);
    assert.equal(trang.o('them').hidden, true);
    await trang.guiForm('loc');
    assert.equal(trang.chu('thong-bao'), 'Chưa có đề nào khớp bộ lọc.');
});

test('VP-15 · danh sách đề không tải được: báo rõ, bấm Lọc lại là có đề', async () => {
    const trang = await trinhDuyet().tra(DS_DE, matMang, trangDe([MAU.dongDe])).mo('/index.html');
    assert.equal(trang.chu('thong-bao'), 'Không tải được danh sách đề.');
    await trang.guiForm('loc');
    assert.equal(trang.chu('thong-bao'), '');
    assert.equal(trang.dong('bang').length, 1);
});

test('VP-16 · khách xem được danh sách đề, nhưng ô "đã giải" khoá lại kèm lời mời đăng nhập', async () => {
    const trang = await trinhDuyet({ phien: null }).tra(DS_DE, trangDe([MAU.dongDe])).mo('/index.html');
    assert.equal(trang.dong('bang').length, 1);
    assert.equal(trang.o('da-giai').disabled, true);
    assert.equal(trang.o('da-giai').keBen.textContent, 'Đăng nhập để lọc theo bài đã giải.');
});

const TRANG_THAI = 'GET /api/v1/status';

test('HT-01 · trang trạng thái: bình thường, bảo trì, không còn máy chấm; khách cũng xem được', async () => {
    for (const [o, tieuDe, moTa] of [
        [{ mayChamSong: 2 }, 'Hoạt động bình thường', /2 máy chấm đang online/],
        [{ dangNhanBai: false }, 'Đang bảo trì — tạm ngừng nhận bài nộp', /Bài đã nộp trước đó vẫn đang được chấm/],
        [{ mayChamSong: 0 }, 'Nhận bài, nhưng chưa có máy chấm nào online', /Không bài nào bị mất/],
    ]) {
        const trang = await trinhDuyet({ phien: null }).tra(TRANG_THAI, { ...HE_THONG, ...o }).mo('/trang-thai.html');
        assert.equal(trang.chu('tieu-de-nhan'), tieuDe);
        assert.match(trang.chu('mo-ta-nhan'), moTa);
    }
});

test('HT-02 · thời gian chờ hiện bằng đơn vị đọc được', async () => {
    for (const [ms, chu] of [[0, '0 ms'], [999, '999 ms'], [1000, '1 giây'], [59_400, '59 giây'],
        [59_600, '1 phút 0 giây'], [185_000, '3 phút 5 giây']]) {
        const trang = await trinhDuyet().tra(TRANG_THAI, { ...HE_THONG, choUocTinhMs: ms }).mo('/trang-thai.html');
        assert.equal(trang.dong('bang').at(-1)[1], chu);
    }
});

test('VH-04 · không còn máy chấm nào: để trống thời gian chờ ước tính, số ấy giả định có máy đang chấm', async () => {
    const trang = await trinhDuyet().tra(TRANG_THAI, { ...HE_THONG, mayChamSong: 0, dangCho: 3, choUocTinhMs: 600 })
        .mo('/trang-thai.html');
    const uocTinh = trang.dong('bang').at(-1);
    assert.equal(uocTinh[0], 'Chờ ước tính');
    assert.equal(uocTinh[1], '—');
});

test('HT-03 · máy chủ chết rồi sống lại: báo mất liên lạc, tự hồi phục sau 10 giây', async () => {
    const trang = await trinhDuyet().tra(TRANG_THAI, matMang, HE_THONG).mo('/trang-thai.html');
    assert.equal(trang.chu('tieu-de-nhan'), 'Không liên lạc được với máy chủ');
    await troi(10_000);
    assert.equal(trang.chu('tieu-de-nhan'), 'Hoạt động bình thường');
    assert.equal(trang.chu('thong-bao'), '');
});
