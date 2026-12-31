package com.shafiq.digital_wallet.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.shafiq.digital_wallet.dto.TransactionResponse;
import com.shafiq.digital_wallet.entity.User;
import com.shafiq.digital_wallet.entity.Wallet;
import com.shafiq.digital_wallet.entity.WalletTransaction;
import com.shafiq.digital_wallet.exception.InsufficientBalanceException;
import com.shafiq.digital_wallet.exception.InvalidTransactionException;
import com.shafiq.digital_wallet.exception.ResourceNotFoundException;
import com.shafiq.digital_wallet.repository.UserRepository;
import com.shafiq.digital_wallet.repository.WalletRepository;
import com.shafiq.digital_wallet.repository.WalletTransactionRepository;

@ExtendWith(MockitoExtension.class)
class WalletServiceUnitTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private WalletRepository walletRepository;

    @Mock
    private WalletTransactionRepository transactionRepository;

    private WalletService walletService;

    private Wallet aliceWallet;
    private Wallet bobWallet;

    @BeforeEach
    void setUp() {
        walletService = new WalletService(userRepository, walletRepository, transactionRepository);

        User alice = new User("Alice", "alice@example.com");
        alice.setId(1L);
        aliceWallet = new Wallet(alice, new BigDecimal("1000.00"));
        aliceWallet.setId(10L);

        User bob = new User("Bob", "bob@example.com");
        bob.setId(2L);
        bobWallet = new Wallet(bob, new BigDecimal("500.00"));
        bobWallet.setId(20L);
    }

    @Test
    void addFundsRejectsNullZeroNegativeAndExcessDecimals() {
        assertThatThrownBy(() -> walletService.addFunds(10L, null))
                .isInstanceOf(InvalidTransactionException.class)
                .hasMessageContaining("required");

        assertThatThrownBy(() -> walletService.addFunds(10L, BigDecimal.ZERO))
                .isInstanceOf(InvalidTransactionException.class)
                .hasMessageContaining("greater than zero");

        assertThatThrownBy(() -> walletService.addFunds(10L, new BigDecimal("-50.00")))
                .isInstanceOf(InvalidTransactionException.class)
                .hasMessageContaining("greater than zero");

        assertThatThrownBy(() -> walletService.addFunds(10L, new BigDecimal("10.123")))
                .isInstanceOf(InvalidTransactionException.class)
                .hasMessageContaining("2 decimal places");

        verify(walletRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void transferRejectsSameWallet() {
        assertThatThrownBy(() -> walletService.transfer(10L, 10L, new BigDecimal("100.00")))
                .isInstanceOf(InvalidTransactionException.class)
                .hasMessageContaining("same wallet");

        verify(walletRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void transferRejectsInsufficientBalance() {
        when(walletRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(aliceWallet));
        when(walletRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(bobWallet));

        assertThatThrownBy(() -> walletService.transfer(10L, 20L, new BigDecimal("1500.00")))
                .isInstanceOf(InsufficientBalanceException.class)
                .hasMessageContaining("Insufficient balance");

        assertThat(aliceWallet.getBalance()).isEqualByComparingTo("1000.00");
        assertThat(bobWallet.getBalance()).isEqualByComparingTo("500.00");
        verify(transactionRepository, never()).save(any());
    }

    @Test
    void transferLocksWalletsInAscendingIdOrderToPreventDeadlocks() {
        when(walletRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(aliceWallet));
        when(walletRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(bobWallet));
        when(transactionRepository.save(any(WalletTransaction.class))).thenAnswer(inv -> inv.getArgument(0));

        // Transfer from higher ID (20) to lower ID (10)
        TransactionResponse result = walletService.transfer(20L, 10L, new BigDecimal("200.00"));

        InOrder order = inOrder(walletRepository);
        order.verify(walletRepository).findByIdForUpdate(10L);
        order.verify(walletRepository).findByIdForUpdate(20L);

        assertThat(bobWallet.getBalance()).isEqualByComparingTo("300.00");
        assertThat(aliceWallet.getBalance()).isEqualByComparingTo("1200.00");
        assertThat(result.type()).isEqualTo("TRANSFER");
        assertThat(result.amount()).isEqualByComparingTo("200.00");
    }

    @Test
    void transferThrowsNotFoundWhenReceiverMissing() {
        when(walletRepository.findByIdForUpdate(10L)).thenReturn(Optional.of(aliceWallet));
        when(walletRepository.findByIdForUpdate(999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> walletService.transfer(10L, 999L, new BigDecimal("50.00")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("999");

        verify(transactionRepository, never()).save(any());
    }
}
