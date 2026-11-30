package vn.phuc.pscore.auction.order;

import java.util.List;

public final class OrderPage {

    private final List<OrderListing> orders;
    private final int page;
    private final int pageSize;
    private final int totalOrders;

    public OrderPage(
            List<OrderListing> orders,
            int page,
            int pageSize,
            int totalOrders
    ) {
        if (page < 0 || pageSize <= 0 || totalOrders < 0) {
            throw new IllegalArgumentException("Invalid order page values.");
        }

        this.orders = List.copyOf(orders);
        this.page = page;
        this.pageSize = pageSize;
        this.totalOrders = totalOrders;
    }

    public List<OrderListing> getOrders() { return orders; }
    public int getPage() { return page; }
    public int getPageSize() { return pageSize; }
    public int getTotalOrders() { return totalOrders; }

    public int getTotalPages() {
        return totalOrders == 0
                ? 0
                : (int) (((long) totalOrders + pageSize - 1) / pageSize);
    }

    public boolean hasPrevious() {
        return page > 0;
    }

    public boolean hasNext() {
        return (page + 1L) * pageSize < totalOrders;
    }
}
