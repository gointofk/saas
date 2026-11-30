package com.dailyactivity.identity;

import com.dailyactivity.identity.application.CustomerCodeGenerator;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CustomerCodeGeneratorTest {
    @Test
    void generatesThreeCharacterBase36Codes() {
        for (int i = 0; i < 1_000; i++) {
            assertThat(CustomerCodeGenerator.next()).matches("[0-9A-Z]{3}");
        }
    }
}
