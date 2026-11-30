package vn.phuc.pscore.auction.order;

import java.util.Locale;
import java.util.Objects;

public final class OrderFilter {

    private final OrderCategory category;
    private final OrderSortOrder sortOrder;
    private final String searchQuery;

    public OrderFilter(
            OrderCategory category,
            OrderSortOrder sortOrder,
            String searchQuery
    ) {
        this.category = Objects.requireNonNull(category, "category");
        this.sortOrder = Objects.requireNonNull(sortOrder, "sortOrder");
        this.searchQuery = searchQuery == null
                ? ""
                : searchQuery.trim().toLowerCase(Locale.ROOT);
    }

    public static OrderFilter defaults() {
        return new OrderFilter(
                OrderCategory.ALL,
                OrderSortOrder.NEWEST,
                ""
        );
    }

    public OrderCategory getCategory() {
        return category;
    }

    public OrderSortOrder getSortOrder() {
        return sortOrder;
    }

    public String getSearchQuery() {
        return searchQuery;
    }

    public boolean matches(OrderListing listing) {
        if (category != OrderCategory.ALL
                && listing.getCategory() != category) {
            return false;
        }

        return searchQuery.isEmpty()
                || listing.getMaterialKey()
                .toLowerCase(Locale.ROOT)
                .contains(searchQuery);
    }
}
