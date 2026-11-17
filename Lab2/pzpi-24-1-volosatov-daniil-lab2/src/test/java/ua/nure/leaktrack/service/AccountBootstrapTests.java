package ua.nure.leaktrack.service;

import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import ua.nure.leaktrack.persistence.entity.User;
import ua.nure.leaktrack.persistence.entity.UserRole;
import ua.nure.leaktrack.persistence.repository.UserRepository;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class AccountBootstrapTests {
    private static final String PASSWORD = "Synthetic-only-password";
    private UserRepository users;
    private JdbcTemplate jdbc;
    private PasswordEncoder passwords;
    private ValidatorFactory validation;
    private AccountService accounts;

    @BeforeEach
    void fixture() {
        users = mock(UserRepository.class);
        jdbc = mock(JdbcTemplate.class);
        passwords = mock(PasswordEncoder.class);
        validation = Validation.buildDefaultValidatorFactory();
        when(passwords.encode(anyString())).thenReturn("synthetic-encoded-hash");
        accounts = new AccountService(users, null, null, null, null, passwords, null, jdbc, validation.getValidator());
        clearInvocations(passwords);
    }

    @AfterEach
    void closeValidation() { validation.close(); }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"invalid-address", " ", "invalid address@example.invalid"})
    void invalidEmailNamesItsConfigurationVariableWithoutCreatingAccount(String email) {
        assertThatThrownBy(() -> accounts.bootstrap(email, PASSWORD))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LEAKTRACK_BOOTSTRAP_ADMIN_EMAIL")
                .hasMessageNotContaining(PASSWORD);
        verify(users, never()).saveAndFlush(any(User.class));
        verifyNoInteractions(passwords);
    }

    @ParameterizedTest
    @MethodSource("invalidPasswords")
    void invalidPasswordNamesItsConfigurationVariableWithoutCreatingAccount(String password) {
        assertThatThrownBy(() -> accounts.bootstrap("synthetic@example.invalid", password))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LEAKTRACK_BOOTSTRAP_ADMIN_PASSWORD");
        verify(users, never()).saveAndFlush(any(User.class));
        verifyNoInteractions(passwords);
    }

    @Test
    void bothMissingCredentialsAreReportedTogether() {
        assertThatThrownBy(() -> accounts.bootstrap("", ""))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LEAKTRACK_BOOTSTRAP_ADMIN_EMAIL")
                .hasMessageContaining("LEAKTRACK_BOOTSTRAP_ADMIN_PASSWORD");
        verify(users, never()).saveAndFlush(any(User.class));
    }

    @Test
    void configurationErrorsNeverIncludeRejectedCredentialValues() {
        String email = "rejected-private-address";
        String password = "rejected";
        assertThatThrownBy(() -> accounts.bootstrap(email, password))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(email)
                .hasMessageNotContaining(password)
                .hasNoCause();
    }

    @Test
    void validCredentialsNormalizeEmailAndStoreOnlyEncodedPassword() {
        when(users.findByUserEmail("synthetic@example.invalid")).thenReturn(Optional.empty());
        when(users.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        accounts.bootstrap("  Synthetic@Example.Invalid  ", PASSWORD);

        var captured = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(captured.capture());
        User user = captured.getValue();
        assertThat(user.getUserEmail()).isEqualTo("synthetic@example.invalid");
        assertThat(user.getUserRole()).isEqualTo(UserRole.ADMINISTRATOR);
        assertThat(user.getUserStatus()).isEqualTo("ACTIVE");
        assertThat(user.getUserPasswordHash()).isEqualTo("synthetic-encoded-hash").isNotEqualTo(PASSWORD);
        verify(passwords).encode(PASSWORD);
    }

    @Test
    @SuppressWarnings("unchecked")
    void existingAdministratorIsNotOverwrittenOrBlockedByUnusedCredentials() {
        when(users.exists(any(Specification.class))).thenReturn(true);

        assertThatCode(() -> accounts.bootstrap(null, null)).doesNotThrowAnyException();

        verify(users, never()).saveAndFlush(any(User.class));
        verify(users, never()).findByUserEmail(anyString());
        verifyNoInteractions(passwords);
    }

    private static Stream<String> invalidPasswords() {
        return Stream.of(null, "", "short", " ".repeat(12), "x".repeat(73), "я".repeat(37));
    }
}