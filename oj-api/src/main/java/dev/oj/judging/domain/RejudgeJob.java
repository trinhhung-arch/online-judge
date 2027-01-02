package dev.oj.judging.domain;

import java.time.Duration;
import java.time.Instant;

public final class RejudgeJob {

    private RejudgeJob() {
    }

    public static int suatConLai(NhipHangDoi nhip, int tran,
                                 Duration phanhKhiLiveCho, Instant bayGio) {
        if (tran < 1) {
            throw new IllegalArgumentException("tran phải ≥ 1, nhận " + tran);
        }
        if (nhip.liveDangChoLauHon(phanhKhiLiveCho, bayGio)) {
            return 0;
        }
        return Math.max(0, tran - nhip.rejudgeChuaXong());
    }

    /** {@code rejudgeChuaXong} gồm cả bài đang nằm trên máy chấm: chỉ đếm bài đang chờ thì chấm lại chiếm hết slot. */
    public record NhipHangDoi(int rejudgeChuaXong, Instant liveChoLauNhat) {

        public boolean liveDangChoLauHon(Duration nguong, Instant bayGio) {
            return liveChoLauNhat != null
                    && Duration.between(liveChoLauNhat, bayGio).compareTo(nguong) > 0;
        }
    }
}
