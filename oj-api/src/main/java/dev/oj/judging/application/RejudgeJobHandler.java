package dev.oj.judging.application;

import dev.oj.judging.application.port.JudgeJobPublisher;
import dev.oj.judging.application.port.RejudgeRepository;
import dev.oj.judging.domain.RejudgeJob;
import dev.oj.platform.config.AppProperties;
import dev.oj.platform.config.RejudgeProperties;
import dev.oj.platform.contest.ContestWindowQuery;
import dev.oj.platform.jobs.JobContext;
import dev.oj.platform.jobs.JobHandler;
import dev.oj.platform.jobs.JobParams;
import dev.oj.platform.jobs.JobType;
import dev.oj.platform.jobs.JobsException;
import dev.oj.platform.settings.SystemSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;
import java.util.Map;

@Component
public class RejudgeJobHandler implements JobHandler {

    private static final Logger log = LoggerFactory.getLogger(RejudgeJobHandler.class);

    public static final String THAM_SO_DE = "problemId";

    static final String VI_TRI = "lastSubmissionId";

    static final String DA_XONG = "daXong";

    static final String CHI_BAI_LECH = "chiBaiLech";

    private final RejudgeRepository rejudge;
    private final JudgeJobPublisher chuong;
    private final ContestWindowQuery lichThi;
    private final SystemSettings congTac;
    private final AppProperties properties;
    private final Clock clock;

    public RejudgeJobHandler(RejudgeRepository rejudge, JudgeJobPublisher chuong,
                             ContestWindowQuery lichThi, SystemSettings congTac,
                             AppProperties properties, Clock clock) {
        this.rejudge = rejudge;
        this.chuong = chuong;
        this.lichThi = lichThi;
        this.congTac = congTac;
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public JobType type() {
        return JobType.REJUDGE;
    }

    @Override
    public void chay(JobContext ctx) {
        long problemId = soNguyen(ctx.params(), THAM_SO_DE);
        long viTri = ctx.viTriDaLuu().containsKey(VI_TRI)
                ? soNguyen(ctx.viTriDaLuu(), VI_TRI) : 0L;
        boolean chiBaiLech = ctx.params().containsKey(JobParams.TESTDATA_VERSION)
                || Boolean.TRUE.equals(ctx.viTriDaLuu().get(CHI_BAI_LECH));

        int tong = rejudge.demBaiCuaDe(problemId);
        int daXong = ctx.viTriDaLuu().containsKey(DA_XONG)
                ? (int) soNguyen(ctx.viTriDaLuu(), DA_XONG) : 0;

        ctx.tienDo(Math.min(daXong, tong), tong);

        while (true) {
            ctx.kiemHuy();
            kiemChotTungLo(ctx);

            int suat = soBaiLoKeTiep();
            List<Long> lo = chiBaiLech ? rejudge.baiLechBoTest(problemId, viTri, suat)
                    : rejudge.baiCuaDe(problemId, viTri, suat);
            if (lo.isEmpty() && !rejudge.baiLechBoTest(problemId, 0L, 1).isEmpty()) {
                chiBaiLech = true;
                viTri = 0L;
                continue;
            }
            if (lo.isEmpty()) {
                ctx.ghiSuKien("INFO", "Đã duyệt hết bài nộp của đề " + problemId);
                ctx.tienDo(tong, tong);
                return;
            }

            for (Long id : lo) {
                rejudge.dayVaoHangDoi(List.of(id)).forEach(this::goCuaImLang);
                if (rejudge.conMangBoTestCu(id)) {
                    ctx.luuViTri(Map.of(VI_TRI, viTri, DA_XONG, daXong, CHI_BAI_LECH, chiBaiLech));
                    throw JobsException.tamNghi("Có bài nộp đang được chấm bằng bộ test hoặc giới hạn cũ. "
                            + "Chấm lại sẽ tự chạy tiếp khi bài đó có kết quả.");
                }
                viTri = id;
                daXong++;
            }

            ctx.luuViTri(Map.of(VI_TRI, viTri, DA_XONG, daXong, CHI_BAI_LECH, chiBaiLech));
            ctx.tienDo(Math.min(daXong, tong), tong);
            log.debug("Rejudge đề {}: xong lô {} bài, tới id {}", problemId, lo.size(), viTri);
        }
    }

    private int soBaiLoKeTiep() {
        RejudgeProperties cauHinh = properties.judge().rejudge();
        RejudgeJob.NhipHangDoi nhip = rejudge.doNhip();
        if (nhip.liveDangChoLauHon(cauHinh.liveWaitBrake(), clock.instant())) {
            throw JobsException.tamNghi("Bài nộp trực tiếp đang phải chờ quá "
                    + cauHinh.liveWaitBrake().toSeconds() + " giây — nhường chỗ cho họ. "
                    + "Chấm lại sẽ tự chạy tiếp khi hàng đợi thông.");
        }
        int suat = RejudgeJob.suatConLai(nhip, cauHinh.maxInFlight(),
                cauHinh.liveWaitBrake(), clock.instant());
        if (suat == 0) {
            throw JobsException.tamNghiMotNhip("Đã đủ " + cauHinh.maxInFlight()
                    + " bài chấm lại đang chờ hoặc đang chấm (trần 30% năng lực). Chạy tiếp khi máy "
                    + "chấm rút bớt — đây là nhịp bình thường, không phải sự cố.");
        }
        return Math.min(suat, cauHinh.batchSize());
    }

    private void kiemChotTungLo(JobContext ctx) {
        if (!congTac.bat(SystemSettings.REJUDGE, true)) {
            ctx.ghiSuKien("WARN", "Công tắc rejudge đã bị tắt — dừng lại.");
            throw JobsException.tamNghi("Chấm lại hàng loạt đang bị tắt trên toàn hệ thống.");
        }
        if (lichThi.coKyThiDangChay()) {
            ctx.ghiSuKien("WARN", "Một kỳ thi vừa khai mạc — chấm lại tạm dừng tới khi thi xong.");
            throw JobsException.tamNghi("Đang có kỳ thi diễn ra — chấm lại tạm dừng.");
        }
    }

    private void goCuaImLang(long submissionId) {
        try {
            chuong.publishRejudgeEnqueued(submissionId);
        } catch (RuntimeException e) {
            log.warn("Không gõ cửa được cho submission {} — bài vẫn trong judge_queue: {}",
                    submissionId, e.toString());
        }
    }

    private static long soNguyen(Map<String, Object> nguon, String khoa) {
        Object v = nguon.get(khoa);
        if (v instanceof Number n) {
            return n.longValue();
        }
        throw new IllegalStateException("Thiếu tham số số nguyên '" + khoa + "' trong job");
    }
}
