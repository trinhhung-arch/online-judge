package dev.oj.platform.jobs;

import dev.oj.platform.config.AppPropertiesGia;
import dev.oj.problems.domain.ProblemsException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

class JobRunnerLoiNghiepVuTest {

    private static final Instant LUC = Instant.parse("2026-09-04T07:00:00Z");

    private final JobGia jobs = new JobGia();

    private JobRunner runner(JobHandler handler) {
        return new JobRunner(jobs, List.of(handler),
                AppPropertiesGia.macDinh(), Clock.fixed(LUC, ZoneOffset.UTC));
    }

    private void chayXong(JobRunner runner) throws Exception {
        runner.nhip();
        for (int i = 0; i < 200 && jobs.ketThucCuoi == null; i++) {
            Thread.sleep(10);
        }
        assertThat(jobs.ketThucCuoi).as("job không kết thúc trong 2 giây").isNotNull();
    }

    @Test
    @DisplayName("★ lỗi nghiệp vụ giữ nguyên câu đã viết cho người dùng")
    void loi_nghiep_vu_giu_nguyen_cau_chu() throws Exception {
        chayXong(runner(nem(ProblemsException.khongHopLe("problem.zip_ten_file_la",
                "Gói chứa một mục không hợp lệ: '1.in'. Chỉ chấp nhận problem.yaml và "
                        + "tests/<tên>.in|.out."))));

        assertThat(jobs.ketThucCuoi.status()).isEqualTo(JobStatus.FAILED);
        assertThat(jobs.ketThucCuoi.thongDiep())
                .as("người ra đề phải đọc được chỗ nào sai, không phải một traceId")
                .contains("'1.in'")
                .contains("tests/")
                .doesNotContain("traceId");
    }

    @Test
    @DisplayName("★ và nó cũng vào dòng sự kiện, để dòng thời gian không cụt ở INFO")
    void loi_nghiep_vu_vao_dong_su_kien() throws Exception {
        chayXong(runner(nem(ProblemsException.khongHopLe("problem.zip_thieu_cap",
                "Test '3' thiếu file .out."))));

        assertThat(jobs.suKien)
                .anySatisfy(s -> assertThat(s).contains("ERROR").contains("thiếu file .out"));
    }

    @Test
    @DisplayName("★ lỗi KHÔNG lường trước vẫn phải giấu — bảng jobs thì ADMIN đọc được")
    void loi_that_su_bat_ngo_van_giau() throws Exception {
        chayXong(runner(nem(new NullPointerException("de.ownerId() vì de là null"))));

        assertThat(jobs.ketThucCuoi.thongDiep())
                .as("bất biến #9 — không rò chi tiết nội bộ vào một bảng người khác đọc được")
                .doesNotContain("NullPointerException")
                .doesNotContain("ownerId")
                .contains("traceId");
    }

    @Test
    @DisplayName("JobsException vẫn đi đường cũ của nó")
    void jobs_exception_khong_doi_hanh_vi() throws Exception {
        chayXong(runner(nem(JobsException.daKetThuc())));

        assertThat(jobs.ketThucCuoi.status()).isEqualTo(JobStatus.FAILED);
        assertThat(jobs.ketThucCuoi.thongDiep()).contains("đã kết thúc");
    }

    @Test
    @DisplayName("★ hết suất thì nhịp sau nhận lại ngay; lý do kéo dài thì đợi đủ oj.jobs.pause")
    void hai_kieu_nghi() throws Exception {
        assertThat(nghiBaoLau(JobsException.tamNghiMotNhip("đã đủ 2 bài"))).isEqualTo(Duration.ZERO);
        assertThat(nghiBaoLau(JobsException.tamNghi("đang có kỳ thi")))
                .isEqualTo(AppPropertiesGia.macDinh().jobs().pause())
                .isGreaterThan(AppPropertiesGia.macDinh().jobs().pollInterval());
    }

    private static Duration nghiBaoLau(JobsException lyDo) throws Exception {
        JobGia jobs = new JobGia();
        new JobRunner(jobs, List.of(nem(lyDo)), AppPropertiesGia.macDinh(),
                Clock.fixed(LUC, ZoneOffset.UTC)).nhip();
        for (int i = 0; i < 200 && jobs.nghi == null; i++) {
            Thread.sleep(10);
        }
        return jobs.nghi;
    }

    private static JobHandler nem(RuntimeException loi) {
        return new JobHandler() {
            @Override
            public JobType type() {
                return JobType.TESTDATA_IMPORT;
            }

            @Override
            public void chay(JobContext ctx) {
                throw loi;
            }
        };
    }

    private record KetThuc(JobStatus status, String thongDiep) {
    }

    private static final class JobGia implements JobRepository {
        private final AtomicBoolean daGiao = new AtomicBoolean(false);
        final List<String> suKien = new ArrayList<>();
        volatile KetThuc ketThucCuoi;
        volatile Duration nghi;

        @Override
        public Optional<Job> claim(String leaseOwner, Instant leaseUntil) {
            if (daGiao.compareAndSet(false, true)) {
                return Optional.of(new Job(1L, JobType.TESTDATA_IMPORT, JobStatus.RUNNING,
                        Map.of("problemId", 1L), Map.of(), null, 0,
                        leaseOwner, leaseUntil, 1L, LUC, LUC, null, null));
            }
            return Optional.empty();
        }

        @Override
        public void ketThuc(long jobId, JobStatus status, String errorMessage, Instant luc) {
            ketThucCuoi = new KetThuc(status, errorMessage);
        }

        @Override
        public void ghiSuKien(long jobId, String muc, String thongDiep) {
            suKien.add(muc + " · " + thongDiep);
        }

        @Override public int thuHoiJobTreo(Instant bayGio) { return 0; }
        @Override public long tao(JobType t, Map<String, Object> p, Long c) { throw chuaCan(); }
        @Override public Optional<Job> timTheoId(long j) { throw chuaCan(); }
        @Override public Optional<Job> timChoNguoiGoi(long j, long r, boolean a) {
            throw chuaCan();
        }
        @Override public List<Job> ganDay(Long c, Long s, int g) { throw chuaCan(); }
        @Override public Optional<Job> dangSong(JobType t, String k) { throw chuaCan(); }
        @Override public boolean nhipTim(long j, String o, int d, Integer t, Instant l) {
            return true;
        }
        @Override public void luuViTri(long j, Map<String, Object> v) { throw chuaCan(); }
        @Override public void tamNghi(long j, String l, Duration d) { nghi = d; }
        @Override public void huy(long j, Instant l) { throw chuaCan(); }
        @Override public List<JobEvent> suKienGanDay(long j, int g) { throw chuaCan(); }
    }

    private static UnsupportedOperationException chuaCan() {
        return new UnsupportedOperationException("Không thuộc phạm vi test này");
    }
}
