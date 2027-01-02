package dev.oj.contests.application;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.port.StandingsLock;
import dev.oj.contests.application.port.StandingsRepository;
import dev.oj.contests.application.port.StandingsRepository.DiemDaLuu;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.ContestFormat;
import dev.oj.contests.domain.ContestFormat.KetQuaDe;
import dev.oj.judging.application.published.JudgingQueries;
import dev.oj.judging.application.published.JudgingQueries.ScoredSubmission;
import dev.oj.platform.audit.AuditLog;
import dev.oj.platform.config.AppProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class StandingsUpdater {

    private static final Logger log = LoggerFactory.getLogger(StandingsUpdater.class);

    private final ContestRepository contests;
    private final StandingsRepository standings;
    private final StandingsLock khoa;
    private final JudgingQueries judging;
    private final StandingsEventBus publisher;
    private final AuditLog auditLog;
    private final AppProperties properties;
    private final java.time.Clock clock;
    private final TransactionTemplate tx;

    public StandingsUpdater(ContestRepository contests, StandingsRepository standings,
                            StandingsLock khoa, JudgingQueries judging,
                            StandingsEventBus publisher, AuditLog auditLog,
                            AppProperties properties, java.time.Clock clock,
                            @Qualifier("appTransactionManager") PlatformTransactionManager txManager) {
        this.contests = contests;
        this.standings = standings;
        this.khoa = khoa;
        this.judging = judging;
        this.publisher = publisher;
        this.auditLog = auditLog;
        this.properties = properties;
        this.clock = clock;
        this.tx = new TransactionTemplate(txManager);
    }

    @org.springframework.scheduling.annotation.Scheduled(
            fixedDelayString = "${oj.contest.standings-interval}")
    public void nhip() {
        Instant bayGio = clock.instant();
        List<Contest> canCapNhat;
        try {
            canCapNhat = contests.canCapNhat(bayGio);
        } catch (RuntimeException e) {
            log.error("Không đọc được danh sách kỳ thi cần cập nhật — thử lại ở nhịp sau", e);
            return;
        }
        for (Contest c : canCapNhat) {
            try {
                capNhatRoiChotNeuXong(c, bayGio);
            } catch (RuntimeException e) {
                log.error("Cập nhật bảng xếp hạng contest {} hỏng — các kỳ thi khác vẫn chạy "
                        + "tiếp, contest này thử lại ở nhịp sau", c.id(), e);
            }
        }
    }

    private void capNhatRoiChotNeuXong(Contest contest, Instant bayGio) {
        boolean quaAnHan = !bayGio.isBefore(
                contest.endsAt().plus(properties.contest().standingsGrace()));
        boolean conBaiCho = quaAnHan && conBaiCho(contest);
        if (capNhat(contest) == 0 && quaAnHan && !conBaiCho) {
            chot(contest);
        }
    }

    // Watermark không quay lại bài đã tính, nên chấm lại ra kết quả khác hay hiện lại một bài sát giờ
    // chốt thì nhịp cập nhật không thấy. Vì vậy trước khi ghi dấu chốt phải đối chiếu lại cả bảng.
    private void chot(Contest contest) {
        KetQuaChot ketQua = tx.execute(status -> {
            khoa.khoaKyThi(contest.id());
            // Lấy giờ trước khi nhìn hàng đợi: đã trống thì mọi kết quả chấm trước giờ này đều ghi xong.
            Instant luc = clock.instant();
            if (contests.chotBangLuc(contest.id()).isPresent() || conBaiCho(contest)) {
                return null;
            }
            Map<Long, DiemDaLuu> tinhLai = TinhLaiCaBang.tuDau(contests, judging, contest,
                    properties.contest().standingsBatchSize(), Long.MAX_VALUE, daDoc -> { });
            Set<Long> lech = TinhLaiCaBang.nguoiLech(tinhLai, standings.tongKetDaLuu(contest.id()));
            if (!tinhLaiHetTrongMotNhip(contest, lech, luc)) {
                return null;
            }
            standings.ghiDrift(contest.id(), tinhLai.size(), 0,
                    Map.of("tinhLaiLucChot", lech.size()));
            boolean vuaCongBo = congBoNeuTuDong(contest, luc);
            contests.chotBangXepHang(contest.id(), luc);
            return new KetQuaChot(lech.size(), vuaCongBo);
        });
        if (ketQua == null) {
            return;
        }
        // Luôn báo: tin của bài cuối có thể đã mất lúc Redis không trả lời, mà chốt rồi thì bảng không đổi nữa.
        publisher.bangDaDoi(contest.id());
        if (ketQua.vuaCongBo()) {
            auditLog.ghi("CONTEST_STANDINGS_REVEALED", "contest", contest.id(),
                    Map.of("slug", contest.slug(), "tuDong", true));
        }
        log.info("Đã chốt bảng xếp hạng contest {}: hết ân hạn, không còn bài chờ chấm, "
                + "tính lại {} người", contest.id(), ketQua.soNguoiTinhLai());
    }

    // Chấm lại cả đề sau một kỳ thi đông thì hàng nghìn người cùng lệch, mà luồng nhịp dùng chung cho mọi
    // kỳ thi. Hết một nhịp thì nhường; nhịp sau đối chiếu lại và làm tiếp, không còn ai lệch mới chốt.
    private boolean tinhLaiHetTrongMotNhip(Contest contest, Set<Long> lech, Instant luc) {
        Instant hetNhip = clock.instant().plus(properties.contest().standingsInterval());
        int conLai = lech.size();
        for (Long userId : lech) {
            tinhLaiDuoiKhoa(contest, userId, luc);
            if (--conLai > 0 && clock.instant().isAfter(hetNhip)) {
                return false;
            }
        }
        return true;
    }

    private record KetQuaChot(int soNguoiTinhLai, boolean vuaCongBo) {
    }

    private boolean conBaiCho(Contest contest) {
        return judging.conBaiChoChamTrongContest(contest.id(),
                BaiChamKyThi.diemCuaDe(contests, contest.id()).keySet());
    }

    private boolean congBoNeuTuDong(Contest contest, Instant luc) {
        return contest.revealAfterEnd() && contest.freezeAt() != null && !contest.daCongBo()
                && contests.congBo(contest.id(), luc);
    }

    public int capNhat(Contest contest) {
        Instant bayGio = clock.instant();
        // Hết ân hạn thì không còn lượt nộp nào đang ghi: chờ thêm chỉ khiến bảng chốt mà sót bài.
        Instant anHan = bayGio.minus(properties.contest().standingsGrace());
        Instant daGhiXongTruoc = anHan.isBefore(contest.endsAt()) ? anHan : bayGio;
        Integer soBai = tx.execute(status -> {
            khoa.khoaKyThi(contest.id());
            long watermark = standings.watermark(contest.id());
            List<ScoredSubmission> lo = judging.baiDaChamLienMach(contest.id(), daGhiXongTruoc,
                    watermark, properties.contest().standingsBatchSize());
            if (!lo.isEmpty()) {
                ghiLo(contest, lo, nguoiBiCham(lo), 0);
                chupBuBaiChamMuon(contest, lo);
            }
            return lo.size();
        });

        int daTinh = soBai == null ? 0 : soBai;
        if (daTinh > 0) {
            publisher.bangDaDoi(contest.id());
        }
        return daTinh;
    }

    public void tinhLaiNguoi(long contestId, long userId) {
        Contest contest = contests.timTheoId(contestId).orElse(null);
        if (contest == null) {
            return;
        }
        tx.executeWithoutResult(status -> {
            khoa.khoaKyThi(contestId);
            tinhLaiDuoiKhoa(contest, userId, contests.chotBangLuc(contestId).orElse(null));
        });
        publisher.bangDaDoi(contestId);
    }

    private void tinhLaiDuoiKhoa(Contest contest, long userId, Instant chotLuc) {
        long watermark = standings.watermark(contest.id());
        long tran = chotLuc != null ? Long.MAX_VALUE : watermark;
        List<ScoredSubmission> cacBai = moiBaiCuaNguoi(contest.id(), userId, chotLuc);
        standings.xoaCuaNguoi(contest.id(), userId);
        List<ScoredSubmission> daTinh = cacBai.stream()
                .filter(b -> b.submissionId() <= tran).toList();
        if (!daTinh.isEmpty()) {
            ghiLo(contest, daTinh, Set.of(userId), watermark);
        }
        if (contest.freezeAt() != null && standings.chupDongBangLuc(contest.id()).isPresent()) {
            BanDongBang.chupLaiNguoi(contests, standings, contest, userId, cacBai);
        }
    }

    private List<ScoredSubmission> moiBaiCuaNguoi(long contestId, long userId, Instant chotLuc) {
        List<ScoredSubmission> tatCa = new ArrayList<>();
        int coLo = properties.contest().standingsBatchSize();
        long sau = 0;
        List<ScoredSubmission> lo;
        while (!(lo = judging.baiDaChamCuaNguoi(contestId, userId, chotLuc, sau, coLo)).isEmpty()) {
            tatCa.addAll(lo);
            sau = lo.get(lo.size() - 1).submissionId();
        }
        return tatCa;
    }

    // Nộp trước giờ đóng băng mà chấm xong sau lúc chụp thì vẫn thuộc bảng mọi người đang xem.
    private void chupBuBaiChamMuon(Contest contest, List<ScoredSubmission> lo) {
        if (contest.freezeAt() == null || contest.daCongBo()) {
            return;
        }
        standings.chupDongBangLuc(contest.id()).ifPresent(chupLuc -> {
            // Giờ chấm đóng dấu trước khi ghi xong, nên lùi một ân hạn: chụp thừa chỉ ra lại đúng dòng cũ.
            Instant moc = chupLuc.minus(properties.contest().standingsGrace());
            nguoiBiCham(lo.stream().filter(bai -> bai.nopLuc().isBefore(contest.freezeAt())
                    && bai.chamSau(moc)).toList())
                    .forEach(userId -> BanDongBang.chupLaiNguoi(contests, standings, contest,
                            userId, moiBaiCuaNguoi(contest.id(), userId, null)));
        });
    }

    public void xoaTrang(long contestId) {
        tx.executeWithoutResult(status -> {
            khoa.khoaKyThi(contestId);
            standings.xoaBangXepHang(contestId);
        });
    }

    private static Set<Long> nguoiBiCham(List<ScoredSubmission> lo) {
        Set<Long> nguoi = new LinkedHashSet<>();
        for (ScoredSubmission bai : lo) {
            nguoi.add(bai.userId());
        }
        return nguoi;
    }

    private void ghiLo(Contest contest, List<ScoredSubmission> lo, Set<Long> nguoiBiCham,
                       long sanWatermark) {
        Map<Long, Map<Long, KetQuaDe>> theoNguoi = new LinkedHashMap<>();
        standings.ketQuaTheoNguoi(contest.id(), nguoiBiCham).forEach((userId, danhSach) -> {
            Map<Long, KetQuaDe> theoDe = new LinkedHashMap<>();
            danhSach.forEach(kq -> theoDe.put(kq.problemId(), kq));
            theoNguoi.put(userId, theoDe);
        });

        ContestFormat format = contest.format();
        Map<Long, Integer> diemCuaDe = BaiChamKyThi.diemCuaDe(contests, contest.id());
        Map<Long, Long> baiCuoiCuaNguoi = new LinkedHashMap<>();
        Set<Long> deBiCham = new LinkedHashSet<>();

        for (ScoredSubmission bai : lo) {
            Map<Long, KetQuaDe> theoDe = theoNguoi.computeIfAbsent(
                    bai.userId(), k -> new LinkedHashMap<>());
            KetQuaDe truoc = theoDe.getOrDefault(bai.problemId(), KetQuaDe.trong(bai.problemId()));
            KetQuaDe sau = format.apDung(truoc, BaiChamKyThi.tu(bai, diemCuaDe), contest);
            theoDe.put(bai.problemId(), sau);

            deBiCham.add(khoaDe(bai.userId(), bai.problemId()));
            baiCuoiCuaNguoi.merge(bai.userId(), Math.max(bai.submissionId(), sanWatermark),
                    Math::max);
        }

        for (Map.Entry<Long, Long> e : baiCuoiCuaNguoi.entrySet()) {
            long userId = e.getKey();
            var cacDe = new ArrayList<>(theoNguoi.get(userId).values());
            standings.ghiTongKet(contest.id(), userId,
                    format.tongHop(cacDe), format.penaltyGiay(cacDe, contest), e.getValue());
        }

        for (Long khoa : deBiCham) {
            long userId = khoa >> 32;
            long problemId = khoa & 0xFFFFFFFFL;
            standings.ghiKetQuaDe(contest.id(), userId, theoNguoi.get(userId).get(problemId));
        }
    }

    private static long khoaDe(long userId, long problemId) {
        return (userId << 32) | (problemId & 0xFFFFFFFFL);
    }
}
