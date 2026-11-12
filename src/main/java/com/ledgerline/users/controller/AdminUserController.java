package com.ledgerline.users.controller;

import com.ledgerline.accounts.entity.Account;
import com.ledgerline.accounts.repository.AccountRepository;
import com.ledgerline.auth.dto.AccountSummaryDto;
import com.ledgerline.auth.dto.UserSummaryDto;
import com.ledgerline.common.response.ApiResponse;
import com.ledgerline.users.entity.User;
import com.ledgerline.users.repository.UserRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin", description = "Endpoints for administrative oversight and operations")
@SecurityRequirement(name = "BearerAuth")
public class AdminUserController {

    private final UserRepository userRepository;
    private final AccountRepository accountRepository;

    public AdminUserController(UserRepository userRepository, AccountRepository accountRepository) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
    }

    @GetMapping("/users")
    @Operation(summary = "List all users", description = "Administrative query returning all registered users")
    public ResponseEntity<ApiResponse<List<UserSummaryDto>>> getAllUsers() {
        List<User> users = userRepository.findAll();
        List<UserSummaryDto> dtos = users.stream()
                .map(u -> new UserSummaryDto(u.getId(), u.getEmail(), u.getFullName(), u.getRole().name()))
                .toList();

        return ResponseEntity.ok(ApiResponse.success("Users retrieved successfully", dtos));
    }

    @GetMapping("/accounts")
    @Operation(summary = "List all accounts", description = "Administrative query returning all customer and system accounts")
    public ResponseEntity<ApiResponse<List<AccountSummaryDto>>> getAllAccounts() {
        List<Account> accounts = accountRepository.findAll();
        List<AccountSummaryDto> dtos = accounts.stream()
                .map(a -> new AccountSummaryDto(a.getId(), a.getAccountNumber(), a.getBalance(), a.getCurrency(), a.getStatus().name()))
                .toList();

        return ResponseEntity.ok(ApiResponse.success("Accounts retrieved successfully", dtos));
    }
}

