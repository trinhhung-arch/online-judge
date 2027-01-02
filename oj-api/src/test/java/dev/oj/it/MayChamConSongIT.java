package dev.oj.it;

import dev.oj.contract.ClaimRequestDto;
import dev.oj.contract.HostBenchmarkDto;
import dev.oj.contract.JudgeEndpoints;
import dev.oj.judging.infrastructure.QueueMetricsSampler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MayChamConSongIT extends HttpIT {

    private static final String SECRET = "x".repeat(32);

    private final String may = "may-cham-" + UUID.randomUUID();

    @Autowired
    private QueueMetricsSampler mau;

    @BeforeEach
    void themMay() {
        jdbc.sql("INSERT INTO judge_hosts (name, arch, judge_slots) VALUES (:ten, 'amd64', 1)")
                .param("ten", may).update();
    }

    @AfterEach
    void xoaMay() {
        jdbc.sql("DELETE FROM judge_queue").update();
        jdbc.sql("DELETE FROM host_benchmarks").update();
        jdbc.sql("DELETE FROM judge_hosts WHERE name = :ten").param("ten", may).update();
    }

    @Test
    @DisplayName("★ VH-04 · máy chấm vừa xin việc là online ngay, không đợi tới lượt đo tốc độ")
    void xin_viec_la_online() {
        assertThat(mayOnlineTrenTrang()).isZero();

        assertThat(goiNoiBo(JudgeEndpoints.CLAIM, ClaimRequestDto.single(may, "amd64")))
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(mayOnlineTrenTrang()).isEqualTo(1);
    }

    @Test
    @DisplayName("★ VH-04 · máy chấm im lặng quá 2 phút → trang trạng thái không còn đếm nó")
    void im_lang_la_mat() {
        xinViecLanCuoi("1 minute");
        assertThat(mayOnlineTrenTrang()).isEqualTo(1);

        xinViecLanCuoi("3 minutes");
        assertThat(mayOnlineTrenTrang()).isZero();
    }

    @Test
    @DisplayName("★ VH-04 · mọi slot bận chấm bài dài nên không xin việc → vẫn online chừng nào còn giữ lease")
    void dang_cham_bai_dai_van_online() {
        goi(http.post().uri("/api/v1/submissions").header("Authorization", bearerDev())
                .body(Map.of("problemId", PROBLEM_ID, "languageCode", "cpp20", "source", "int main(){}")));
        assertThat(goiNoiBo(JudgeEndpoints.CLAIM, ClaimRequestDto.single(may, "amd64")))
                .isEqualTo(HttpStatus.OK);
        xinViecLanCuoi("10 minutes");
        assertThat(mayOnlineTrenTrang()).isEqualTo(1);

        jdbc.sql("UPDATE judge_queue SET lease_until = now() - interval '1 second'").update();
        assertThat(mayOnlineTrenTrang()).isZero();
    }

    @Test
    @DisplayName("★ VH-04 · đồng hồ máy chấm chạy nhanh một giờ → phép đo của nó không giữ nó online")
    void dong_ho_may_cham_lech_khong_giu_online() {
        assertThat(goiNoiBo(JudgeEndpoints.BENCHMARK, new HostBenchmarkDto(may, "amd64",
                Instant.now().plusSeconds(3600), 630, new BigDecimal("1.000"), true, null)))
                .isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(mayOnlineTrenTrang()).isZero();
    }

    private int mayOnlineTrenTrang() {
        mau.layMau();
        return (int) goi(http.get().uri("/api/v1/status")).getBody().get("mayChamSong");
    }

    private void xinViecLanCuoi(String cachDay) {
        jdbc.sql("UPDATE judge_hosts SET last_seen_at = now() - CAST(:cachDay AS interval) WHERE name = :ten")
                .param("cachDay", cachDay).param("ten", may).update();
    }

    private HttpStatusCode goiNoiBo(String duong, Object than) {
        return http.post().uri(duong).header(JudgeEndpoints.SECRET_HEADER, SECRET).body(than)
                .exchange((req, res) -> res.getStatusCode());
    }
}
