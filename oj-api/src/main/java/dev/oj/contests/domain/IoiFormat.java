package dev.oj.contests.domain;

import java.time.Instant;
import java.util.Collection;

public final class IoiFormat implements ContestFormat {

    public static final String CODE = "IOI";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public KetQuaDe apDung(KetQuaDe hienTai, BaiDaCham bai, Contest contest) {
        int diem = diemQuyDoi(bai);
        long baiCuoi = Math.max(hienTai.baiCuoiDaTinh(), bai.submissionId());
        if (diem <= hienTai.diemCaoNhat()) {
            return new KetQuaDe(hienTai.problemId(), hienTai.diemCaoNhat(), 0,
                    hienTai.datLuc(), hienTai.baiDatId(), baiCuoi);
        }
        return new KetQuaDe(hienTai.problemId(), diem, 0, bai.nopLuc(), bai.submissionId(),
                baiCuoi);
    }

    static int diemQuyDoi(BaiDaCham bai) {
        if (bai.maxScore() <= 0 || bai.diemDe() <= 0) {
            return bai.score();
        }
        return (int) ((long) bai.score() * bai.diemDe() / bai.maxScore());
    }

    @Override
    public TongKet tongHop(Collection<KetQuaDe> cacDe) {
        long tongDiem = 0;
        int soDeCoDiem = 0;
        Instant cuoi = null;

        for (KetQuaDe de : cacDe) {
            tongDiem += de.diemCaoNhat();
            if (de.diemCaoNhat() > 0) {
                soDeCoDiem++;
                if (de.datLuc() != null && (cuoi == null || de.datLuc().isAfter(cuoi))) {
                    cuoi = de.datLuc();
                }
            }
        }
        return new TongKet((int) Math.min(Integer.MAX_VALUE, tongDiem), 0, soDeCoDiem, cuoi);
    }
}
