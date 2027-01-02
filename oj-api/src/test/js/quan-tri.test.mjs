import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dangNhap, id, json, lang, moTrang } from './trang-gia.mjs';

dangNhap('ADMIN');
let ma = 200;
let soLieu = {};
await moTrang('quan-tri.js', '/quan-tri.html', (url) => {
    if (url.endsWith('/role')) return json({ code: 'x', message: 'Không hạ được ADMIN cuối cùng' }, ma);
    if (url.includes('/admin/users')) {
        return json({ items: [{ id: 9, handle: 'u', displayName: 'U', vaiTro: 'USER', trangThai: 'ACTIVE' }] });
    }
    if (url.endsWith('/admin/ops')) return json(soLieu);
    return json(url.endsWith('/settings') ? [] : {});
});

test('★ đặt vai trò: kết quả còn trên màn hình sau khi danh sách tải lại', async () => {
    for (const [status, cau] of [[409, /ADMIN cuối cùng/], [200, /^u giờ là/]]) {
        ma = status;
        const [hang] = id('bang-nguoi-dung').children;
        await hang.children[5].children[0].children[0].ban('click');
        await lang();
        assert.match(id('thong-bao').textContent, cau);
    }
});

test('UI-32, UI-33 · tên hiển thị nằm trong khung riêng, ký tự đảo chiều trong tên không làm rối ô bên cạnh', () => {
    const [ten] = id('bang-nguoi-dung').children[0].children[2].children;
    assert.deepEqual([ten.tagName, ten.textContent], ['BDI', 'U']);
});

test('★ DS-26 · số lệch bảng xếp hạng chỉ rõ kỳ thi nào lệch, bấm vào là tới', async () => {
    const oLech = () => {
        const con = id('bang-so').children;
        return con[con.findIndex((c) => c.textContent === 'Lệch bảng xếp hạng') + 1];
    };
    const noi = () => oLech().children.filter((c) => c.href).map((a) => [a.textContent, a.href]);

    soLieu = { drift: 3, kyThiLech: { 'thang-12': 1, 'a&b': 2 } };
    await id('lam-moi').ban('click');
    assert.equal(oLech().textContent, '3');
    assert.deepEqual(noi(), [['thang-12: 1 dòng', '/contest.html?slug=thang-12'],
        ['a&b: 2 dòng', '/contest.html?slug=a%26b']]);

    soLieu = { drift: 0, kyThiLech: {} };
    await id('lam-moi').ban('click');
    assert.equal(oLech().textContent, '0');
    assert.deepEqual(noi(), []);
});

test('TQ-15 · hai số đếm lại từ đầu khi API khởi động thì nhãn nói rõ đếm từ lúc nào', async () => {
    soLieu = { baiDaCham: 142, tiLeIe: 0.01 };
    await id('lam-moi').ban('click');
    const con = id('bang-so').children;
    const nhan = (so) => con[con.findIndex((c) => c.textContent === so) - 1].textContent;
    assert.match(nhan('142'), /từ lúc API khởi động$/);
    assert.match(nhan('1.00%'), /từ lúc API khởi động$/);
});
