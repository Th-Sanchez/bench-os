package com.benchos.api.shared.validation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BrazilianIdentifiersTest {

    @Test
    void validatesCpfCorrectly() {
        assertThat(BrazilianIdentifiers.isValidCpf("52998224725")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCpf("529.982.247-25")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCpf("11144477735")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCpfOrCnpj("529.982.247-25")).isTrue();

        // Repeated digits & invalid check digits
        assertThat(BrazilianIdentifiers.isValidCpf("11111111111")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCpf("00000000000")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCpf("52998224726")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCpf("12345678900")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCpf("12345")).isFalse();
    }

    @Test
    void validatesCnpjCorrectly() {
        assertThat(BrazilianIdentifiers.isValidCnpj("11222333000181")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCnpj("11.222.333/0001-81")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCnpj("11444777000161")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCpfOrCnpj("11.444.777/0001-61")).isTrue();

        // RFB 2026 alphanumeric CNPJ (official example: 12.ABC.345/01DE-35)
        assertThat(BrazilianIdentifiers.isValidCnpj("12.ABC.345/01DE-35")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCnpj("12abc34501de35")).isTrue();
        assertThat(BrazilianIdentifiers.isValidCpfOrCnpj("12.ABC.345/01DE-35")).isTrue();
        assertThat(BrazilianIdentifiers.normalizeDocument("12.abc.345/01de-35")).isEqualTo("12ABC34501DE35");

        // Invalid alphanumeric CNPJ (wrong check digit or letter in check digits)
        assertThat(BrazilianIdentifiers.isValidCnpj("12.ABC.345/01DE-36")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCnpj("12.ABC.345/01DE-3A")).isFalse();

        // Repeated digits & invalid check digits
        assertThat(BrazilianIdentifiers.isValidCnpj("00000000000000")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCnpj("11111111111111")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCnpj("12345678000199")).isFalse();
        assertThat(BrazilianIdentifiers.isValidCnpj("11222333000180")).isFalse();
    }

    @Test
    void validatesBrazilianPhonesCorrectly() {
        // Valid mobile (11 digits) & landline (10 digits)
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("11999998888")).isTrue();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("(11) 98765-4321")).isTrue();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("+55 (21) 98765-4321")).isTrue();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("(11) 3333-4444")).isTrue();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("4132221111")).isTrue();

        // Invalid DDD
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("00999998888")).isFalse();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("10999998888")).isFalse();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("20999998888")).isFalse();

        // Invalid mobile prefix (11 digits must start with 9[1-9])
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("11899998888")).isFalse();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("11909998888")).isFalse();

        // Invalid landline prefix (10 digits must start with 2..5)
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("1112345678")).isFalse();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("1198765432")).isFalse();

        // Repeated local digits & wrong length
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("11999999999")).isFalse();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("1133333333")).isFalse();
        assertThat(BrazilianIdentifiers.isValidBrazilianPhone("1198765")).isFalse();
    }
}
