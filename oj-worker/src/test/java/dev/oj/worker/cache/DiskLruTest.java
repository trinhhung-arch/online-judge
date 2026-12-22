package dev.oj.worker.cache;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;

import static org.assertj.core.api.Assertions.assertThat;

class DiskLruTest {

    @TempDir
    Path root;

    @Test
    @DisplayName("vượt dung lượng thì xoá tệp lâu không dùng nhất, giữ tệp vừa dùng")
    void xoa_tep_lau_khong_dung() throws IOException {
        DiskLru lru = new DiskLru(root, 300);
        Path a = them(lru, "a", 100);
        Path b = them(lru, "b", 100);
        Path c = them(lru, "c", 100);
        assertThat(lru.touch(a)).isTrue();

        Path d = them(lru, "d", 100);

        assertThat(b).doesNotExist();
        assertThat(lru.touch(b)).isFalse();
        assertThat(a).exists();
        assertThat(c).exists();
        assertThat(d).exists();
    }

    @Test
    @DisplayName("tệp lớn hơn cả trần vẫn dùng được cho lượt vừa tải nó")
    void tep_lon_hon_tran() throws IOException {
        DiskLru lru = new DiskLru(root, 50);
        Path nho = them(lru, "nho", 10);
        Path lon = them(lru, "lon", 100);

        assertThat(nho).doesNotExist();
        assertThat(lru.touch(lon)).isTrue();
    }

    @Test
    @DisplayName("ghi lại cùng một tệp thì không cộng dung lượng hai lần")
    void ghi_lai_khong_cong_hai_lan() throws IOException {
        DiskLru lru = new DiskLru(root, 250);
        Path a = them(lru, "a", 100);
        them(lru, "a", 100);
        them(lru, "b", 100);

        assertThat(a).exists();
    }

    @Test
    @DisplayName("khởi động lại vẫn tính tệp cũ trên đĩa, cũ nhất bị xoá trước")
    void khoi_dong_lai() throws IOException {
        Path cu = Files.write(root.resolve("cu"), new byte[100]);
        Path moi = Files.write(root.resolve("moi"), new byte[100]);
        Files.setLastModifiedTime(cu, FileTime.fromMillis(1_000));
        Files.setLastModifiedTime(moi, FileTime.fromMillis(2_000));

        DiskLru lru = new DiskLru(root, 250);
        them(lru, "them", 100);

        assertThat(cu).doesNotExist();
        assertThat(lru.touch(moi)).isTrue();
    }

    @Test
    @DisplayName("tệp bị xoá tay thì báo thiếu để tải lại, không trả đường dẫn hỏng")
    void tep_bi_xoa_tay() throws IOException {
        DiskLru lru = new DiskLru(root, 300);
        Path a = them(lru, "a", 100);
        Files.delete(a);

        assertThat(lru.touch(a)).isFalse();
    }

    private Path them(DiskLru lru, String ten, int byteSo) throws IOException {
        Path tep = Files.write(root.resolve(ten), new byte[byteSo]);
        lru.add(tep, byteSo);
        return tep;
    }
}
