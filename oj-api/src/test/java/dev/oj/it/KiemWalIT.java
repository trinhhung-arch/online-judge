package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.utility.MountableFile;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class KiemWalIT {

    private static final String DOCKER_GIA = """
            #!/bin/sh
            [ "$1" = ps ] && exec echo oj-postgres
            shift
            [ "$1" = -u ] && shift 2
            shift
            exec "$@"
            """;

    @Test
    @DisplayName("★ Postgres vừa bật lại: lệnh lưu WAL tốt thì không báo oan, hỏng thì không báo khoẻ")
    void ngay_sau_khi_postgres_bat_lai() throws IOException, InterruptedException {
        try (GenericContainer<?> may = new GenericContainer<>("postgres:16-alpine")
                .withCommand("sleep", "infinity")
                .withEnv("OJ_DB_NAME", "postgres")
                .withCopyToContainer(Transferable.of(DOCKER_GIA, 0755), "/usr/local/bin/docker")
                .withCopyToContainer(Transferable.of("#!/bin/sh\n", 0755), "/kiem/sao-luu-goc.sh")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../scripts/kiem-wal.sh", 0755), "/kiem/kiem-wal.sh")) {
            may.start();
            chay(may, "mkdir /wal-archive && chown postgres /wal-archive && su-exec postgres initdb -U ojuser");

            for (String lan : List.of("bật lần đầu", "bật lại")) {
                batPostgres(may, "cp %p /wal-archive/%f");
                ExecResult tot = chay(may, "/kiem/kiem-wal.sh");
                assertThat(tot.getExitCode()).as("%s, lệnh lưu tốt: %s", lan, tot).isZero();
            }

            batPostgres(may, "false");
            ExecResult hong = chay(may, "/kiem/kiem-wal.sh");
            assertThat(hong.getExitCode())
                    .as("pg_stat_archiver còn nguyên số liệu của lần chạy trước, không được dựa vào nó: %s", hong)
                    .isNotZero();
        }
    }

    private static void batPostgres(GenericContainer<?> may, String lenhLuu)
            throws IOException, InterruptedException {
        ExecResult kq = chay(may, """
                su-exec postgres pg_ctl -w restart -m fast -l /tmp/postgres.log \
                    -o "-c archive_mode=on -c archive_timeout=1s -c archive_command='%s'"
                """.formatted(lenhLuu));
        assertThat(kq.getExitCode()).as("bật Postgres: %s", kq).isZero();
    }

    private static ExecResult chay(GenericContainer<?> may, String lenh)
            throws IOException, InterruptedException {
        return may.execInContainer("sh", "-c", lenh);
    }
}
