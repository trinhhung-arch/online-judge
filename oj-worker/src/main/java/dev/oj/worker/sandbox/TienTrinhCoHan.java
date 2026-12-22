package dev.oj.worker.sandbox;

import dev.oj.worker.run.OutputLimiter;

import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class TienTrinhCoHan {

    private TienTrinhCoHan() {
    }

    record KetQua(int maThoat, OutputLimiter.Captured stdout, OutputLimiter.Captured stderr) {
    }

    static KetQua chay(ProcessBuilder lenh, String ten, long tranStdout, long tranStderr,
                       Duration han, Duration hanDon) throws IOException {
        Process process = lenh.start();
        try {
            Future<OutputLimiter.Captured> stdout = bom(process.getInputStream(), tranStdout, ten);
            Future<OutputLimiter.Captured> stderr = bom(process.getErrorStream(), tranStderr, ten);
            if (!process.waitFor(han.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new SandboxException(ten + " không thoát sau " + han
                        + " — chính sandbox treo, không phải bài nộp");
            }
            return new KetQua(process.exitValue(),
                    stdout.get(hanDon.toMillis(), TimeUnit.MILLISECONDS),
                    stderr.get(hanDon.toMillis(), TimeUnit.MILLISECONDS));
        } catch (TimeoutException e) {
            throw new SandboxException(ten + " đã thoát nhưng output chưa đóng sau " + hanDon, e);
        } catch (ExecutionException e) {
            throw new SandboxException("Lỗi đọc output của " + ten, e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SandboxException("Bị ngắt khi đang chạy " + ten, e);
        } finally {
            dung(process, hanDon);
        }
    }

    private static Future<OutputLimiter.Captured> bom(InputStream nguon, long tran, String ten) {
        FutureTask<OutputLimiter.Captured> viec = new FutureTask<>(() -> {
            try (InputStream in = nguon) {
                return OutputLimiter.drain(in, tran);
            }
        });
        Thread luong = new Thread(viec, "oj-output " + ten);
        luong.setDaemon(true);
        luong.start();
        return viec;
    }

    private static void dung(Process process, Duration hanDon) {
        if (!process.isAlive()) {
            return;
        }
        List<ProcessHandle> con = process.descendants().toList();
        process.destroy();
        if (!thoatTrong(process, hanDon)) {
            process.destroyForcibly();
            con.forEach(ProcessHandle::destroyForcibly);
        }
    }

    private static boolean thoatTrong(Process process, Duration han) {
        boolean daNgat = Thread.interrupted();
        try {
            return process.waitFor(han.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            daNgat = true;
            return false;
        } finally {
            if (daNgat) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
