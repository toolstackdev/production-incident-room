package dev.toolstack.cart;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Repository;

@Repository
public class CartRepository {
    private final Map<String, List<String>> carts = Map.of(
            "alice", List.of("kettle", "socks"),
            "bob", List.of("headphones"));

    public Cart load(String user) {
        return new Cart(user, carts.getOrDefault(user, List.of()));
    }

    public record Cart(String owner, List<String> items) {}
}
