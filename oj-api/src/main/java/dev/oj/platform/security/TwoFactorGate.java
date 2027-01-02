package dev.oj.platform.security;

public interface TwoFactorGate {

    /**
     * @return false nếu chưa bật hai lớp
     * @throws AuthorizationException nếu tài khoản không còn là ADMIN đang hoạt động
     */
    boolean duocDungQuyenAdmin(long userId);
}
