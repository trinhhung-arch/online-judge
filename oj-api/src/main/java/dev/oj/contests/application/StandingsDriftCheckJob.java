package dev.oj.contests.application;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsRepository;
import dev.oj.contests.application.port.StandingsRepository.DiemDaLuu;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestsException;
import dev.oj.judging.application.published.JudgingQueries;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.jobs.JobContext;
import dev.oj.platform.jobs.JobHandler;
import dev.oj.platform.jobs.JobType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Component
public class StandingsDriftCheckJob implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(StandingsDriftCheckJob.class);

    private final ContestRepository contests;
    private final StandingsRepository standings;
    private final JudgingQueries judging;
    private final AppProperties properties;
    private final Clock clock;

    public StandingsDriftCheckJob(ContestRepository contests, StandingsRepository standings,
                                  JudgingQueries judging, AppProperties properties,
                                  Clock clock) {
        this.contests = contests;
        this.standings = standings;
        this.judging = judging;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public JobType type() {
        return JobType.STANDINGS_DRIFT_CHECK;
    }

    @Override
    public void chay(JobContext ctx) {
        long contestId = soContestId(ctx);
        Contest contest = contests.timTheoId(contestId)
                .orElseThrow(ContestsException::khongTimThay);

        ctx.ghiSuKien("INFO", "Tính lại bảng xếp hạng từ submissions để đối soát");
        long tran;
        Map<Long, DiemDaLuu> daLuu;
        do {
            tran = tranDoiSoat(contestId);
            daLuu = standings.tongKetDaLuu(contestId);
        } while (tran != tranDoiSoat(contestId));
        Map<Long, DiemDaLuu> tinhLai = TinhLaiCaBang.tuDau(contests, judging, contest,
                properties.contest().standingsBatchSize(), tran, daDoc -> {
                    ctx.kiemHuy();
                    ctx.tienDo(daDoc, null);
                });

        Set<Long> lech = TinhLaiCaBang.nguoiLech(tinhLai, daLuu);
        var cacNguoi = new HashSet<>(tinhLai.keySet());
        cacNguoi.addAll(daLuu.keySet());
        int soDongKiem = cacNguoi.size();
        int soDongLech = lech.size();
        var mau = new TreeMap<String, Object>();
        for (Long userId : lech.stream().limit(10).toList()) {
            mau.put(String.valueOf(userId), moTa(tinhLai.get(userId), daLuu.get(userId)));
        }

        standings.ghiDrift(contestId, soDongKiem, soDongLech, Map.of(
                "soDongLech", soDongLech, "mau", mau));

        if (soDongLech > 0) {
            log.error("★ DRIFT: bảng xếp hạng contest {} lệch {}/{} dòng. "
                            + "Dựng lại: POST /api/v1/contests/{}/standings/rebuild (ADMIN).",
                    contestId, soDongLech, soDongKiem, contestId);
        }
        ctx.ghiSuKien(soDongLech > 0 ? "ERROR" : "INFO",
                "Đối soát xong: " + soDongLech + "/" + soDongKiem + " dòng lệch");
        ctx.tienDo(soDongKiem, soDongKiem);
    }

    private long tranDoiSoat(long contestId) {
        long mocDaTinh = standings.watermark(contestId);
        Instant nguong = clock.instant().minus(properties.contest().standingsGrace());
        boolean soTatCa = contests.chotBangLuc(contestId).isPresent()
                || judging.baiKeTiepDaChamTruoc(contestId, mocDaTinh, nguong);
        return soTatCa ? Long.MAX_VALUE : mocDaTinh;
    }

    private static Map<String, Object> moTa(DiemDaLuu tinhLai, DiemDaLuu daLuu) {
        return Map.of(
                "tinhLai", tinhLai == null ? "khong-co" : String.valueOf(tinhLai),
                "daLuu", daLuu == null ? "khong-co" : String.valueOf(daLuu));
    }

    private static long soContestId(JobContext ctx) {
        Object v = ctx.params().get("contestId");
        if (!(v instanceof Number n)) {
            throw ContestsException.khongHopLe("contest.job_thieu_tham_so",
                    "Công việc thiếu mã kỳ thi.");
        }
        return n.longValue();
    }
}
