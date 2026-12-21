package com.example.myapp.features.wallet;

import com.example.myapp.features.auth.User;
import com.example.myapp.features.auth.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
class WalletConcurrencyIntegrationTest {

    @Autowired
    private WalletService walletService;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void concurrentReserveSettleAndRefund_neverThrowsOptimisticLockFailure() throws Exception {
        User user = userRepository.save(User.builder()
                .email("conc_" + UUID.randomUUID().toString().substring(0, 8) + "@test.com")
                .password("hash")
                .fullName("Concurrent Tester")
                .role("USER")
                .build());

        Wallet w = walletService.getOrCreateWallet(user);
        w.setBalance(new BigDecimal("1000.00"));
        w.setReserved(BigDecimal.ZERO);
        walletRepository.save(w);

        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        // 4 threads reserve 50 + settle 50; 4 threads reserve 25 + refund 25 concurrently on Wallet row
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                String jobUuid = "job_conc_" + idx;
                if (idx % 2 == 0) {
                    BigDecimal amt = new BigDecimal("50.00");
                    walletService.reserveCredits(user, amt, jobUuid);
                    walletService.settleCredits(user, amt, jobUuid);
                } else {
                    BigDecimal amt = new BigDecimal("25.00");
                    walletService.reserveCredits(user, amt, jobUuid);
                    walletService.refundCredits(user, amt, jobUuid);
                }
                return null;
            }));
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();

        for (Future<?> f : futures) {
            f.get(15, TimeUnit.SECONDS);
        }
        pool.shutdown();

        Wallet updated = walletRepository.findByUserId(user.getId()).orElseThrow();
        // 4 settles * 50 = 200 spent; 0 left reserved -> balance = 800.00
        assertEquals(0, new BigDecimal("800.00").compareTo(updated.getBalance()));
        assertEquals(0, BigDecimal.ZERO.compareTo(updated.getReserved()));
        assertEquals(0, new BigDecimal("800.00").compareTo(updated.getAvailable()));
    }
}
