package dev.oj.judging.application.published;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface JudgingQueries {

    List<ScoredSubmission> baiDaChamTrongContest(long contestId, long sauSubmissionId, int gioiHan);

    List<ScoredSubmission> baiDaChamLienMach(long contestId, Instant daGhiXongTruoc,
                                             long sauSubmissionId, int gioiHan);

    List<ScoredSubmission> baiDaChamCuaDe(long contestId, long problemId,
                                          long sauSubmissionId, int gioiHan);

    List<ScoredSubmission> baiDaChamCuaNguoi(long contestId, long userId, Instant chotLuc,
                                             long sauSubmissionId, int gioiHan);

    Optional<BaiTrongKyThi> kyThiCuaBai(long submissionId);

    boolean conBaiChoChamTrongContest(long contestId, Collection<Long> cacDe);

    boolean conBaiLechBoTest(long contestId, long problemId);

    boolean baiKeTiepDaChamTruoc(long contestId, long sauSubmissionId, Instant luc);

    record BaiTrongKyThi(long contestId, long userId) {
    }

    record ScoredSubmission(long submissionId, long userId, long problemId,
                            String verdict, int score, int maxScore, Instant nopLuc,
                            Instant chamLuc) {

        public boolean laAc() {
            return "AC".equals(verdict);
        }

        public boolean chamSau(Instant luc) {
            return chamLuc == null || chamLuc.isAfter(luc);
        }
    }
}
