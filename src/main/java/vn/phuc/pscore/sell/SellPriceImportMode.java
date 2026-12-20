package vn.phuc.pscore.sell;

/**
 * Quy định cách nhập bảng giá từ cấu hình.
 */
public enum SellPriceImportMode {

    /**
     * Chỉ thêm vật phẩm chưa có giá.
     * Không thay đổi bất kỳ giá nào đã tồn tại trong database.
     */
    ONLY_MISSING,

    /**
     * Cập nhật giá mặc định từ sell-prices.yml.
     * Những vật phẩm từng được nhân viên chỉnh bằng /price sẽ được giữ nguyên.
     */
    UPDATE_DEFAULTS,

    /**
     * Ghi đè giá hiện tại bằng dữ liệu nhập, không áp dụng bảo vệ giá nhân viên.
     * Chỉ dùng cho thao tác được người quản trị chủ động yêu cầu.
     */
    OVERWRITE
}
