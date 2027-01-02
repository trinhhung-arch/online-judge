package dev.oj.contests.application;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsRepository;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormat;
import dev.oj.contests.domain.ContestFormat.KetQuaDe;
import dev.oj.judging.application.published.JudgingQueries.ScoredSubmission;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class BanDongBang {

    private BanDongBang() {
    }

    static void chupLaiNguoi(ContestRepository contests, StandingsRepository standings,
                             Contest contest, long userId, List<ScoredSubmission> cacBai) {
        standings.xoaDongBangCuaNguoi(contest.id(), userId);
        ContestFormat format = contest.format();
        Map<Long, Integer> diemCuaDe = BaiChamKyThi.diemCuaDe(contests, contest.id());
        Map<Long, KetQuaDe> theoDe = new LinkedHashMap<>();
        for (ScoredSubmission bai : cacBai) {
            if (bai.nopLuc().isBefore(contest.freezeAt())) {
                KetQuaDe truoc = theoDe.getOrDefault(bai.problemId(),
                        KetQuaDe.trong(bai.problemId()));
                theoDe.put(bai.problemId(),
                        format.apDung(truoc, BaiChamKyThi.tu(bai, diemCuaDe), contest));
            }
        }
        if (theoDe.isEmpty()) {
            return;
        }
        var cacDe = new ArrayList<>(theoDe.values());
        standings.ghiTongKetDongBang(contest.id(), userId, format.tongHop(cacDe),
                format.penaltyGiay(cacDe, contest));
        cacDe.forEach(kq -> standings.ghiKetQuaDeDongBang(contest.id(), userId, kq));
    }
}
