import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dangNhap, id, json, lang, moTrang } from './trang-gia.mjs';

dangNhap('ADMIN');
let ma = 200;
await moTrang('quan-tri.js', '/quan-tri.html', (url) => {
    if (url.endsWith('/role')) return json({ code: 'x', message: 'Không hạ được ADMIN cuối cùng' }, ma);
    if (url.includes('/admin/users')) {
        return json({ items: [{ id: 9, handle: 'u', displayName: 'U', vaiTro: 'USER', trangThai: 'ACTIVE' }] });
    }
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
