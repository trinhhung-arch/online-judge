package dev.oj.it;

import dev.oj.contests.application.StandingsDriftCheckJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.DoiChungTinhDiem;
import dev.oj.contests.domain.DoiChungTinhDiem.Bai;
import dev.oj.contests.domain.DoiChungTinhDiem.KetQua;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

class BangXepHangNgauNhienIT extends PostgresIT {

    private static final int CO_LO = 7;

    @Autowired ApplicationContext ctx;
    @Autowired StandingsDriftCheckJob drift;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(3));
    private final Instant dongBang = bayGio.minus(Duration.ofMinutes(110));
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    @ParameterizedTest(name = "{0}, hạt giống {1}")
    @CsvSource({"ICPC, 1", "ICPC, 2", "ICPC, 3", "IOI, 1", "IOI, 2", "IOI, 3"})
    @DisplayName("★ BX-29 · 50 bài của 5 người ở 3 đề, chấm xong theo thứ tự NGẪU NHIÊN, nhịp chen giữa: lúc nào bảng cũng đúng bằng đoạn liền mạch đã chấm; cuối cùng cộng dồn = dựng lại = bản chụp = đặc tả, đối soát 0 lệch")
    void bx29_dau_cuoi_ngau_nhien(String theThuc, long hat) {
        long id = du.kyThi(theThuc, batDau, bayGio.minusSeconds(60), dongBang, true);
        long de2 = du.de("DE-HAI");
        long de3 = du.de("DE-BA");
        du.gan(id, de2, "B", 250);
        du.gan(id, de3, "C", 7);
        Map<Long, Integer> points = Map.of(PROBLEM_ID, 100, de2, 250, de3, 7);
        List<Bai> cac = nopHet(id, DoiChungTinhDiem.ngauNhien(hat, 50, du.nhieuNguoi(5),
                List.copyOf(points.keySet()), batDau, Duration.ofMinutes(170)));
        Contest contest = du.doc(id);
        StandingsUpdater updater = du.updater(CO_LO, bayGio, new DuLieuBang.BusGhiLai());

        chamNgauNhien(cac, new Random(hat), daCham -> {
            chayHet(updater, contest);
            assertThat(bangThat(id)).isEqualTo(dacTa(theThuc, lienMach(cac, daCham), points));
        });
        Map<Long, KetQua> dung = dacTa(theThuc, cac, points);
        assertThat(bangThat(id)).as("cộng dồn").isEqualTo(dung);

        updater.xoaTrang(id);
        chayHet(updater, contest);
        assertThat(bangThat(id)).as("dựng lại từ đầu").isEqualTo(dung);

        du.nhipDongBang(CO_LO, bayGio).nhip();
        assertThat(banChup(id)).as("bản chụp đóng băng").isEqualTo(dacTa(theThuc,
                cac.stream().filter(b -> b.luc().isBefore(dongBang)).toList(), points));

        drift.chay(new JobContextGia(Map.of("contestId", id), ADMIN_ID));
        assertThat(jdbc.sql("""
                SELECT rows_mismatched FROM standings_drift_checks WHERE contest_id = :c
                """).param("c", id).query(Integer.class).single()).as("đối soát").isZero();
    }

    private List<Bai> nopHet(long contestId, List<Bai> cac) {
        List<Bai> daNop = new ArrayList<>();
        du.trongMotGiaoDich(() -> cac.forEach(b -> daNop.add(new Bai(
                du.nopCho(contestId, b.nguoi(), b.de(), b.luc()), b.nguoi(), b.de(), b.verdict(),
                b.diem(), b.thang(), b.luc()))));
        return daNop;
    }

    private void chamNgauNhien(List<Bai> cac, Random r, Consumer<Set<Long>> sau) {
        List<Bai> thuTuCham = new ArrayList<>(cac);
        Collections.shuffle(thuTuCham, r);
        Set<Long> daCham = new HashSet<>();
        for (int tu = 0; tu < thuTuCham.size(); ) {
            List<Bai> nhom = thuTuCham.subList(tu, Math.min(thuTuCham.size(), tu + 5 + r.nextInt(8)));
            du.trongMotGiaoDich(() -> nhom.forEach(b -> du.cham(b.id(), b.verdict(), b.diem())));
            nhom.forEach(b -> daCham.add(b.id()));
            tu += nhom.size();
            sau.accept(daCham);
        }
    }

    private static List<Bai> lienMach(List<Bai> cac, Set<Long> daCham) {
        return cac.stream().takeWhile(b -> daCham.contains(b.id())).toList();
    }

    private static void chayHet(StandingsUpdater updater, Contest contest) {
        while (updater.capNhat(contest) > 0) {
            assertThat(contest).isNotNull();
        }
    }

    private Map<Long, KetQua> dacTa(String theThuc, List<Bai> cac, Map<Long, Integer> points) {
        return DoiChungTinhDiem.tinh(theThuc, cac, batDau, 20, points);
    }

    private Map<Long, KetQua> bangThat(long contestId) {
        return doc(jdbc.sql("""
                SELECT user_id, total_score, penalty_seconds, solved_count, last_scoring_at
                  FROM contest_standings WHERE contest_id = :c
                """).param("c", contestId));
    }

    private Map<Long, KetQua> banChup(long contestId) {
        return doc(jdbc.sql("""
                SELECT user_id, total_score, penalty_seconds, solved_count, last_scoring_at
                  FROM contest_standings_frozen WHERE contest_id = :c
                """).param("c", contestId));
    }

    private static Map<Long, KetQua> doc(JdbcClient.StatementSpec cau) {
        Map<Long, KetQua> bang = new TreeMap<>();
        cau.query((rs, i) -> {
            OffsetDateTime cuoi = rs.getObject("last_scoring_at", OffsetDateTime.class);
            return bang.put(rs.getLong("user_id"), new KetQua(rs.getInt("total_score"),
                    rs.getInt("penalty_seconds"), rs.getInt("solved_count"),
                    cuoi == null ? null : cuoi.toInstant()));
        }).list();
        return bang;
    }
}
