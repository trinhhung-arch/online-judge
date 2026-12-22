package dev.oj.judging.application.usecase;

import dev.oj.judging.application.port.SubmissionEventBus;
import dev.oj.judging.application.port.SubmissionEventBus.SubmissionEvent;
import dev.oj.judging.application.port.SubmissionEventBus.SubmissionEventListener;
import dev.oj.judging.domain.SubmissionStatus;
import dev.oj.platform.security.Role;
import dev.oj.problems.domain.FeedbackLevel;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WatchSubmissionUseCaseTest {

    private static final long BAI = 101L;

    private final JudgingFakes fakes = new JudgingFakes();
    private final List<SubmissionEvent> daGui = new ArrayList<>();
    private SubmissionEventListener kenh;
    private Runnable luongKhacChenVao = () -> {
    };

    private final WatchSubmissionUseCase useCase = new WatchSubmissionUseCase(
            new GetSubmissionUseCase(JudgingFakes.userIs(7L, Role.USER), fakes.submissions),
            new SubmissionEventBus() {
                @Override
                public void publish(SubmissionEvent event) {
                    throw new UnsupportedOperationException("phía xem không phát sự kiện");
                }

                @Override
                public AutoCloseable subscribe(long submissionId, SubmissionEventListener listener) {
                    kenh = listener;
                    luongKhacChenVao.run();
                    return () -> {
                    };
                }
            });

    @Test
    @DisplayName("★ TD-06 · verdict được ghi đúng lúc đang đăng ký kênh: luồng mở ra vẫn thấy DONE")
    void done_toi_trong_luc_dang_ky() {
        fakes.submissions.found = JudgingFakes.submission(BAI, SubmissionStatus.JUDGING, 1);
        luongKhacChenVao = () -> fakes.submissions.found =
                JudgingFakes.submission(BAI, SubmissionStatus.DONE, 1);

        try (var watch = useCase.start(BAI, daGui::add)) {
            assertThat(watch.current().status())
                    .as("phải đọc trạng thái SAU khi đăng ký — đọc trước thì trang đứng ở JUDGING "
                            + "tới khi luồng hết hạn")
                    .isEqualTo("DONE");
        }
    }

    @Test
    @DisplayName("★ TD-08 · lượt mới đã báo thì mọi sự kiện tới muộn của lượt cũ bị bỏ; QUEUED của chính lượt đang xem thì không")
    void bo_su_kien_cua_luot_cu() {
        moLuong(1);
        var thuHoi = SubmissionEvent.queued(BAI, 1);
        var moi = SubmissionEvent.progress(BAI, 2, 20, 50);
        var xong = SubmissionEvent.done(BAI, 2, "AC");

        kenh.onEvent(thuHoi);
        kenh.onEvent(moi);
        kenh.onEvent(SubmissionEvent.progress(BAI, 1, 40, 50));
        kenh.onEvent(SubmissionEvent.queued(BAI, 1));
        kenh.onEvent(xong);

        assertThat(daGui).containsExactly(thuHoi, moi, xong);
    }

    @Test
    @DisplayName("★ TD-08 · đề NONE: tiến độ không được gửi ra, nhưng vẫn đủ để nhận ra QUEUED của lượt cũ tới muộn")
    void de_none_van_bo_su_kien_cua_luot_cu() {
        fakes.submissions.feedbackLevel = FeedbackLevel.NONE;
        moLuong(1);
        var xong = SubmissionEvent.done(BAI, 2, "WA");

        kenh.onEvent(SubmissionEvent.progress(BAI, 2, 20, 50));
        kenh.onEvent(SubmissionEvent.queued(BAI, 1));
        kenh.onEvent(xong);

        assertThat(daGui).containsExactly(xong);
    }

    private void moLuong(int attempt) {
        fakes.submissions.found = JudgingFakes.submission(BAI, SubmissionStatus.JUDGING, attempt);
        useCase.start(BAI, daGui::add);
    }
}
