package dev.oj.worker.pipeline;

import dev.oj.contract.JudgeJobDto;
import dev.oj.contract.JudgeResultDto;
import dev.oj.contract.Verdict;
import dev.oj.worker.ApiGia;
import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.client.JudgeApiClient.JudgeApiException;
import dev.oj.worker.client.JudgeDoorbell;
import dev.oj.worker.client.ResultBuffer;
import dev.oj.worker.config.WorkerProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.LongStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

class JudgeLoopMatKetNoiTest {

    private static final int SLOT = 6;
    private static final WorkerProperties PROPS = WorkerFixtures.properties(
            Path.of(System.getProperty("java.io.tmpdir"), "oj-worker-test"));

    private final ApiGia api = new ApiGia();

    static Stream<Arguments> kieuHong() {
        return Stream.of(arguments("API trả 5xx, hoặc không nối được", new JudgeApiException("503", true)),
                arguments("API từ chối khoá bí mật", new JudgeApiException("401", false)),
                arguments("lỗi không ai lường trước", new IllegalStateException("la")));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @MethodSource("kieuHong")
    @DisplayName("★ NC-02 · API hỏng giữa lúc đang chấm rồi sống lại: đủ 60 bài, mỗi bài đúng một kết quả, cả sáu slot vẫn làm việc")
    void song_lai_thi_cham_tiep(String ten, RuntimeException loi) throws Exception {
        LongStream.rangeClosed(1, 60).forEach(id -> api.hangDoi.add(bai(id)));
        var henSauSlot = new CyclicBarrier(SLOT);

        chay(job -> {
            ngu(5);
            if (job.submissionId() > 60) {
                try {
                    henSauSlot.await(5, TimeUnit.SECONDS);
                } catch (Exception e) {
                    throw new IllegalStateException("thiếu slot", e);
                }
            }
            return dung(job);
        }, () -> {
            cho(() -> api.daNhan.size() >= 12);
            api.loiXinViec = loi;
            api.loiNhanKetQua = new JudgeApiException("503", true);
            ngu(200);
            api.loiXinViec = null;
            api.loiNhanKetQua = null;
            cho(() -> api.daNhan.size() == 60);

            LongStream.rangeClosed(61, 66).forEach(id -> api.hangDoi.add(bai(id)));
            cho(() -> api.daNhan.size() == 66);
        });

        assertThat(api.daNhan).extracting(JudgeResultDto::verdict).containsOnly(Verdict.AC);
        assertThat(api.daNhan).extracting(JudgeResultDto::submissionId)
                .containsExactlyInAnyOrderElementsOf(LongStream.rangeClosed(1, 66).boxed().toList());
    }

    @Test
    @DisplayName("★ NC-03 · API chưa bật lúc worker khởi động: sáu slot giãn nhịp chứ không gọi dồn dập, API lên thì nhận việc")
    void api_bat_sau_worker() throws Exception {
        api.loiXinViec = new JudgeApiException("không nối được", true);

        chay(JudgeLoopMatKetNoiTest::dung, () -> {
            ngu(1_000);
            assertThat(api.soLanXin.get())
                    .as("không giãn nhịp thì mỗi giây là khoảng 600 lời gọi").isBetween(SLOT, 100);

            api.hangDoi.add(bai(1));
            api.loiXinViec = null;
            cho(() -> api.daNhan.size() == 1);
        });
    }

    private void chay(dev.oj.worker.run.JudgeRunner runner, ViecLam viec) throws Exception {
        try (var buffer = new ResultBuffer(api, PROPS)) {
            var loop = new JudgeLoop(api, runner, buffer, new JudgeDoorbell(), PROPS);
            loop.start();
            try {
                viec.lam();
            } finally {
                loop.stop();
            }
        }
    }

    private interface ViecLam {
        void lam() throws Exception;
    }

    private static JudgeJobDto bai(long id) {
        return WorkerFixtures.bai(id, "Main.py", "print(7)", 1_000);
    }

    private static JudgeResultDto dung(JudgeJobDto job) {
        return new JudgeResultDto(job.submissionId(), job.attempt(), Verdict.AC, 100, 100, null, 2, 5, 1_024, null, null,
                PROPS.hostName(), PROPS.hostFactor(), Instant.now(), List.of());
    }

    private static void ngu(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void cho(BooleanSupplier xong) {
        for (int i = 0; !xong.getAsBoolean(); i++) {
            assertThat(i).as("chờ quá 10 giây").isLessThan(1_000);
            ngu(10);
        }
    }
}
