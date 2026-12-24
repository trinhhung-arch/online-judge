package dev.oj.identity.domain;

/** Mã hai lớp cho test, tính thẳng. Dò tới cả triệu mã thì trên máy bận mã đã hết hạn trước khi dò ra. */
public final class MaTotp {

    private MaTotp() {
    }

    public static String luc(String biMatBase32, long giayUnix) {
        return Totp.sinhMa(Totp.giaiMaBase32(biMatBase32), Math.floorDiv(giayUnix, Totp.BUOC_GIAY));
    }
}
