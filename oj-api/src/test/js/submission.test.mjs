import assert from 'node:assert/strict';
import { test } from 'node:test';
import { dangNhap, id, json, moTrang } from './trang-gia.mjs';

let luot = 0;
async function moBaiNop(inContest) {
    dangNhap();
    await moTrang(`submission.js?luot=${++luot}`, '/submission.html?id=7', () => json({
        submissionId: 7, status: 'DONE', verdict: 'AC', score: 100, maxScore: 100, timeMs: 10, memoryKb: 1024,
        attempt: 1, inContest,
    }));
    return id('tinh-cho').textContent;
}

test('★ trang bài nộp luôn nói rõ bài có tính vào kỳ thi hay không', async () => {
    assert.equal(await moBaiNop(true), 'Bài này tính vào kỳ thi.');
    assert.equal(await moBaiNop(false), 'Bài luyện tập, không tính vào kỳ thi nào.');
});
