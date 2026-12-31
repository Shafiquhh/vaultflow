package com.shafiq.digital_wallet.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.shafiq.digital_wallet.dto.AddFundsRequest;
import com.shafiq.digital_wallet.dto.TransactionResponse;
import com.shafiq.digital_wallet.dto.TransferRequest;
import com.shafiq.digital_wallet.dto.WalletResponse;
import com.shafiq.digital_wallet.service.WalletService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/wallets")
public class WalletController {

    private final WalletService walletService;

    public WalletController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping("/{id}/balance")
    public WalletResponse getBalance(@PathVariable Long id) {
        return walletService.getWalletResponse(id);
    }

    @PostMapping("/{id}/add-funds")
    public ResponseEntity<TransactionResponse> addFunds(
            @PathVariable Long id,
            @Valid @RequestBody AddFundsRequest request) {
        TransactionResponse response = walletService.addFunds(
                id,
                request.getAmount(),
                request.getDescription());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @PostMapping("/transfer")
    public ResponseEntity<TransactionResponse> transfer(
            @Valid @RequestBody TransferRequest request) {
        TransactionResponse response = walletService.transfer(
                request.getSenderWalletId(),
                request.getReceiverWalletId(),
                request.getAmount(),
                request.getDescription());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @GetMapping("/{id}/transactions")
    public List<TransactionResponse> getWalletTransactions(@PathVariable Long id) {
        return walletService.getWalletTransactions(id);
    }
}
