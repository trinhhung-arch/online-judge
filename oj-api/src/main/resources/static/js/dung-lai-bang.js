import { goi, LoiApi } from './api.js';
import { bao } from './khung.js';
import { DUONG } from './duong-dan.js';
import { theoDoi } from './tien-do-job.js';

const khu = document.getElementById('khu-dung-lai');
const nut = document.getElementById('dung-lai');
const oTienDo = document.getElementById('tien-do-dung-lai');

let kyThi = null;
let oBao = null;
let dangTheoDoi = null;

export function veNutDungLai(kyThiMoi, o) {
    kyThi = kyThiMoi;
    oBao = o;
    khu.hidden = kyThi.trangThai !== 'DA_KET_THUC';
}

nut.addEventListener('click', async () => {
    if (!confirm('Xoá bảng xếp hạng rồi tính lại từ mọi bài nộp, theo kết quả chấm hiện tại?\n\n'
        + 'Nếu sau kỳ thi có đề đã được chấm lại thì thứ hạng có thể khác bảng đang có.')) return;
    nut.disabled = true;
    bao(oBao, '');
    try {
        const { jobId } = await goi(DUONG.kyThi.dungLaiBang(kyThi.id), { method: 'POST' });
        dangTheoDoi?.dung();
        dangTheoDoi = theoDoi(jobId, { vao: oTienDo });
    } catch (e) {
        bao(oBao, e instanceof LoiApi ? e.message : 'Không dựng lại được bảng xếp hạng.', 'loi');
    } finally {
        nut.disabled = false;
    }
});
