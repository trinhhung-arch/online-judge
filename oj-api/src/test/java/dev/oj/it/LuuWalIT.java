package dev.oj.it;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.Container.ExecResult;
import org.testcontainers.containers.GenericContainer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class LuuWalIT {

    private static final Path COMPOSE = Path.of("..", "docker-compose.yml");

    @Test
    @DisplayName("★ gặp lại đoạn WAL đã có trong kho: giống hệt thì xong, khác thì báo hỏng và không ghi đè")
    void gap_lai_doan_wal_da_co_trong_kho() throws IOException, InterruptedException {
        String luu = archiveCommand().replace("%f", "doan").replace("%p", "/tmp/doan");

        try (GenericContainer<?> may = new GenericContainer<>("postgres:16-alpine")
                .withCommand("sleep", "infinity")) {
            may.start();
            chay(may, "mkdir /wal-archive && head -c 100000 /dev/urandom > /tmp/doan");

            assertThat(chay(may, luu).getExitCode()).as("lưu lần đầu").isZero();
            assertThat(chay(may, "gunzip -c /wal-archive/doan.gz | cmp - /tmp/doan").getExitCode())
                    .as("bản trong kho khớp bản gốc").isZero();
            assertThat(chay(may, luu).getExitCode())
                    .as("Postgres sập trước khi ghi nhận thì chép lại đúng đoạn này. Báo hỏng ở đây "
                            + "là kho kẹt mãi và pg_wal phình tới khi đầy đĩa")
                    .isZero();

            chay(may, "echo khac | gzip > /wal-archive/doan.gz");
            assertThat(chay(may, luu).getExitCode()).as("tệp trong kho khác nội dung").isNotZero();
            assertThat(chay(may, "gunzip -c /wal-archive/doan.gz").getStdout())
                    .as("tệp trong kho không được ghi đè").isEqualTo("khac\n");
        }
    }

    private static ExecResult chay(GenericContainer<?> may, String lenh)
            throws IOException, InterruptedException {
        return may.execInContainer("sh", "-c", lenh);
    }

    private static String archiveCommand() throws IOException {
        Matcher m = Pattern.compile("(?m)^\\s*- archive_command=(.+)$").matcher(Files.readString(COMPOSE));
        assertThat(m.find()).as("không thấy archive_command trong %s", COMPOSE).isTrue();
        return m.group(1).trim();
    }
}
