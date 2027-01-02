// Sửa tệp nào trong thư mục này thì đổi tên cả thư mục: trình duyệt giữ tệp cũ tới một năm.
const BO = '/vendor/codemirror-1';
const nap = (goi) => import(`${BO}/${goi}/esm.js`);

const NGON_NGU = {
    cpp20: () => nap('@codemirror/lang-cpp@6.0.2').then((m) => m.cpp()),
    py311: () => nap('@codemirror/lang-python@6.1.6').then((m) => m.python()),
    java21: () => nap('@codemirror/lang-java@6.0.1').then((m) => m.java()),
};

const KIEU = {
    '&': { height: '55vh', fontSize: '14px', color: 'var(--chu)' },
    '&.cm-focused': { outline: 'none' },
    '.cm-scroller': { overflow: 'auto', fontFamily: 'var(--chu-may)' },
    '.cm-content': { caretColor: 'var(--chu)' },
    '.cm-cursor, .cm-dropCursor': { borderLeftColor: 'var(--chu)' },
    '.cm-gutters': {
        backgroundColor: 'var(--nen-phu)', color: 'var(--chu-nhat)', borderRight: '1px solid var(--vien)',
    },
    '.cm-activeLine, .cm-activeLineGutter': { backgroundColor: 'var(--noi-bat)' },
    '.cm-selectionBackground, &.cm-focused > .cm-scroller > .cm-selectionLayer .cm-selectionBackground': {
        background: 'var(--nhan)', opacity: '.25',
    },
    // app.css đặt màu chữ riêng cho phần bôi chọn, và luật ấy lọt được vào shadow root.
    '.cm-line::selection, .cm-line ::selection': { color: 'currentcolor' },
};

export async function napNgonNgu(code) {
    try {
        return await NGON_NGU[code]?.() ?? [];
    } catch {
        return [];
    }
}

// Không đụng tới trang, để test dựng thử được bằng Node.
export async function napCodeMirror(onThayDoi) {
    const [{ basicSetup }, { EditorView, keymap }, { EditorState, Compartment }, { indentWithTab },
        { HighlightStyle, syntaxHighlighting, indentUnit }, { autocompletion }, { tags }] = await Promise.all([
        'codemirror@6.0.1', '@codemirror/view@6.34.1', '@codemirror/state@6.4.1',
        '@codemirror/commands@6.0.1', '@codemirror/language@6.10.1', '@codemirror/autocomplete@6.16.0',
        '@lezer/highlight@1.2.0'].map(nap));
    const oNgonNgu = new Compartment();
    const oNen = new Compartment();
    const chung = [
        basicSetup,
        keymap.of([indentWithTab]),
        // Bảng gợi ý mà tự bật thì Enter chèn gợi ý vào mã thay vì xuống dòng; cần gợi ý thì bấm Ctrl+Space.
        autocompletion({ activateOnTyping: false }),
        indentUnit.of('    '),
        syntaxHighlighting(HighlightStyle.define([
            { tag: [tags.keyword, tags.typeName], color: 'var(--nhan)' },
            { tag: tags.string, color: 'var(--ac)' },
            { tag: [tags.number, tags.bool, tags.meta], color: 'var(--cho)' },
            { tag: tags.comment, color: 'var(--chu-nhat)', fontStyle: 'italic' },
            { tag: tags.invalid, color: 'var(--sai)' },
        ])),
        EditorView.lineWrapping,
        EditorView.theme(KIEU),
        EditorView.contentAttributes.of({ 'aria-label': 'Mã nguồn. Bấm Esc rồi Tab để rời ô soạn.' }),
        EditorView.updateListener.of((v) => { if (v.docChanged) onThayDoi(); }),
    ];
    return {
        EditorView,
        trangThai: (ma, ngonNgu, nenToi) => EditorState.create({
            doc: ma,
            extensions: [chung, oNgonNgu.of(ngonNgu), oNen.of(EditorView.darkTheme.of(nenToi))],
        }),
        doiNgonNgu: (ngonNgu) => ({ effects: oNgonNgu.reconfigure(ngonNgu) }),
        doiNen: (nenToi) => ({ effects: oNen.reconfigure(EditorView.darkTheme.of(nenToi)) }),
    };
}

async function ganCodeMirror(khung, onThayDoi, ngonNguBanDau) {
    // CodeMirror đặt kiểu dáng qua adoptedStyleSheets của shadow root; cách kia là thẻ <style>, mà CSP chặn.
    if (!document.adoptedStyleSheets) throw new Error('trình duyệt không có adoptedStyleSheets');
    const [cm, banDau] = await Promise.all([napCodeMirror(onThayDoi), napNgonNgu(ngonNguBanDau)]);
    let ngonNgu = banDau;
    let dangChon = ngonNguBanDau;
    const nenToi = matchMedia('(prefers-color-scheme: dark)');
    const trangThai = (ma) => cm.trangThai(ma, ngonNgu, nenToi.matches);

    const vo = document.createElement('div');
    khung.append(vo);
    const editor = new cm.EditorView({ state: trangThai(''), parent: vo.attachShadow({ mode: 'open' }) });
    nenToi.addEventListener('change', () => editor.dispatch(cm.doiNen(nenToi.matches)));

    const cachRoi = document.createElement('p');
    cachRoi.className = 'goi-y';
    cachRoi.textContent = 'Phím Tab thụt dòng. Rời ô soạn bằng bàn phím: bấm Esc rồi Tab.';
    khung.after(cachRoi);

    return {
        doc: () => editor.state.doc.toString(),
        dat: (ma) => editor.setState(trangThai(ma)),
        doiNgonNgu: async (code) => {
            dangChon = code;
            const moi = await napNgonNgu(code);
            if (dangChon !== code) return;
            ngonNgu = moi;
            editor.dispatch(cm.doiNgonNgu(moi));
        },
    };
}

export async function gan(khung, textarea, { onThayDoi, ngonNguBanDau }) {
    try {
        return await ganCodeMirror(khung, onThayDoi, ngonNguBanDau);
    } catch (e) {
        console.warn('Trình soạn mã: không dựng được CodeMirror, dùng textarea thường —', e);
        textarea.hidden = false;
        textarea.removeAttribute('aria-hidden');
        textarea.rows = 20;
        textarea.addEventListener('input', () => onThayDoi());
        khung.replaceChildren(textarea);
        return {
            doc: () => textarea.value,
            dat: (s) => { textarea.value = s; },
            doiNgonNgu: () => {},
        };
    }
}
