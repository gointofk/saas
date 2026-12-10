package com.dailyactivity.auth;

import com.dailyactivity.auth.infrastructure.PasswordHasher;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PasswordHasherPolicyTest {
    @Test
    void rejectsPasswordsOutsideTheSixToThirtyTwoCharacterRange() {
        assertThatThrownBy(() -> PasswordHasher.hash("12345"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Password must be 6–32 characters.");
        assertThatThrownBy(() -> PasswordHasher.hash("x".repeat(33)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Password must be 6–32 characters.");
    }

    @Test
    void acceptsPasswordsAtTheSixAndThirtyTwoCharacterBoundaries() {
        assertThat(PasswordHasher.hash("123456")).startsWith("$argon2id$");
        assertThat(PasswordHasher.hash("x".repeat(32))).startsWith("$argon2id$");
    }
}
