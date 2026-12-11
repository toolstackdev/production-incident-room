package dev.toolstack.cart;

import dev.toolstack.cart.CartRepository.Cart;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

@Service
public class FixedCartService {
    private final CartRepository carts;

    public FixedCartService(CartRepository carts) {
        this.carts = carts;
    }

    // The user is a parameter, so it is part of the key: one entry per user.
    // Cost: memory grows with users. In production, bound it (e.g. Caffeine maximumSize + expireAfterWrite).
    @Cacheable(cacheNames = "cartsByUser", key = "#user")
    public Cart cartFor(String user) {
        return carts.load(user);
    }
}
