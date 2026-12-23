package dev.oj.it;

import dev.oj.contests.application.StandingsUpdater;
import dev.oj.contests.application.port.StandingsReader;
import dev.oj.contests.domain.Contest;
import dev.oj.contests.infrastructure.JdbcStandingsReader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.TransactionSystemException;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BangXepHangCapNhatIT extends PostgresIT {

    @Autowired ApplicationContext ctx;
    @Autowired JdbcStandingsReader bang;

    private final Instant bayGio = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private final Instant batDau = bayGio.minus(Duration.ofHours(2));
    private final DuLieuBang.BusGhiLai bus = new DuLieuBang.BusGhiLai();
    private DuLieuBang du;

    @BeforeEach
    void dungDuLieu() {
        du = new DuLieuBang(ctx);
    }

    private long dangThi() {
        return du.kyThi("ICPC", batDau, bayGio.plus(Duration.ofHours(1)), null, true);
    }

    private long daKetThuc(Instant ketThuc) {
        return du.kyThi("ICPC", batDau, ketThuc, null, true);
    }

    private Instant phut(int thu) {
        return batDau.plus(Duration.ofMinutes(thu));
    }

    private StandingsReader.Dong dong(long contestId, long userId) {
        return bang.cuaNguoi(contestId, userId, false).orElseThrow();
    }

    private boolean daChot(long contestId) {
        return jdbc.sql("SELECT standings_settled_at IS NOT NULL FROM contests WHERE id = :c")
                .param("c", contestId).query(Boolean.class).single();
    }

    @Test
    @DisplayName("BX-12 · nhịp không có bài mới: không ghi dòng nào, không phát sự kiện")
    void bx12_nhip_rong() {
        long id = dangThi();
        StandingsUpdater updater = du.updater(500, bayGio, bus);

        assertThat(updater.capNhat(du.doc(id))).isZero();
        assertThat(bang.top(id, 50, false)).isEmpty();

        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, phut(5));
        assertThat(updater.capNhat(du.doc(id))).isEqualTo(1);
        assertThat(updater.capNhat(du.doc(id))).isZero();

        assertThat(bus.daBao).as("chỉ nhịp có bài mới phát sự kiện").containsExactly(id);
    }

    @Test
    @DisplayName("★ BX-13 · sự kiện chỉ phát SAU khi commit xong — phát sớm thì người nghe đọc lại bảng cũ")
    void bx13_bao_sau_commit() {
        long id = dangThi();
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, phut(5));

        du.updater(500, bayGio, bus).capNhat(du.doc(id));

        assertThat(bus.daBao).containsExactly(id);
        assertThat(bus.baoTrongGiaoDich).isFalse();
    }

    @Test
    @DisplayName("★ BX-13 · commit hỏng: không có sự kiện, bảng không đổi, và nhịp sau tính lại đủ — không mất bài")
    void bx13_commit_hong() {
        long id = dangThi();
        du.nop(id, USER_ID, PROBLEM_ID, "WA", 0, phut(3));
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, phut(5));

        assertThatThrownBy(() -> du.updater(500, bayGio, bus, new CommitHong(du.giaoDich()))
                .capNhat(du.doc(id))).isInstanceOf(TransactionSystemException.class);
        assertThat(bus.daBao).isEmpty();
        assertThat(bang.top(id, 50, false)).isEmpty();

        assertThat(du.updater(500, bayGio, bus).capNhat(du.doc(id))).isEqualTo(2);
        assertThat(dong(id, USER_ID).penaltyGiay()).isEqualTo((5 + 20) * 60);
    }

    @Test
    @DisplayName("★ BX-14 / BX-15 · một lô nhiều người nhiều đề: mỗi người một dòng tổng, mỗi cặp (người, đề) một dòng, mốc của mỗi dòng là bài cuối của chính nó")
    void bx14_bx15_so_dong_va_moc() {
        long id = dangThi();
        long de2 = du.de("DE-HAI");
        du.gan(id, de2, "B", 100);
        long a = du.nguoi("nguoi-a");
        long b = du.nguoi("nguoi-b");
        du.nop(id, a, PROBLEM_ID, "WA", 0, phut(1));
        long b1 = du.nop(id, b, PROBLEM_ID, "AC", 100, phut(2));
        long a1 = du.nop(id, a, PROBLEM_ID, "AC", 100, phut(3));
        long a2 = du.nop(id, a, de2, "CE", 0, phut(4));

        du.updater(500, bayGio, bus).capNhat(du.doc(id));

        assertThat(jdbc.sql("""
                SELECT user_id || ':' || last_applied_submission_id FROM contest_standings
                 WHERE contest_id = :c
                """).param("c", id).query(String.class).list())
                .containsExactlyInAnyOrder(a + ":" + a2, b + ":" + b1);
        assertThat(jdbc.sql("""
                SELECT user_id || ':' || problem_id || ':' || last_applied_submission_id
                  FROM contest_problem_standings WHERE contest_id = :c
                """).param("c", id).query(String.class).list())
                .containsExactlyInAnyOrder(a + ":" + PROBLEM_ID + ":" + a1, a + ":" + de2 + ":" + a2,
                        b + ":" + PROBLEM_ID + ":" + b1);
        assertThat(bus.daBao).as("cả lô một sự kiện, không phải mỗi người một").hasSize(1);
    }

    @Test
    @DisplayName("BX-16 · tính lại một người ở kỳ thi không có thật: không lỗi, không sự kiện")
    void bx16_ky_thi_khong_co_that() {
        du.updater(500, bayGio, bus).tinhLaiNguoi(987_654_321L, USER_ID);

        assertThat(bus.daBao).isEmpty();
    }

    @Test
    @DisplayName("★ BX-17 / BX-18 · 10 bài qua lô cỡ 3: 3, 3, 3, 1 rồi 0; lần sai nằm ở lô trước vẫn cộng phạt cho AC ở lô sau")
    void bx17_bx18_cat_lo() {
        long id = dangThi();
        long nhieuLanSai = du.nguoi("nhieu-lan-sai");
        for (int i = 1; i <= 9; i++) {
            du.nop(id, nhieuLanSai, PROBLEM_ID, "WA", 0, phut(i));
        }
        du.nop(id, nhieuLanSai, PROBLEM_ID, "AC", 100, phut(30));
        StandingsUpdater updater = du.updater(3, bayGio, bus);
        Contest contest = du.doc(id);

        List<Integer> cacLo = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            cacLo.add(updater.capNhat(contest));
        }

        assertThat(cacLo).containsExactly(3, 3, 3, 1, 0);
        assertThat(dong(id, nhieuLanSai).penaltyGiay()).isEqualTo((30 + 9 * 20) * 60);
    }

    @Test
    @DisplayName("★ BX-19 · biên ân hạn: ends_at + 5 phút − 1 ms chưa chốt, đúng ends_at + 5 phút thì chốt")
    void bx19_bien_an_han() {
        Instant ketThuc = bayGio.minus(Duration.ofMinutes(30));
        Instant hetAnHan = ketThuc.plus(Duration.ofMinutes(5));
        long id = daKetThuc(ketThuc);

        du.updater(500, hetAnHan.minusMillis(1), bus).nhip();
        assertThat(daChot(id)).isFalse();

        du.updater(500, hetAnHan, bus).nhip();
        assertThat(daChot(id)).isTrue();
    }

    @Test
    @DisplayName("★ BX-20 · hết ân hạn mà nhịp này còn tính thêm bài: chưa chốt; nhịp sau không còn gì mới chốt")
    void bx20_con_bai_thi_chua_chot() {
        long id = daKetThuc(bayGio.minus(Duration.ofMinutes(30)));
        du.nop(id, USER_ID, PROBLEM_ID, "WA", 0, phut(1));
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, phut(2));
        StandingsUpdater updater = du.updater(1, bayGio, bus);

        updater.nhip();
        updater.nhip();
        assertThat(daChot(id)).as("lô cỡ 1: hai nhịp đầu đều còn bài để tính").isFalse();

        updater.nhip();
        assertThat(daChot(id)).isTrue();
        assertThat(dong(id, USER_ID).soBaiDat()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ BX-21 · nhịp rỗng tốn số câu SQL như nhau dù bảng có 2 hay 60 người — nhịp này chạy 2 giây một lần suốt giờ thi")
    void bx21_nhip_rong_khong_ton_theo_so_nguoi() {
        long it = dangThi();
        long nhieu = dangThi();
        du.trongMotGiaoDich(() -> {
            du.nhieuNguoi(2).forEach(u -> du.nop(it, u, PROBLEM_ID, "AC", 100, phut(1)));
            du.nhieuNguoi(60).forEach(u -> du.nop(nhieu, u, PROBLEM_ID, "AC", 100, phut(1)));
        });
        StandingsUpdater updater = du.updater(500, bayGio, bus);
        updater.capNhat(du.doc(it));
        updater.capNhat(du.doc(nhieu));

        assertThat(soCauSql(updater, du.doc(nhieu))).isEqualTo(soCauSql(updater, du.doc(it)))
                .isPositive();
    }

    @Test
    @DisplayName("BX-35 · nhịp chỉ đụng kỳ thi đã tới giờ: starts_at − 1 ms bỏ qua, đúng starts_at thì cập nhật")
    void bx35_bien_gio_bat_dau() {
        long id = dangThi();
        du.nop(id, USER_ID, PROBLEM_ID, "AC", 100, batDau);

        du.updater(500, batDau.minusMillis(1), bus).nhip();
        assertThat(bang.top(id, 50, false)).isEmpty();

        du.updater(500, batDau, bus).nhip();
        assertThat(dong(id, USER_ID)).satisfies(d -> {
            assertThat(d.soBaiDat()).isEqualTo(1);
            assertThat(d.penaltyGiay()).as("AC đúng giây mở đề").isZero();
        });
    }

    private static int soCauSql(StandingsUpdater updater, Contest contest) {
        DemQuery.batDau();
        try {
            assertThat(updater.capNhat(contest)).isZero();
            return DemQuery.dem();
        } finally {
            DemQuery.dungDem();
        }
    }

    private record CommitHong(PlatformTransactionManager that)
            implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return that.getTransaction(definition);
        }

        @Override
        public void commit(TransactionStatus status) {
            that.rollback(status);
            throw new TransactionSystemException("mất kết nối lúc commit");
        }

        @Override
        public void rollback(TransactionStatus status) {
            that.rollback(status);
        }
    }
}
