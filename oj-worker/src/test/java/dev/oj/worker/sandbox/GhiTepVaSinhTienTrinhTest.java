package dev.oj.worker.sandbox;

import dev.oj.worker.WorkerFixtures;
import dev.oj.worker.config.WorkerProperties.Sandbox;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tiến trình con sinh ra đúng lúc ghi sẽ giữ luôn tệp đang ghi; chạy tệp ấy thì Linux báo "Text file busy" và bài đúng
 * thành RE. Lỗi chỉ hiện vài lần trong nghìn lượt, nên ở đây dùng ống (FIFO) để giữ nguyên khoảnh khắc ấy: bên mở một
 * đầu ống đứng chờ cho tới khi có người mở đầu kia.
 */
@DisabledOnOs(OS.WINDOWS)
class GhiTepVaSinhTienTrinhTest {

    private static final ReentrantReadWriteLock KHOA = (ReentrantReadWriteLock) TienTrinhCoHan.GHI_HAY_SINH;

    @TempDir
    Path thuMuc;
    private IsolateBox box;

    @BeforeEach
    void moBoxGia() throws IOException {
        Path goc = Files.createDirectories(thuMuc.resolve("0/box")).getParent();
        Path isolate = Files.writeString(thuMuc.resolve("isolate"), "#!/bin/sh\necho '" + goc + "'\n");
        Files.setPosixFilePermissions(isolate, PosixFilePermissions.fromString("rwxr-xr-x"));
        Sandbox s = WorkerFixtures.sandbox(thuMuc);
        box = IsolateBox.open(new Sandbox(true, isolate, s.boxRoot(), 0, s.watchdogSlack(), s.programPath(), s.compile(),
                s.run(), s.cache(), s.benchmark()), 0, thuMuc.resolve("meta"));
    }

    @Test
    @DisplayName("★ đang ghi tệp vào box thì chưa tiến trình nào được sinh ra")
    void dang_ghi_thi_chua_sinh() throws Exception {
        Path ong = ong(box.boxDir().resolve("prog"));

        khongChenNgang(ong, this::ghi, KHOA::isWriteLocked, () -> sinh(new ProcessBuilder("true")));
    }

    @Test
    @DisplayName("★ đang sinh tiến trình thì chưa tệp nào được ghi vào box")
    void dang_sinh_thi_chua_ghi() throws Exception {
        Path ong = ong(thuMuc.resolve("stdin"));

        khongChenNgang(ong, () -> sinh(new ProcessBuilder("true").redirectInput(ong.toFile())),
                () -> KHOA.getReadLockCount() > 0, this::ghi);
    }

    private static void khongChenNgang(Path ong, Callable<?> truoc, BooleanSupplier truocDaVao, Callable<?> sau)
            throws Exception {
        FutureTask<?> dangDo = batDau(truoc);
        for (int i = 0; i < 500 && !truocDaVao.getAsBoolean(); i++) {
            Thread.sleep(10);
        }
        FutureTask<?> denSau = batDau(sau);
        Thread.sleep(300);
        boolean chenNgang = denSau.isDone();

        try (var moCaHaiDau = new RandomAccessFile(ong.toFile(), "rw")) {
            dangDo.get(10, TimeUnit.SECONDS);
            denSau.get(10, TimeUnit.SECONDS);
        }
        assertThat(chenNgang).as("việc đến sau làm xong trong lúc việc trước còn dở").isFalse();
    }

    private Void ghi() {
        box.write("prog", new byte[]{1});
        return null;
    }

    private static TienTrinhCoHan.KetQua sinh(ProcessBuilder lenh) throws IOException {
        return TienTrinhCoHan.chay(lenh, "tien-trinh-thu", 10, 10, Duration.ofSeconds(10), Duration.ofSeconds(10));
    }

    private static FutureTask<?> batDau(Callable<?> viec) {
        var luot = new FutureTask<>(viec);
        Thread.ofPlatform().daemon().start(luot);
        return luot;
    }

    private static Path ong(Path duongDan) throws Exception {
        assertThat(new ProcessBuilder("mkfifo", duongDan.toString()).start().waitFor()).isZero();
        return duongDan;
    }
}
