package com.shafiq.digital_wallet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import com.shafiq.digital_wallet.config.DemoDataInitializer;
import com.shafiq.digital_wallet.dto.TransactionResponse;
import com.shafiq.digital_wallet.entity.User;
import com.shafiq.digital_wallet.entity.Wallet;
import com.shafiq.digital_wallet.entity.WalletTransaction;
import com.shafiq.digital_wallet.exception.InsufficientBalanceException;
import com.shafiq.digital_wallet.repository.UserRepository;
import com.shafiq.digital_wallet.repository.WalletRepository;
import com.shafiq.digital_wallet.repository.WalletTransactionRepository;
import com.shafiq.digital_wallet.service.WalletService;

@SpringBootTest
@AutoConfigureMockMvc
class WalletIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private WalletService walletService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private WalletRepository walletRepository;

    @Autowired
    private WalletTransactionRepository transactionRepository;

    @Autowired
    private DemoDataInitializer demoDataInitializer;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private final List<Long> createdWalletIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();

    private Wallet createTestWallet(String label, String balance) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(new User(label + "-" + suffix, label.toLowerCase() + "-" + suffix + "@test.wallet"));
        Wallet wallet = walletRepository.save(new Wallet(user, new BigDecimal(balance)));
        createdUserIds.add(user.getId());
        createdWalletIds.add(wallet.getId());
        return wallet;
    }

    @AfterEach
    void cleanup() {
        List<Long> walletIds = new ArrayList<>(createdWalletIds);
        List<Long> userIds = new ArrayList<>(createdUserIds);
        createdWalletIds.clear();
        createdUserIds.clear();

        if (walletIds.isEmpty() && userIds.isEmpty()) {
            return;
        }

        transactionTemplate.executeWithoutResult(status -> {
            if (!walletIds.isEmpty()) {
                List<WalletTransaction> toDelete = transactionRepository.findAll().stream()
                        .filter(tx -> (tx.getSenderWallet() != null && walletIds.contains(tx.getSenderWallet().getId()))
                                || walletIds.contains(tx.getReceiverWallet().getId()))
                        .toList();
                transactionRepository.deleteAllInBatch(toDelete);
                walletRepository.deleteAllByIdInBatch(walletIds);
            }
            if (!userIds.isEmpty()) {
                userRepository.deleteAllByIdInBatch(userIds);
            }
        });
    }

    @Test
    void healthAndDemoUsersEndpointsWorkAndSeedingIsIdempotent() throws Exception {
        long userCountBefore = userRepository.count();
        long walletCountBefore = walletRepository.count();

        // Re-run demo initializer — must not duplicate or reset balances
        demoDataInitializer.run(new DefaultApplicationArguments());

        assertThat(userRepository.count()).isEqualTo(userCountBefore);
        assertThat(walletRepository.count()).isEqualTo(walletCountBefore);

        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));

        mockMvc.perform(get("/api/users"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].walletId").isNumber())
                .andExpect(jsonPath("$[0].balance").isNumber());
    }

    @Test
    void addFundsAndTransferAndHistoryWorkEndToEnd() throws Exception {
        Wallet sender = createTestWallet("Sender", "1000.00");
        Wallet receiver = createTestWallet("Receiver", "200.00");

        // Check balance endpoint
        mockMvc.perform(get("/api/wallets/{id}/balance", sender.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.balance").value(1000.00));

        // Add funds
        mockMvc.perform(post("/api/wallets/{id}/add-funds", sender.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 500.00, \"description\": \"Test deposit\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("ADD_FUNDS"))
                .andExpect(jsonPath("$.amount").value(500.00));

        // Transfer
        mockMvc.perform(post("/api/wallets/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"senderWalletId\": %d, \"receiverWalletId\": %d, \"amount\": 350.50, \"description\": \"Test transfer\"}",
                                sender.getId(), receiver.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.amount").value(350.50));

        assertThat(walletService.getBalance(sender.getId())).isEqualByComparingTo("1149.50");
        assertThat(walletService.getBalance(receiver.getId())).isEqualByComparingTo("550.50");

        // Wallet transaction history
        mockMvc.perform(get("/api/wallets/{id}/transactions", sender.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // Single transaction lookup
        List<TransactionResponse> history = walletService.getWalletTransactions(sender.getId());
        Long latestTxId = history.get(0).id();

        mockMvc.perform(get("/api/transactions/{id}", latestTxId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(latestTxId))
                .andExpect(jsonPath("$.amount").value(350.50));
    }

    @Test
    void validationErrorsAndEdgeCasesReturnProperHttpStatuses() throws Exception {
        Wallet wallet = createTestWallet("Edge", "100.00");

        // Negative amount
        mockMvc.perform(post("/api/wallets/{id}/add-funds", wallet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": -10}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Zero amount
        mockMvc.perform(post("/api/wallets/{id}/add-funds", wallet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\": 0}"))
                .andExpect(status().isBadRequest());

        // Null amount
        mockMvc.perform(post("/api/wallets/{id}/add-funds", wallet.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        // Same wallet transfer
        mockMvc.perform(post("/api/wallets/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"senderWalletId\": %d, \"receiverWalletId\": %d, \"amount\": 10}",
                                wallet.getId(), wallet.getId())))
                .andExpect(status().isBadRequest());

        // Nonexistent wallet
        mockMvc.perform(get("/api/wallets/{id}/balance", 99999999L))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // Insufficient balance
        Wallet other = createTestWallet("Other", "0.00");
        mockMvc.perform(post("/api/wallets/transfer")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(String.format(
                                "{\"senderWalletId\": %d, \"receiverWalletId\": %d, \"amount\": 500}",
                                wallet.getId(), other.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        assertThat(walletService.getBalance(wallet.getId())).isEqualByComparingTo("100.00");
        assertThat(walletService.getBalance(other.getId())).isEqualByComparingTo("0.00");
    }

    @Test
    void transactionRollsBackEntirelyOnFailure() {
        Wallet sender = createTestWallet("RollbackA", "500.00");
        Wallet receiver = createTestWallet("RollbackB", "100.00");

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            walletService.transfer(sender.getId(), receiver.getId(), new BigDecimal("200.00"));
            throw new RuntimeException("Simulated failure after transfer");
        })).isInstanceOf(RuntimeException.class);

        assertThat(walletService.getBalance(sender.getId())).isEqualByComparingTo("500.00");
        assertThat(walletService.getBalance(receiver.getId())).isEqualByComparingTo("100.00");
        assertThat(walletService.getWalletTransactions(sender.getId())).isEmpty();
    }

    @Test
    void concurrentTransfersCannotOverdrawWallet() throws Exception {
        Wallet sender = createTestWallet("ConcSender", "1000.00");
        Wallet receiver = createTestWallet("ConcReceiver", "0.00");

        int threads = 10;
        BigDecimal transferAmount = new BigDecimal("150.00");

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger insufficient = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    walletService.transfer(sender.getId(), receiver.getId(), transferAmount);
                    succeeded.incrementAndGet();
                } catch (InsufficientBalanceException ex) {
                    insufficient.incrementAndGet();
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        for (Future<?> future : futures) {
            future.get(15, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        // 1000 / 150 = 6 successful transfers (900.00), 4 rejected, 100.00 left
        assertThat(succeeded.get()).isEqualTo(6);
        assertThat(insufficient.get()).isEqualTo(4);
        assertThat(walletService.getBalance(sender.getId())).isEqualByComparingTo("100.00");
        assertThat(walletService.getBalance(receiver.getId())).isEqualByComparingTo("900.00");
        assertThat(walletService.getWalletTransactions(sender.getId())).hasSize(6);
    }

    @Test
    void oppositeDirectionConcurrentTransfersDoNotDeadlockAndConserveMoney() throws Exception {
        Wallet walletA = createTestWallet("DeadlockA", "1000.00");
        Wallet walletB = createTestWallet("DeadlockB", "1000.00");

        int pairs = 6;
        int totalThreads = pairs * 2;
        BigDecimal amount = new BigDecimal("25.00");

        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();

        for (int i = 0; i < pairs; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                walletService.transfer(walletA.getId(), walletB.getId(), amount);
                return null;
            }));
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                walletService.transfer(walletB.getId(), walletA.getId(), amount);
                return null;
            }));
        }

        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        for (Future<?> future : futures) {
            future.get(20, TimeUnit.SECONDS);
        }
        pool.shutdownNow();

        BigDecimal finalA = walletService.getBalance(walletA.getId());
        BigDecimal finalB = walletService.getBalance(walletB.getId());
        assertThat(finalA).isEqualByComparingTo("1000.00");
        assertThat(finalB).isEqualByComparingTo("1000.00");
        assertThat(finalA.add(finalB)).isEqualByComparingTo("2000.00");
    }
}
