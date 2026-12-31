package com.shafiq.digital_wallet.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.shafiq.digital_wallet.entity.WalletTransaction;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Long> {

    @Query("""
        SELECT t FROM WalletTransaction t
        LEFT JOIN FETCH t.senderWallet sw
        LEFT JOIN FETCH sw.user
        JOIN FETCH t.receiverWallet rw
        JOIN FETCH rw.user
        WHERE sw.id = :walletId OR rw.id = :walletId
        ORDER BY t.createdAt DESC, t.id DESC
        """)
    List<WalletTransaction> findByWalletIdOrderByCreatedAtDesc(@Param("walletId") Long walletId);

    @Query("""
        SELECT t FROM WalletTransaction t
        LEFT JOIN FETCH t.senderWallet sw
        LEFT JOIN FETCH sw.user
        JOIN FETCH t.receiverWallet rw
        JOIN FETCH rw.user
        ORDER BY t.createdAt DESC, t.id DESC
        """)
    List<WalletTransaction> findAllOrderByCreatedAtDesc();
}
