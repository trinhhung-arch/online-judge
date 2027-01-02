package dev.oj.it;

import dev.oj.contests.application.port.ContestRepository;
import dev.oj.contests.application.usecase.AuthorContestUseCase;
import dev.oj.contests.application.usecase.RegisterForContestUseCase;
import dev.oj.platform.error.DomainException;
import dev.oj.platform.security.GiaLapDanhTinh;
import dev.oj.platform.security.Role;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class DongThoiKyThiIT extends PostgresIT {

    @Autowired ContestRepository contests;
    @Autowired RegisterForContestUseCase register;
    @Autowired AuthorContestUseCase author;

    private long kyThi() {
        Instant mai = Instant.now().plus(Duration.ofDays(1));
        return contests.tao(new ContestRepository.ContestMoi("dong-thoi-" + System.nanoTime(),
                "Thi thử", "ICPC", mai, mai.plus(Duration.ofHours(3)), null, 20, true, true,
                SETTER_ID));
    }

    private long de(String code) {
        return jdbc.sql("""
                INSERT INTO problems (code, title, statement_md, statement_hash, time_limit_ms,
                                      memory_limit_kb, output_limit_kb, checker_type,
                                      scoring_mode, feedback_level, status, owner_id,
                                      published_at, current_testdata_version)
                VALUES (:code, 'Đề thứ hai', 'x', :hash, 1000, 262144, 65536, 'token',
                        'ALL_OR_NOTHING', 'TEST_INDEX', 'PUBLISHED', :owner, now(), 1)
                RETURNING id
                """).param("code", code).param("hash", "c".repeat(64)).param("owner", SETTER_ID)
                .query(Long.class).single();
    }

    private static List<String> cungLuc(List<Runnable> viec) throws Exception {
        var vach = new CyclicBarrier(viec.size());
        List<Future<String>> dangChay = new ArrayList<>();
        try (var luong = Executors.newFixedThreadPool(viec.size())) {
            for (Runnable v : viec) {
                dangChay.add(luong.submit(() -> {
                    vach.await(10, TimeUnit.SECONDS);
                    try {
                        v.run();
                        return "được";
                    } catch (DomainException e) {
                        return e.code();
                    }
                }));
            }
            List<String> ketQua = new ArrayList<>();
            for (Future<String> f : dangChay) {
                ketQua.add(f.get(20, TimeUnit.SECONDS));
            }
            return ketQua;
        }
    }

    private Runnable ganDe(long contestId, long problemId, String nhan) {
        return () -> {
            try (var chu = GiaLapDanhTinh.dongVai(SETTER_ID, "setter", Role.SETTER)) {
                author.themDe(contestId, problemId, nhan, 100);
                assertThat(chu).isNotNull();
            }
        };
    }

    @Test
    @DisplayName("★ DK-07 · bấm đăng ký tám lần cùng lúc → đúng một lượt được, bảy lượt 409 contest.da_dang_ky, một dòng đăng ký, một dòng audit")
    void dk07_dang_ky_dong_thoi() throws Exception {
        long id = kyThi();
        List<Runnable> tamLuot = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            tamLuot.add(() -> {
                try (var dev = GiaLapDanhTinh.dongVai(USER_ID, "dev", Role.USER)) {
                    register.thucHien(id);
                    assertThat(dev).isNotNull();
                }
            });
        }

        List<String> ketQua = cungLuc(tamLuot);

        assertThat(ketQua).filteredOn("được"::equals).hasSize(1);
        assertThat(ketQua).filteredOn("contest.da_dang_ky"::equals).hasSize(7);
        assertThat(jdbc.sql("SELECT count(*) FROM contest_registrations WHERE contest_id = :c")
                .param("c", id).query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE action = 'CONTEST_REGISTERED'")
                .query(Integer.class).single()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ AT-24 · hai đề khác nhau cùng xin nhãn A trong một lúc → một đề được, đề kia 400 contest.nhan_de_trung; kỳ thi chỉ có một đề mang nhãn A")
    void at24_hai_de_cung_xin_mot_nhan() throws Exception {
        long id = kyThi();
        long deHai = de("de-thu-hai");

        List<String> ketQua = cungLuc(List.of(ganDe(id, PROBLEM_ID, "A"), ganDe(id, deHai, "A")));

        assertThat(ketQua).containsExactlyInAnyOrder("được", "contest.nhan_de_trung");
        assertThat(contests.deCua(id)).singleElement()
                .satisfies(de -> assertThat(de.label()).isEqualTo("A"));
    }

    @Test
    @DisplayName("★ AT-24 · một đề được gắn hai lần cùng lúc với hai nhãn → cả hai lượt đều được, kỳ thi vẫn chỉ có một dòng cho đề ấy")
    void at24_mot_de_gan_hai_lan_cung_luc() throws Exception {
        long id = kyThi();

        List<String> ketQua = cungLuc(List.of(ganDe(id, PROBLEM_ID, "A"),
                ganDe(id, PROBLEM_ID, "B")));

        assertThat(ketQua).containsExactly("được", "được");
        assertThat(contests.deCua(id)).singleElement()
                .satisfies(de -> assertThat(de.label()).isIn("A", "B"));
    }
}
