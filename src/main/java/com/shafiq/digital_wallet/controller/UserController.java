package com.shafiq.digital_wallet.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.shafiq.digital_wallet.dto.UserResponse;
import com.shafiq.digital_wallet.service.WalletService;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final WalletService walletService;

    public UserController(WalletService walletService) {
        this.walletService = walletService;
    }

    @GetMapping
    public List<UserResponse> getAllUsers() {
        return walletService.getAllUsers();
    }
}
