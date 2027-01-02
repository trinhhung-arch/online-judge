package dev.oj.it;

import com.github.dockerjava.api.async.ResultCallback;
import com.github.dockerjava.api.model.Frame;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.images.builder.Transferable;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Một container đóng vai máy chủ: script sao lưu và Postgres đều thật, chỉ lệnh {@code docker} là giả. */
final class MaySaoLuu {

    record KetQua(int ma, String ra) {
    }

    /** Đĩa 1 MB để dựng cảnh đĩa đầy. */
    static final String DIA_NHO = "/dia-nho";

    private static final List<String> SCRIPT =
            List.of("sao-luu-db", "khoi-phuc-db", "sao-luu-goc", "sao-luu-testdata", "kiem-wal");

    // "Trong container" ở đây là ngay tại chỗ. Vào và ra đi qua ống như docker thật: ghi thẳng vào tệp thì pg_dump
    // tua lại được, và ra một tệp khác tệp trên máy thật.
    private static final String DOCKER_GIA = """
            #!/bin/bash
            case $1 in
                inspect) case $3$4 in
                    *Env*) printf '%s\\n' "MINIO_ROOT_USER=$MINIO_ROOT_USER" "MINIO_ROOT_PASSWORD=$MINIO_ROOT_PASSWORD" ;;
                    *oj-worker) echo "${WORKER_CHAY:-false}" ;;
                    *) echo "${DOCKER_CHAY:-true}" ;;
                    esac ;;
                run)
                    while [ "$1" != -v ]; do shift; done
                    ln -sfn "${2%:/ban-sao}" /ban-sao
                    HOME=/tmp exec sh -c "${@: -1}" ;;
                ps) [ "${DOCKER_CHAY:-true}" = true ] && echo oj-postgres ;;
                exec)
                    shift; i=0; vai=
                    while [[ $1 == -* ]]; do case $1 in -i) i=1 ;; -u) vai="su-exec $2"; shift ;; esac; shift; done
                    shift; set -- $vai "$@"
                    if [ $i = 1 ]; then cat | "$@" | cat; else "$@" < /dev/null | cat; fi
                    ma=("${PIPESTATUS[@]}")
                    [ "${ma[i]}" -ne 0 ] && exit "${ma[i]}"
                    exit "${ma[i + 1]}" ;;
            esac
            """;

    private MaySaoLuu() {
    }

    static <C extends GenericContainer<?>> C trangBi(C may) {
        may.withCopyToContainer(Transferable.of(DOCKER_GIA, 0755), "/usr/local/bin/docker");
        for (String script : SCRIPT) {
            may.withCopyFileToContainer(
                    MountableFile.forHostPath("../scripts/" + script + ".sh", 0755), "/kiem/" + script + ".sh");
        }
        return may;
    }

    /** Cụm Postgres mới dựng, có role tạo bằng đúng init script của máy thật, chưa có dữ liệu. */
    static PostgreSQLContainer cumMoi() {
        PostgreSQLContainer pg = trangBi(new PostgreSQLContainer("postgres:16-alpine"))
                .withDatabaseName("goc").withUsername("ojuser")
                .withTmpFs(Map.of(DIA_NHO, "rw,size=1m"))
                // Postgres mà là tiến trình số 1 thì nhận mọi lệnh bị bỏ lại làm con: lệnh ấy chết lạ là cả cụm khởi động lại.
                .withCreateContainerCmdModifier(lenh -> lenh.getHostConfig().withInit(true));
        pg.withCopyFileToContainer(MountableFile.forHostPath("../infra/postgres/init/01-roles.sql"),
                "/docker-entrypoint-initdb.d/01-roles.sql");
        for (String tep : List.of("du-lieu-mau.sql", "noi-dung.sql")) {
            pg.withCopyFileToContainer(MountableFile.forClasspathResource("sao-luu/" + tep), "/" + tep);
        }
        pg.start();
        return pg;
    }

    /** Cụm có DB "goc": lược đồ thật, dữ liệu ở mọi bảng. Mỗi ca nhân bản DB này ra dùng riêng. */
    static PostgreSQLContainer cumCoDuLieu() {
        PostgreSQLContainer pg = cumMoi();
        flyway(pg, "goc").load().migrate();
        ra(pg, "psql -q -v ON_ERROR_STOP=1 -1 -U ojuser -d goc -f /du-lieu-mau.sql");
        return pg;
    }

    /** Lấy một đoạn trong tệp của repo, để test chạy đúng dòng lệnh mà máy thật và tài liệu đang dùng. */
    static String trich(String tep, String mau) {
        try {
            Matcher m = Pattern.compile(mau).matcher(Files.readString(Path.of("..", tep)));
            assertThat(m.find()).as("không thấy %s trong %s", mau, tep).isTrue();
            return m.group(1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String jdbcUrl(PostgreSQLContainer pg, String db) {
        return pg.getJdbcUrl().replace("/goc", "/" + db);
    }

    static FluentConfiguration flyway(PostgreSQLContainer pg, String db) {
        return Flyway.configure().dataSource(jdbcUrl(pg, db), pg.getUsername(), pg.getPassword())
                .locations("classpath:db/migration", "classpath:db/dev-seed");
    }

    static KetQua chay(GenericContainer<?> may, String lenh) {
        try {
            ExecResult kq = may.execInContainer("bash", "-c", lenh);
            return new KetQua(kq.getExitCode(), kq.getStdout() + kq.getStderr());
        } catch (IOException e) {
            throw new UncheckedIOException(lenh, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** Chạy một lệnh phải thành công, trả về thứ nó in ra. */
    static String ra(GenericContainer<?> may, String lenh) {
        KetQua kq = chay(may, lenh);
        assertThat(kq.ma()).as("%s%n%s", lenh, kq.ra()).isZero();
        return kq.ra().trim();
    }

    /** Có terminal thật và có người gõ: khôi phục thật từ chối chạy khi thiếu một trong hai. */
    static KetQua goTrongTerminal(GenericContainer<?> may, String lenh, String go) {
        var docker = may.getDockerClient();
        String id = docker.execCreateCmd(may.getContainerId()).withTty(true)
                .withAttachStdin(true).withAttachStdout(true).withAttachStderr(true)
                .withCmd("bash", "-c", lenh).exec().getId();
        var ra = new ByteArrayOutputStream();
        try {
            boolean xong = docker.execStartCmd(id).withTty(true)
                    .withStdIn(new ByteArrayInputStream((go + "\n").getBytes(StandardCharsets.UTF_8)))
                    .exec(new ResultCallback.Adapter<Frame>() {
                        @Override
                        public void onNext(Frame khuc) {
                            ra.writeBytes(khuc.getPayload());
                        }

                        @Override
                        public void onError(Throwable e) {
                            onComplete(); // Docker trên Windows báo lỗi đường ống thay cho "hết luồng"
                        }
                    }).awaitCompletion(60, TimeUnit.SECONDS);
            assertThat(xong).as("%s chưa xong sau 60 giây: %s", lenh, ra).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
        DiemHenSql.cho(() -> !docker.inspectExecCmd(id).exec().isRunning());
        return new KetQua(docker.inspectExecCmd(id).exec().getExitCodeLong().intValue(),
                ra.toString(StandardCharsets.UTF_8));
    }

    static String noiDung(GenericContainer<?> may, String db) {
        return ra(may, "psql -v ON_ERROR_STOP=1 -U ojuser -d " + db + " -tAf /noi-dung.sql");
    }

    /** Lược đồ kèm chủ sở hữu và mọi GRANT. pg_dump chèn hai dòng \\restrict ngẫu nhiên mỗi lần chạy. */
    static String luocDo(GenericContainer<?> may, String db) {
        return ra(may, "pg_dump -s -U ojuser -d " + db + " | grep -vE '^.(un)?restrict '");
    }
}
