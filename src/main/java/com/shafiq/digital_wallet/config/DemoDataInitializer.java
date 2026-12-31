package com.shafiq.digital_wallet.config;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.shafiq.digital_wallet.entity.User;
import com.shafiq.digital_wallet.entity.Wallet;
import com.shafiq.digital_wallet.entity.WalletTransaction;
import com.shafiq.digital_wallet.repository.UserRepository;
import com.shafiq.digital_wallet.repository.WalletRepository;
import com.shafiq.digital_wallet.repository.WalletTransactionRepository;
import com.shafiq.digital_wallet.service.WalletService;

@Component
@ConditionalOnProperty(name = "app.seed.demo-data", havingValue = "true", matchIfMissing = true)
public class DemoDataInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private record DemoUserSpec(String name, String email, BigDecimal initialBalance) {
    }

    private static final List<DemoUserSpec> DEMO_USERS = List.of(
            new DemoUserSpec("Alice", "alice@demo.wallet", new BigDecimal("10000.00")),
            new DemoUserSpec("Bob", "bob@demo.wallet", new BigDecimal("5000.00")),
            new DemoUserSpec("Charlie", "charlie@demo.wallet", new BigDecimal("2500.00"))
    );

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;

    public DemoDataInitializer(
            UserRepository userRepository,
            WalletRepository walletRepository,
            WalletTransactionRepository transactionRepository) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        for (DemoUserSpec spec : DEMO_USERS) {
            seedUserAndWallet(spec);
        }
    }

    private void seedUserAndWallet(DemoUserSpec spec) {
        User user = userRepository.findByEmail(spec.email()).orElseGet(() -> {
            User created = new User(spec.name(), spec.email());
            User saved = userRepository.save(created);
            log.info("Seeded demo user: {} ({})", saved.getName(), saved.getEmail());
            return saved;
        });

        // Only create wallet & opening deposit if this user does not already have one.
        // Never overwrite or reset an existing wallet balance.
        if (walletRepository.findByUserId(user.getId()).isEmpty()) {
            BigDecimal initialBalance = spec.initialBalance().setScale(2, RoundingMode.HALF_UP);
            Wallet wallet = walletRepository.save(new Wallet(user, initialBalance));

            WalletTransaction openingTx = new WalletTransaction();
            openingTx.setAmount(initialBalance);
            openingTx.setType(WalletService.TYPE_ADD_FUNDS);
            openingTx.setReceiverWallet(wallet);
            openingTx.setDescription("Initial simulated demo balance");
            transactionRepository.save(openingTx);

            log.info("Seeded demo wallet for {} with simulated balance {}",
                    user.getName(), initialBalance.toPlainString());
        }
    }
}
