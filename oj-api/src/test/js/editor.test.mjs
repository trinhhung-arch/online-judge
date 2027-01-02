import assert from 'node:assert/strict';
import { cpSync, mkdtempSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';

// Node không có máy chủ nào phát /vendor/…: chép đúng những tệp trình duyệt sẽ tải rồi đổi đường ấy thành file://.
const TINH = fileURLToPath(new URL('../../main/resources/static/', import.meta.url));
const TAM = mkdtempSync(join(tmpdir(), 'o-soan-'));
process.on('exit', () => rmSync(TAM, { recursive: true, force: true }));
for (const [nguon, dich] of [['vendor/codemirror-1', 'vendor/codemirror-1'], ['js/editor.js', 'editor.js']]) {
    cpSync(join(TINH, nguon), join(TAM, dich), { recursive: true });
}
for (const tep of readdirSync(TAM, { recursive: true }).filter((t) => t.endsWith('.js'))) {
    const ma = readFileSync(join(TAM, tep), 'utf8');
    writeFileSync(join(TAM, tep), ma.replaceAll('/vendor/', `${pathToFileURL(TAM)}/vendor/`));
}
writeFileSync(join(TAM, 'package.json'), '{"type":"module"}');
const nap = (tep) => import(pathToFileURL(join(TAM, tep)));

const { napCodeMirror, napNgonNgu } = await nap('editor.js');
const { insertNewlineAndIndent, indentWithTab } = await nap('vendor/codemirror-1/@codemirror/commands@6.0.1/esm.js');
const { language } = await nap('vendor/codemirror-1/@codemirror/language@6.10.1/esm.js');
const { completionStatus } = await nap('vendor/codemirror-1/@codemirror/autocomplete@6.16.0/esm.js');

const cm = await napCodeMirror(() => {});

function go(lenh, ma, ngonNgu) {
    let state = cm.trangThai(ma, ngonNgu, false);
    state = state.update({ selection: { anchor: ma.length } }).state;
    assert.equal(lenh({ state, dispatch: (t) => { state = t.state; } }), true);
    return state.doc.toString();
}

for (const [code, ten, ma] of [['cpp20', 'cpp', 'int main() {'], ['py311', 'python', 'for i in range(3):'],
    ['java21', 'java', 'class Main {']]) {
    test(`★ SM-22 · ${code}: bộ CodeMirror trong vendor khớp nhau, nhận đúng ngôn ngữ, Enter và Tab thụt 4 dấu cách`, async () => {
        const ngonNgu = await napNgonNgu(code);
        assert.equal(cm.trangThai(ma, ngonNgu, false).facet(language).name, ten);
        assert.equal(go(insertNewlineAndIndent, ma, ngonNgu), `${ma}\n    `);
        assert.equal(go(indentWithTab.run, ma, ngonNgu), `    ${ma}`);
    });
}

test('SM-22 · gõ chữ không tự bật bảng gợi ý, vì bảng ấy đang mở thì Enter chèn gợi ý vào mã', async () => {
    const state = cm.trangThai('x = ', await napNgonNgu('py311'), false)
        .update({ changes: { from: 4, insert: 'o' }, selection: { anchor: 5 }, userEvent: 'input.type' }).state;
    assert.equal(completionStatus(state), null);
});

test('SM-22 · ngôn ngữ lạ vẫn soạn được, chỉ không tô màu; đổi ngôn ngữ và nền tối không mất mã đang gõ', async () => {
    const thuong = await napNgonNgu('pascal');
    assert.deepEqual(thuong, []);
    let state = cm.trangThai('x', thuong, false);
    assert.equal(state.facet(language), null);
    for (const doi of [cm.doiNgonNgu(await napNgonNgu('py311')), cm.doiNen(true)]) state = state.update(doi).state;
    assert.equal(state.facet(language).name, 'python');
    assert.equal(state.facet(cm.EditorView.darkTheme), true);
    assert.equal(state.doc.toString(), 'x');
});
