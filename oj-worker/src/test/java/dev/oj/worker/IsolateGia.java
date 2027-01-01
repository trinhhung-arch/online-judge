package dev.oj.worker;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;

/**
 * Một {@code isolate} giả bằng {@code sh}, cho những tình huống isolate thật không dựng lại được theo ý, như máy chậm
 * đúng 9%. Mọi chương trình đều "chạy" xong ngay và không in gì. Chỉ chạy trên Linux.
 */
public final class IsolateGia {

    private static final String KICH_BAN = """
            #!/bin/sh
            goc='%s'
            while [ $# -gt 0 ]; do
              case "$1" in
                -b) box=$2; shift ;;
                -M) meta=$2; shift ;;
                --init|--cleanup|--run) viec=$1 ;;
                --) shift; break ;;
              esac
              shift
            done
            [ -e "$goc/hong-$box" ] && { echo "box $box hong"; exit 2; }
            case $viec in
              --init) mkdir -p "$goc/$box/box"; echo "$goc/$box" ;;
              --cleanup) rm -rf "$goc/$box" ;;
              --run)
                giay=0.010
                case $1 in
                  *g++) echo chay > "$goc/$box/box/prog" ;;
                  *) if [ -s "$goc/giay" ]; then giay=$(head -n 1 "$goc/giay"); sed -i 1d "$goc/giay"; fi ;;
                esac
                printf 'time:%%s\\ntime-wall:%%s\\ncg-mem:1000\\nexitcode:0\\n' "$giay" "$giay" > "$meta" ;;
            esac
            """;

    private final Path goc;

    public IsolateGia(Path goc) throws IOException {
        this.goc = Files.createDirectories(goc);
        Files.writeString(tep(), KICH_BAN.formatted(goc));
        Files.setPosixFilePermissions(tep(), PosixFilePermissions.fromString("rwxr-xr-x"));
    }

    public Path tep() {
        return goc.resolve("isolate");
    }

    /** Số giây CPU mà các lượt chạy kế tiếp lần lượt báo về. */
    public void giayCpu(String... giay) throws IOException {
        Files.write(goc.resolve("giay"), List.of(giay));
    }

    /** Từ giờ mọi lệnh trên box này đều thất bại. */
    public void lamHong(int box) throws IOException {
        Files.writeString(goc.resolve("hong-" + box), "");
    }

    public void sua(int box) throws IOException {
        Files.deleteIfExists(goc.resolve("hong-" + box));
    }
}
