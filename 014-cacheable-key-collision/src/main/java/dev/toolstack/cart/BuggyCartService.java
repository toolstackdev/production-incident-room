package dev.toolstack.cart;

import dev.toolstack.cart.CartRepository.Cart;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

@Service
public class BuggyCartService {
    private final CartRepository carts;

    public BuggyCartService(CartRepository carts) {
        this.carts = carts;
    }

    // No parameters -> the default key generator returns SimpleKey.EMPTY for EVERY caller.
    // The user comes from hidden context, which the cache key never sees.
    @Cacheable("carts")
    public Cart myCart() {
        return carts.load(CurrentUser.get());
    }
}
