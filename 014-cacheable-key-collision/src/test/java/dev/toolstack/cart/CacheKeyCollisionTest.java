package dev.toolstack.cart;

import static org.assertj.core.api.Assertions.assertThat;

import dev.toolstack.cart.CartRepository.Cart;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;

@SpringBootTest
class CacheKeyCollisionTest {

    @Autowired BuggyCartService buggy;
    @Autowired FixedCartService fixed;
    @Autowired CacheManager caches;

    @BeforeEach
    void clearCaches() {
        caches.getCacheNames().forEach(n -> caches.getCache(n).clear());
    }

    @Test
    void noArgCacheableServesAliceCartToBob() {
        CurrentUser.set("alice");
        Cart alice = buggy.myCart();
        CurrentUser.set("bob");
        Cart bob = buggy.myCart();

        System.out.printf("BUGGY  bob sees %s's cart: %s%n", bob.owner(), bob.items());
        assertThat(bob.owner()).as("the bug: Bob got Alice's cached cart").isEqualTo("alice");
        assertThat(bob).isSameAs(alice);
    }

    @Test
    void keyByUserGivesEachUserTheirOwnCart() {
        Cart alice = fixed.cartFor("alice");
        Cart bob = fixed.cartFor("bob");

        System.out.printf("FIXED  bob sees %s's cart: %s%n", bob.owner(), bob.items());
        assertThat(alice.owner()).isEqualTo("alice");
        assertThat(bob.owner()).as("the fix: the key includes the user").isEqualTo("bob");
    }
}
