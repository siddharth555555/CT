package com.ct.common;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PhoneNumbersTest {

    @ParameterizedTest
    @ValueSource(strings = {"9876543210", "09876543210", "919876543210", "+91 98765-43210"})
    void normalisesCommonFormats(String input) {
        assertThat(PhoneNumbers.normalize(input)).isEqualTo("+919876543210");
    }

    @Test
    void rejectsInvalidNumbers() {
        assertThatThrownBy(() -> PhoneNumbers.normalize("12345")).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> PhoneNumbers.normalize("5876543210")).isInstanceOf(ApiException.class);
    }
}
