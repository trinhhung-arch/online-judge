import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dangNhap, json, moTrang, phienDaLuu } from './trang-gia.mjs';

let lamMoi;
const { goi } = await moTrang('api.js', '/', (url) => (url.endsWith('/auth/refresh')
    ? lamMoi() : json({ code: 'auth.token_het_han', message: 'Phiên hết hạn' }, 401)));

test('★ làm mới phiên gặp 429, 503 hay mất mạng: giữ phiên, báo đúng lý do', async () => {
    for (const ma of [429, 503]) {
        dangNhap();
        lamMoi = () => json({ code: 'x', message: 'Chờ một chút' }, ma, { 'Retry-After': '60' });
        await assert.rejects(goi('/a'), { status: ma, message: 'Chờ một chút', retryAfter: '60' });
        assert.equal(phienDaLuu()?.refreshToken, 'r');
    }
    lamMoi = () => { throw new TypeError('mất mạng'); };
    await assert.rejects(goi('/a'), TypeError);
    assert.equal(phienDaLuu()?.refreshToken, 'r');
});

test('refresh token bị từ chối (401): xoá phiên', async () => {
    dangNhap();
    lamMoi = () => json({ code: 'identity.phien_khong_hop_le' }, 401);
    await assert.rejects(goi('/a'), { status: 401, code: 'auth.token_het_han' });
    assert.equal(phienDaLuu(), null);
});
