package com.shafiq.digital_wallet.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.shafiq.digital_wallet.dto.TransactionResponse;
import com.shafiq.digital_wallet.dto.UserResponse;
import com.shafiq.digital_wallet.dto.WalletResponse;
import com.shafiq.digital_wallet.entity.User;
import com.shafiq.digital_wallet.entity.Wallet;
import com.shafiq.digital_wallet.entity.WalletTransaction;
import com.shafiq.digital_wallet.exception.InsufficientBalanceException;
import com.shafiq.digital_wallet.exception.InvalidTransactionException;
import com.shafiq.digital_wallet.exception.ResourceNotFoundException;
import com.shafiq.digital_wallet.repository.UserRepository;
import com.shafiq.digital_wallet.repository.WalletRepository;
import com.shafiq.digital_wallet.repository.WalletTransactionRepository;

@Service
public class WalletService {

    public static final String TYPE_ADD_FUNDS = "ADD_FUNDS";
    public static final String TYPE_TRANSFER = "TRANSFER";

    private static final Logger log = LoggerFactory.getLogger(WalletService.class);

    private final UserRepository userRepository;
    private final WalletRepository walletRepository;
    private final WalletTransactionRepository transactionRepository;

    public WalletService(
            UserRepository userRepository,
            WalletRepository walletRepository,
            WalletTransactionRepository transactionRepository) {
        this.userRepository = userRepository;
        this.walletRepository = walletRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getAllUsers() {
        return userRepository.findAllWithWallet().stream()
                .map(this::toUserResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public WalletResponse getWalletResponse(Long walletId) {
        Wallet wallet = getWalletOrThrow(walletId);
        return toWalletResponse(wallet);
    }

    @Transactional(readOnly = true)
    public BigDecimal getBalance(Long walletId) {
        return getWalletOrThrow(walletId).getBalance();
    }

    @Transactional
    public TransactionResponse addFunds(Long walletId, BigDecimal amount) {
        return addFunds(walletId, amount, null);
    }

    @Transactional
    public TransactionResponse addFunds(Long walletId, BigDecimal amount, String description) {
        requireWalletId(walletId, "Wallet ID is required");
        BigDecimal normalizedAmount = validateAndNormalizeAmount(amount);

        Wallet wallet = lockWalletOrThrow(walletId);
        BigDecimal newBalance = wallet.getBalance().add(normalizedAmount);
        wallet.setBalance(newBalance);
        walletRepository.save(wallet);

        WalletTransaction transaction = new WalletTransaction();
        transaction.setAmount(normalizedAmount);
        transaction.setType(TYPE_ADD_FUNDS);
        transaction.setReceiverWallet(wallet);
        transaction.setDescription(sanitizeDescription(description, "Simulated demo funds added"));

        WalletTransaction saved = transactionRepository.save(transaction);
        log.info("Added {} to wallet {} (new balance: {})", normalizedAmount, walletId, newBalance);
        return toTransactionResponse(saved);
    }

    @Transactional
    public TransactionResponse transfer(Long senderWalletId, Long receiverWalletId, BigDecimal amount) {
        return transfer(senderWalletId, receiverWalletId, amount, null);
    }

    @Transactional
    public TransactionResponse transfer(
            Long senderWalletId,
            Long receiverWalletId,
            BigDecimal amount,
            String description) {

        requireWalletId(senderWalletId, "Sender wallet ID is required");
        requireWalletId(receiverWalletId, "Receiver wallet ID is required");
        BigDecimal normalizedAmount = validateAndNormalizeAmount(amount);

        if (senderWalletId.equals(receiverWalletId)) {
            throw new InvalidTransactionException("Cannot transfer money to the same wallet");
        }

        // Lock both wallets in consistent ascending ID order to prevent deadlocks
        Long firstId = Math.min(senderWalletId, receiverWalletId);
        Long secondId = Math.max(senderWalletId, receiverWalletId);

        Wallet firstLocked = lockWalletOrThrow(firstId);
        Wallet secondLocked = lockWalletOrThrow(secondId);

        Wallet sender = senderWalletId.equals(firstId) ? firstLocked : secondLocked;
        Wallet receiver = receiverWalletId.equals(firstId) ? firstLocked : secondLocked;

        if (sender.getBalance().compareTo(normalizedAmount) < 0) {
            throw new InsufficientBalanceException(
                    String.format("Insufficient balance. Available: %s, Required: %s",
                            sender.getBalance().toPlainString(),
                            normalizedAmount.toPlainString()));
        }

        BigDecimal updatedSenderBalance = sender.getBalance().subtract(normalizedAmount);
        BigDecimal updatedReceiverBalance = receiver.getBalance().add(normalizedAmount);

        if (updatedSenderBalance.compareTo(BigDecimal.ZERO) < 0) {
            throw new InsufficientBalanceException("Wallet balance cannot become negative");
        }

        sender.setBalance(updatedSenderBalance);
        receiver.setBalance(updatedReceiverBalance);

        walletRepository.save(sender);
        walletRepository.save(receiver);

        WalletTransaction transaction = new WalletTransaction();
        transaction.setAmount(normalizedAmount);
        transaction.setType(TYPE_TRANSFER);
        transaction.setSenderWallet(sender);
        transaction.setReceiverWallet(receiver);
        transaction.setDescription(sanitizeDescription(
                description,
                String.format("Transfer from %s to %s",
                        sender.getUser().getName(),
                        receiver.getUser().getName())));

        WalletTransaction saved = transactionRepository.save(transaction);
        log.info("Transferred {} from wallet {} to wallet {} (tx id: {})",
                normalizedAmount, senderWalletId, receiverWalletId, saved.getId());
        return toTransactionResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> getWalletTransactions(Long walletId) {
        requireWalletId(walletId, "Wallet ID is required");
        if (!walletRepository.existsById(walletId)) {
            throw new ResourceNotFoundException("Wallet not found: " + walletId);
        }
        return transactionRepository.findByWalletIdOrderByCreatedAtDesc(walletId).stream()
                .map(this::toTransactionResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TransactionResponse> getAllTransactions() {
        return transactionRepository.findAllOrderByCreatedAtDesc().stream()
                .map(this::toTransactionResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public TransactionResponse getTransactionById(Long transactionId) {
        if (transactionId == null) {
            throw new InvalidTransactionException("Transaction ID is required");
        }
        WalletTransaction transaction = transactionRepository.findById(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found: " + transactionId));
        return toTransactionResponse(transaction);
    }

    private Wallet getWalletOrThrow(Long walletId) {
        requireWalletId(walletId, "Wallet ID is required");
        return walletRepository.findById(walletId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found: " + walletId));
    }

    private Wallet lockWalletOrThrow(Long walletId) {
        return walletRepository.findByIdForUpdate(walletId)
                .orElseThrow(() -> new ResourceNotFoundException("Wallet not found: " + walletId));
    }

    private void requireWalletId(Long walletId, String message) {
        if (walletId == null) {
            throw new InvalidTransactionException(message);
        }
    }

    private BigDecimal validateAndNormalizeAmount(BigDecimal amount) {
        if (amount == null) {
            throw new InvalidTransactionException("Amount is required");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new InvalidTransactionException("Amount must be greater than zero");
        }
        BigDecimal stripped = amount.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new InvalidTransactionException("Amount can have at most 2 decimal places");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private String sanitizeDescription(String description, String defaultText) {
        if (description == null || description.isBlank()) {
            return defaultText;
        }
        String trimmed = description.trim();
        return trimmed.length() > 255 ? trimmed.substring(0, 255) : trimmed;
    }

    private UserResponse toUserResponse(User user) {
        Wallet wallet = user.getWallet();
        return new UserResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                wallet != null ? wallet.getId() : null,
                wallet != null ? wallet.getBalance() : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
    }

    private WalletResponse toWalletResponse(Wallet wallet) {
        User user = wallet.getUser();
        return new WalletResponse(
                wallet.getId(),
                user.getId(),
                user.getName(),
                user.getEmail(),
                wallet.getBalance(),
                wallet.getUpdatedAt());
    }

    private TransactionResponse toTransactionResponse(WalletTransaction tx) {
        Wallet sender = tx.getSenderWallet();
        Wallet receiver = tx.getReceiverWallet();
        return new TransactionResponse(
                tx.getId(),
                tx.getType(),
                tx.getAmount(),
                sender != null ? sender.getId() : null,
                sender != null && sender.getUser() != null ? sender.getUser().getName() : "Simulated Deposit",
                receiver.getId(),
                receiver.getUser() != null ? receiver.getUser().getName() : "Unknown",
                tx.getDescription(),
                tx.getCreatedAt());
    }
}
