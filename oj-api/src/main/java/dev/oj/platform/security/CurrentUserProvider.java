package dev.oj.platform.security;

public interface CurrentUserProvider {

    CurrentUser current();

    /** null là khách. Token quá hạn vẫn ném, để trang đổi phiên rồi hỏi lại thay vì thấy câu trả lời dành cho khách. */
    default CurrentUser currentOrNull() {
        try {
            return current();
        } catch (AuthorizationException e) {
            if (e.laTokenHetHan()) {
                throw e;
            }
            return null;
        }
    }

    record CurrentUser(long id, String handle, Role role, boolean adminChuaBatHaiLop) {

        public CurrentUser {
            if (id <= 0) {
                throw new IllegalArgumentException("id phải dương");
            }
            if (handle == null || handle.isBlank()) {
                throw new IllegalArgumentException("handle không được rỗng");
            }
            if (role == null) {
                throw new NullPointerException("role");
            }
            if (adminChuaBatHaiLop && role != Role.SETTER) {
                throw new IllegalArgumentException("adminChuaBatHaiLop chỉ đi với vai trò đã hạ");
            }
        }

        public CurrentUser(long id, String handle, Role role) {
            this(id, handle, role, false);
        }

        CurrentUser haVaiTroViChuaBatHaiLop() {
            return new CurrentUser(id, handle, Role.SETTER, true);
        }

        public boolean isAdmin() {
            return role.isAdmin();
        }

        /** Bị hạ xuống USER thì hết quyền của người soạn, dù đề và kỳ thi cũ vẫn ghi tên họ. */
        public boolean owns(long ownerId) {
            return role.canAuthorProblems() && this.id == ownerId;
        }
    }
}
