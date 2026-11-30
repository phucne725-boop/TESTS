package vn.phuc.pscore.sell;

/**
 * Quy định cách nhập bảng giá.
 */
public enum SellPriceImportMode {

    /**
     * Chỉ thêm vật phẩm chưa có giá.
     * Không ghi đè giá đã được Admin thiết lập.
     */
    ONLY_MISSING,

    /**
     * Ghi đè giá hiện tại bằng giá trong dữ liệu nhập.
     */
    OVERWRITE
}
