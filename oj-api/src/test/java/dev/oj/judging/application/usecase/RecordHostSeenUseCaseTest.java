package dev.oj.judging.application.usecase;

import dev.oj.contract.HostBenchmarkDto;
import dev.oj.judging.application.port.JudgeHostRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class RecordHostSeenUseCaseTest {

    private static final Instant GOC = Instant.parse("2027-01-01T08:00:00Z");

    private final List<String> daGhi = new ArrayList<>();
    private Duration daTroi = Duration.ZERO;
    private boolean databaseHong;

    private final RecordHostSeenUseCase useCase =
            new RecordHostSeenUseCase(new MayChamGia(), new DongHoGia(), JudgingFakes.properties());

    @Test
    @DisplayName("★ VH-04 · máy xin việc dồn dập chỉ ghi một lần mỗi 30 giây, mỗi máy đếm riêng")
    void ghi_thua() {
        useCase.record("may-a");
        useCase.record("may-a");
        useCase.record("may-b");
        daTroi = Duration.ofMillis(29_999);
        useCase.record("may-a");
        assertThat(daGhi).containsExactly("may-a +0s", "may-b +0s");

        daTroi = Duration.ofSeconds(30);
        useCase.record("may-a");
        assertThat(daGhi).endsWith("may-a +30s").hasSize(3);
    }

    @Test
    @DisplayName("★ VH-04 · ghi hỏng → lượt nhận việc vẫn đi tiếp, 30 giây sau ghi lại")
    void ghi_hong_khong_chan_nhan_viec() {
        databaseHong = true;
        assertThatCode(() -> useCase.record("may-a")).doesNotThrowAnyException();

        databaseHong = false;
        daTroi = Duration.ofSeconds(30);
        useCase.record("may-a");
        assertThat(daGhi).containsExactly("may-a +30s");
    }

    private final class MayChamGia implements JudgeHostRepository {

        @Override
        public boolean recordBenchmark(HostBenchmarkDto benchmark) {
            throw new AssertionError("không liên quan tới phép đo tốc độ");
        }

        @Override
        public void markSeen(String hostName, Instant luc) {
            if (databaseHong) {
                throw new IllegalStateException("database không trả lời");
            }
            daGhi.add(hostName + " +" + Duration.between(GOC, luc).toSeconds() + "s");
        }
    }

    private final class DongHoGia extends Clock {

        @Override
        public Instant instant() {
            return GOC.plus(daTroi);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
