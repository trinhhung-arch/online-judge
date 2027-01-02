package dev.oj.it;

import dev.oj.contests.application.StandingsDriftCheckJob;
import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.domain.DoiChungTinhDiem;
import dev.oj.contests.domain.DoiChungTinhDiem.Bai;
import dev.oj.contests.domain.DoiChungTinhDiem.KetQua;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import dev.oj.judging.application.port.RejudgeRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class BangXepHangThaoTacNgauNhienIT extends PostgresIT {

    private static final int CO_LO = 3;
    private static final List<String> VERDICT = List.of("AC", "AC", "WA", "WA", "TLE", "RE", "CE", "IE");

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;
    @Autowired StandingsDriftCheckJob drift;
    @Autowired RejudgeRepository rejudge;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(3));
    private final Instant ketThuc = bayGio.minus(Duration.ofMinutes(10));
    private final Instant dongBang = batDau.plus(Duration.ofMinutes(50));
    private final List<BaiNop> cacBai = new ArrayList<>();
    private final List<String> nhatKy = new ArrayList<>();
    private DuLieuBang du;
    private StandingsUpdater updater;
    private Random r;
    private String theThuc;
    private long id;
    private List<Long> nguoiThi;
    private Map<Long, Integer> points;

    private static final class BaiNop {
        final long id;
        final long nguoi;
        final long de;
        final Instant luc;
        String verdict;
        int diem;
        boolean an;
        boolean dangCham = true;

        BaiNop(long id, long nguoi, long de, Instant luc) {
            this.id = id;
            this.nguoi = nguoi;
            this.de = de;
            this.luc = luc;
        }
    }

    static Stream<Arguments> hatGiong() {
        return Stream.of("ICPC", "IOI").flatMap(t -> IntStream.rangeClosed(1, 8)
                .mapToObj(h -> Arguments.of(t, h)));
    }

    @ParameterizedTest(name = "{0}, hạt giống {1}")
    @MethodSource("hatGiong")
    @DisplayName("★ BX-43 · nộp, chấm, ẩn, hiện, chấm lại, đóng băng, chốt xen kẽ NGẪU NHIÊN: lúc nào bảng cũng bằng đặc tả tính trên bài đang hiện, đối soát 0 lệch")
    void bx43_thao_tac_ngau_nhien(String tt, int hat) {
        theThuc = tt;
        r = new Random(hat);
        du = new DuLieuBang(ctx);
        boolean coDongBang = r.nextBoolean();
        id = du.kyThi(theThuc, batDau, ketThuc, coDongBang ? dongBang : null, true);
        long de2 = du.de("DE-HAI");
        du.gan(id, de2, "B", 250);
        points = Map.of(PROBLEM_ID, 100, de2, 250);
        nguoiThi = du.nhieuNguoi(4);
        updater = du.updater(CO_LO, bayGio, new DuLieuBang.BusGhiLai());
        Contest contest = du.doc(id);

        for (int i = 0; i < 45; i++) {
            buocTrongGio();
            if (r.nextInt(3) == 0) {
                while (updater.capNhat(contest) > 0) {
                    nhatKy.add("nhịp");
                }
                kiem("trong giờ thi");
            }
        }
        sauGioThi(coDongBang);
        chamHet();
        chayNhip();
        chayNhip();
        assertThat(jdbc.sql("SELECT standings_settled_at IS NOT NULL FROM contests WHERE id = :c")
                .param("c", id).query(Boolean.class).single()).as("đã chốt").isTrue();
        kiemBang("cuối cùng, đã chốt");
        if (coDongBang) {
            kiemBanChup();
        }
        assertThat(doiSoat()).as("đối soát cuối cùng").isZero();
        updater.xoaTrang(id);
        while (updater.capNhat(contest) > 0) {
            nhatKy.add("dựng lại");
        }
        kiemBang("dựng lại từ đầu");
    }

    private void sauGioThi(boolean coDongBang) {
        // Chụp lúc còn bài chưa chấm: bài nộp trước giờ đóng băng mà chấm muộn vẫn phải lên bản chụp.
        if (coDongBang) {
            du.nhipDongBang(CO_LO, bayGio).nhip();
        }
        boolean moiBaiTungLenBang = false;
        for (int i = 0; i < 35; i++) {
            buocSauGio();
            if (r.nextInt(3) == 0) {
                chayNhip();
                kiem("sau giờ thi");
                moiBaiTungLenBang |= loc(b -> b.dangCham).isEmpty();
                if (coDongBang && moiBaiTungLenBang) {
                    kiemBanChup();
                }
            }
        }
    }

    private void buocTrongGio() {
        switch (r.nextInt(7)) {
            case 0, 1, 2 -> nop();
            case 3, 4 -> chamMotBai();
            default -> doiAn();
        }
    }

    private void buocSauGio() {
        switch (r.nextInt(7)) {
            case 0, 1 -> chamLai();
            case 2, 3, 4 -> chamMotBai();
            default -> doiAn();
        }
    }

    private void nop() {
        long nguoi = chon(nguoiThi);
        long de = chon(points.keySet().stream().sorted().toList());
        Instant luc = batDau.plusSeconds(cacBai.size() * 200L + r.nextInt(200));
        cacBai.add(new BaiNop(du.nopCho(id, nguoi, de, luc), nguoi, de, luc));
        nhatKy.add("nộp #" + cacBai.size());
    }

    private void chamMotBai() {
        List<BaiNop> cho = loc(b -> b.dangCham);
        if (!cho.isEmpty()) {
            cham(chon(cho));
        }
    }

    private void cham(BaiNop b) {
        if (b.verdict == null) {
            b.verdict = chon(VERDICT);
            b.diem = switch (b.verdict) {
                case "AC" -> 100;
                case "CE", "IE" -> 0;
                default -> r.nextInt(3) * 25;
            };
        }
        du.cham(b.id, b.verdict, b.diem);
        b.dangCham = false;
        nhatKy.add("chấm " + ten(b) + " " + b.verdict + b.diem);
    }

    private void chamHet() {
        loc(b -> b.dangCham).forEach(this::cham);
    }

    private void chamLai() {
        List<BaiNop> xong = loc(b -> !b.dangCham);
        if (!xong.isEmpty()) {
            BaiNop b = chon(xong);
            rejudge.dayVaoHangDoi(List.of(b.id));
            b.dangCham = true;
            nhatKy.add("chấm lại " + ten(b));
        }
    }

    private void doiAn() {
        if (!cacBai.isEmpty()) {
            BaiNop b = chon(cacBai);
            b.an = !b.an;
            du.anHien(b.id, b.an);
            nhatKy.add((b.an ? "ẩn " : "hiện ") + ten(b));
        }
    }

    private void chayNhip() {
        long truoc;
        do {
            truoc = moc();
            updater.nhip();
        } while (truoc != moc());
        nhatKy.add("nhịp");
    }

    private void kiem(String luc) {
        if (loc(b -> b.dangCham && b.verdict != null).isEmpty()) {
            kiemBang(luc);
        }
        assertThat(doiSoat()).as("đối soát %s: %s", luc, nhatKy).isZero();
    }

    private void kiemBang(String luc) {
        List<Bai> tinh = cacBai.stream().takeWhile(b -> b.verdict != null).filter(b -> !b.an)
                .map(this::bai).toList();
        assertThat(doc("contest_standings")).as("%s: %s", luc, nhatKy).isEqualTo(dacTa(tinh));
    }

    private void kiemBanChup() {
        assertThat(doc("contest_standings_frozen")).as("bản chụp: %s", nhatKy).isEqualTo(dacTa(
                loc(b -> !b.an && b.luc.isBefore(dongBang)).stream().map(this::bai).toList()));
        bang.top(id, 50, true).forEach(d -> assertThat(d.soBaiChoSauFreeze())
                .as("cột Chờ: %s", nhatKy).isEqualTo(loc(b -> !b.an && b.nguoi == d.userId()
                        && !b.luc.isBefore(dongBang)).size()));
    }

    private Map<Long, KetQua> dacTa(List<Bai> tinh) {
        return DoiChungTinhDiem.tinh(theThuc, tinh, batDau, 20, points);
    }

    private Bai bai(BaiNop b) {
        return new Bai(b.id, b.nguoi, b.de, b.verdict, b.diem, 100, b.luc);
    }

    private int doiSoat() {
        drift.chay(new JobContextGia(Map.of("contestId", id), ADMIN_ID));
        return jdbc.sql("""
                SELECT rows_mismatched FROM standings_drift_checks
                 WHERE contest_id = :c ORDER BY id DESC LIMIT 1
                """).param("c", id).query(Integer.class).single();
    }

    private long moc() {
        return jdbc.sql("""
                SELECT COALESCE(max(last_applied_submission_id), 0) FROM contest_standings
                 WHERE contest_id = :c
                """).param("c", id).query(Long.class).single();
    }

    private Map<Long, KetQua> doc(String bangNao) {
        var cau = "contest_standings".equals(bangNao)
                ? jdbc.sql("""
                        SELECT user_id, total_score, penalty_seconds, solved_count, last_scoring_at
                          FROM contest_standings WHERE contest_id = :c
                        """)
                : jdbc.sql("""
                        SELECT user_id, total_score, penalty_seconds, solved_count, last_scoring_at
                          FROM contest_standings_frozen WHERE contest_id = :c
                        """);
        Map<Long, KetQua> ket = new TreeMap<>();
        cau.param("c", id).query((rs, i) -> {
            OffsetDateTime cuoi = rs.getObject("last_scoring_at", OffsetDateTime.class);
            return ket.put(rs.getLong("user_id"), new KetQua(rs.getInt("total_score"),
                    rs.getInt("penalty_seconds"), rs.getInt("solved_count"),
                    cuoi == null ? null : cuoi.toInstant()));
        }).list();
        return ket;
    }

    private List<BaiNop> loc(Predicate<BaiNop> dieuKien) {
        return cacBai.stream().filter(dieuKien).toList();
    }

    private String ten(BaiNop b) {
        return "#" + (cacBai.indexOf(b) + 1);
    }

    private <T> T chon(List<T> cac) {
        return cac.get(r.nextInt(cac.size()));
    }
}
