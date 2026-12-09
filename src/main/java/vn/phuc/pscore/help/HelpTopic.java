package vn.phuc.pscore.help;

import org.bukkit.Material;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

public enum HelpTopic {

    GENERAL(
            "general",
            "Tổng quan",
            Material.ENCHANTED_BOOK,
            "Các lệnh cơ bản của máy chủ.",
            List.of(
                    "§e/bal",
                    "§7Xem số dư hiện tại của bạn.",
                    "§e/baltop",
                    "§7Xem bảng xếp hạng tài sản.",
                    "§e/stats [người chơi]",
                    "§7Xem thống kê của bạn hoặc người khác."
            )
    ),

    ECONOMY(
            "economy",
            "Kinh tế",
            Material.GOLD_INGOT,
            "Chuyển tiền và kiểm tra tài khoản.",
            List.of(
                    "§e/pay <người chơi> <số tiền>",
                    "§7Chuyển tiền cho người chơi khác.",
                    "§e/bal",
                    "§7Kiểm tra số dư của bạn.",
                    "§e/baltop",
                    "§7Xem bảng xếp hạng tài sản.",
                    "§7Số tiền được hiển thị rút gọn, ví dụ:",
                    "§f1k = 1.000  §f|  §f1m = 1.000.000"
            )
    ),

    SHOP_SELL(
            "shop",
            "Shop và Sell",
            Material.EMERALD,
            "Mua vật phẩm và bán vật phẩm.",
            List.of(
                    "§e/shop",
                    "§7Mở cửa hàng máy chủ.",
                    "§7Chọn vật phẩm, số lượng và xác nhận mua.",
                    "§7Có các nút +1, +10, +64 và bảng nhập số lượng.",
                    " ",
                    "§e/sell",
                    "§7Mở menu bán vật phẩm.",
                    "§7Xem giá trước khi xác nhận bán.",
                    " ",
                    "§e/worth [vật phẩm] [số lượng]",
                    "§7Xem giá trị bán của vật phẩm.",
                    " ",
                    "§e/toolshop",
                    "§7Cửa hàng công cụ đặc biệt dành cho người có rank."
            )
    ),

    AUCTION_ORDER(
            "auction",
            "AH và Order",
            Material.CHEST,
            "Mua bán và đặt đơn mua vật phẩm.",
            List.of(
                    "§e/ah",
                    "§7Mở Auction House.",
                    "§7Dùng bộ lọc, sắp xếp và tìm kiếm",
                    "§7để tìm tin đăng.",
                    " ",
                    "§e/order",
                    "§7Mở hệ thống đơn mua.",
                    "§7Tìm đơn mua hoặc tạo đơn mới.",
                    " ",
                    "§7Có thể nhập tên vật phẩm bằng",
                    "§7tiếng Việt hoặc tiếng Anh."
            )
    ),

    TELEPORT(
            "teleport",
            "Dịch chuyển",
            Material.ENDER_PEARL,
            "Home, TPA và dịch chuyển ngẫu nhiên.",
            List.of(
                    "§e/home",
                    "§7Mở menu nhà của bạn.",
                    " ",
                    "§e/tpa <người chơi>",
                    "§7Gửi yêu cầu dịch chuyển.",
                    "§e/tpaccept",
                    "§7Chấp nhận yêu cầu dịch chuyển.",
                    "§e/tpdeny",
                    "§7Từ chối yêu cầu dịch chuyển.",
                    "§e/tpauto",
                    "§7Bật hoặc tắt tự động chấp nhận TPA.",
                    "§e/rtp",
                    "§7Mở menu chọn Overworld, Nether hoặc The End."
            )
    ),

    SETTINGS(
            "settings",
            "Cài đặt",
            Material.REPEATER,
            "Tùy chỉnh một số tính năng cá nhân.",
            List.of(
                    "§e/setting",
                    "§7Mở menu cài đặt.",
                    "§7Tùy chỉnh scoreboard, Mob Spawn và âm thanh.",
                    " ",
                    "§e/nv",
                    "§7Bật hoặc tắt Night Vision."
            )
    ),

    CHAT(
            "chat",
            "Tin nhắn riêng",
            Material.PAPER,
            "Nhắn tin riêng với người chơi khác.",
            List.of(
                    "§e/nr <người chơi> <nội dung>",
                    "§7Gửi tin nhắn riêng.",
                    " ",
                    "§e/r <nội dung>",
                    "§7Trả lời người đã nhắn riêng",
                    "§7cho bạn gần nhất.",
                    " ",
                    "§e/block <người chơi>",
                    "§7Chặn pay, TPA, TPAHere và tin nhắn riêng.",
                    "§e/unblock <người chơi>",
                    "§7Bỏ chặn người chơi."
            )
    ),

    HISTORY(
            "history",
            "Lịch sử",
            Material.WRITABLE_BOOK,
            "Xem lịch sử hoạt động của bạn.",
            List.of(
                    "§e/history",
                    "§7Mở toàn bộ lịch sử.",
                    " ",
                    "§e/history ah",
                    "§7Lịch sử Auction House.",
                    "§e/history order",
                    "§7Lịch sử đơn mua.",
                    "§e/history die",
                    "§7Lịch sử bạn bị chết.",
                    "§e/history kill",
                    "§7Lịch sử bạn hạ gục người chơi.",
                    "§e/history sell",
                    "§7Lịch sử bán vật phẩm.",
                    "§e/history shop",
                    "§7Lịch sử mua trong Shop."
            )
    ),

    STAFF(
            "staff",
            "Quản trị",
            Material.COMMAND_BLOCK,
            "Các lệnh dành cho người có quyền.",
            List.of(
                    "§e/staffrole <người chơi> <role>",
                    "§7Cấp role cho người chơi.",
                    "§e/staffunrole <người chơi>",
                    "§7Thu hồi role của người chơi.",
                    " ",
                    "§e/stafftp <người chơi>",
                    "§7Dịch chuyển tức thì đến người chơi.",
                    "§e/stafftphere <người chơi>",
                    "§7Đưa người chơi đến vị trí của Staff.",
                    " ",
                    "§e/damage <sát thương>",
                    "§7Nạp một cú đánh cận chiến kế tiếp khi Staff Mode bật.",
                    "§e/sus",
                    "§7Mở danh sách người chơi có dấu hiệu bất thường.",
                    "§e/sus reload",
                    "§7Tải lại cấu hình phát hiện.",
                    "§e/ban <người chơi> <thời hạn|vv> <lý do>",
                    "§7Ban tạm thời hoặc vĩnh viễn.",
                    " ",
                    "§e/price <item> <giá>",
                    "§7Đặt giá bán; giá 0 để tắt bán.",
                    "§cCác lệnh cần quyền phù hợp."
            )
    );

    private final String key;
    private final String displayName;
    private final Material icon;
    private final String description;
    private final List<String> lines;

    HelpTopic(
            String key,
            String displayName,
            Material icon,
            String description,
            List<String> lines
    ) {
        this.key = key;
        this.displayName = displayName;
        this.icon = icon;
        this.description = description;
        this.lines = List.copyOf(lines);
    }

    public String key() {
        return key;
    }

    public String displayName() {
        return displayName;
    }

    public Material icon() {
        return icon;
    }

    public String description() {
        return description;
    }

    public List<String> lines() {
        return lines;
    }

    public static Optional<HelpTopic> fromInput(String input) {
        if (input == null || input.isBlank()) {
            return Optional.empty();
        }

        String normalized = input.trim().toLowerCase(Locale.ROOT);

        for (HelpTopic topic : values()) {
            if (topic.key.equals(normalized)) {
                return Optional.of(topic);
            }
        }

        return Optional.empty();
    }
                }
