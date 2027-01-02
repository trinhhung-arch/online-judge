package dev.oj.contests.application;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsRepository.DiemDaLuu;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormat;
import dev.oj.contests.domain.ContestFormat.KetQuaDe;
import dev.oj.judging.application.published.JudgingQueries;
import dev.oj.judging.application.published.JudgingQueries.ScoredSubmission;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntConsumer;

final class TinhLaiCaBang {

    private TinhLaiCaBang() {
    }

    static Map<Long, DiemDaLuu> tuDau(ContestRepository contests, JudgingQueries judging,
                                      Contest contest, int coLo, long tran, IntConsumer truocMoiLo) {
        Map<Long, Map<Long, KetQuaDe>> theoNguoi = new LinkedHashMap<>();
        ContestFormat format = contest.format();
        Map<Long, Integer> diemCuaDe = BaiChamKyThi.diemCuaDe(contests, contest.id());
        long sau = 0;
        int daDoc = 0;

        for (;;) {
            truocMoiLo.accept(daDoc);
            List<ScoredSubmission> lo = judging.baiDaChamTrongContest(contest.id(), sau, coLo)
                    .stream().filter(bai -> bai.submissionId() <= tran).toList();
            if (lo.isEmpty()) {
                break;
            }
            for (ScoredSubmission bai : lo) {
                Map<Long, KetQuaDe> theoDe = theoNguoi.computeIfAbsent(
                        bai.userId(), k -> new LinkedHashMap<>());
                KetQuaDe truoc = theoDe.getOrDefault(bai.problemId(),
                        KetQuaDe.trong(bai.problemId()));
                theoDe.put(bai.problemId(), format.apDung(truoc,
                        BaiChamKyThi.tu(bai, diemCuaDe), contest));
                sau = Math.max(sau, bai.submissionId());
            }
            daDoc += lo.size();
        }

        Map<Long, DiemDaLuu> ketQua = new LinkedHashMap<>();
        theoNguoi.forEach((userId, theoDe) -> {
            var cacDe = new ArrayList<>(theoDe.values());
            var tong = format.tongHop(cacDe);
            ketQua.put(userId, new DiemDaLuu(tong.tongDiem(),
                    format.penaltyGiay(cacDe, contest), tong.soBaiDat(),
                    tong.lanGhiDiemCuoi()));
        });
        return ketQua;
    }

    static Set<Long> nguoiLech(Map<Long, DiemDaLuu> tinhLai, Map<Long, DiemDaLuu> daLuu) {
        Set<Long> lech = new TreeSet<>(tinhLai.keySet());
        lech.addAll(daLuu.keySet());
        lech.removeIf(userId -> Objects.equals(tinhLai.get(userId), daLuu.get(userId)));
        return lech;
    }
}
