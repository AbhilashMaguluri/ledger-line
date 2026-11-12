package com.ledgerline.config;

import com.ledgerline.users.entity.User;
import com.ledgerline.users.enums.UserRole;
import com.ledgerline.users.enums.UserStatus;
import com.ledgerline.users.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapRunnerTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    private AdminBootstrapRunner runner;

    @BeforeEach
    void setUp() {
        runner = new AdminBootstrapRunner(userRepository, passwordEncoder);
        ReflectionTestUtils.setField(runner, "adminEmail", "admin@ledgerline.com");
        ReflectionTestUtils.setField(runner, "adminPassword", "securePassword123");
        ReflectionTestUtils.setField(runner, "adminName", "System Administrator");
    }

    @Test
    void run_whenAdminExists_doesNotCreateAdmin() {
        when(userRepository.existsByRole(UserRole.ROLE_ADMIN)).thenReturn(true);

        runner.run(new DefaultApplicationArguments(new String[0]));

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void run_whenNoAdminExists_createsAdminWithHashedPassword() {
        when(userRepository.existsByRole(UserRole.ROLE_ADMIN)).thenReturn(false);
        when(passwordEncoder.encode("securePassword123")).thenReturn("hashed_secret");

        runner.run(new DefaultApplicationArguments(new String[0]));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());

        User saved = captor.getValue();
        assertEquals("admin@ledgerline.com", saved.getEmail());
        assertEquals("hashed_secret", saved.getPasswordHash());
        assertEquals("System Administrator", saved.getFullName());
        assertEquals(UserRole.ROLE_ADMIN, saved.getRole());
        assertEquals(UserStatus.ACTIVE, saved.getStatus());
        assertNotNull(saved.getId());
    }

    @Test
    void run_whenPasswordEmpty_skipsCreation() {
        when(userRepository.existsByRole(UserRole.ROLE_ADMIN)).thenReturn(false);
        ReflectionTestUtils.setField(runner, "adminPassword", "");

        runner.run(new DefaultApplicationArguments(new String[0]));

        verify(userRepository, never()).save(any(User.class));
    }
}

