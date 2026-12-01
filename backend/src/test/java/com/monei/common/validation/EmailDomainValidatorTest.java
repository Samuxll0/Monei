package com.monei.common.validation;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.monei.common.error.ApiException;
import org.junit.jupiter.api.Test;

class EmailDomainValidatorTest {

    private final DisposableDomainChecker disposableChecker = new DisposableDomainChecker("");

    @Test
    void acceptsValidDomainWithMxRecords() {
        EmailDomainValidator validator = new EmailDomainValidator(
                disposableChecker,
                domain -> MxLookupResult.VALID);

        assertThatCode(() -> validator.validate("ana@mail.com")).doesNotThrowAnyException();
    }

    @Test
    void rejectsInvalidSyntax() {
        EmailDomainValidator validator = new EmailDomainValidator(
                disposableChecker,
                domain -> MxLookupResult.VALID);

        assertThatThrownBy(() -> validator.validate("correo-sin-arroba"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo("EMAIL_DOMAIN_INVALID");
    }

    @Test
    void rejectsDisposableDomainAndSubdomain() {
        EmailDomainValidator validator = new EmailDomainValidator(
                disposableChecker,
                domain -> MxLookupResult.VALID);

        assertThatThrownBy(() -> validator.validate("prueba@mailinator.com"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo("EMAIL_DOMAIN_INVALID");

        assertThatThrownBy(() -> validator.validate("prueba@sub.yopmail.com"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo("EMAIL_DOMAIN_INVALID");
    }

    @Test
    void rejectsDomainWithoutMxRecords() {
        EmailDomainValidator validator = new EmailDomainValidator(
                disposableChecker,
                domain -> MxLookupResult.NO_MX);

        assertThatThrownBy(() -> validator.validate("ana@sinmx.invalid"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getCode())
                .isEqualTo("EMAIL_DOMAIN_INVALID");
    }

    @Test
    void acceptsDomainWhenDnsLookupTimesOut() {
        EmailDomainValidator validator = new EmailDomainValidator(
                disposableChecker,
                domain -> MxLookupResult.TIMEOUT_OR_ERROR);

        assertThatCode(() -> validator.validate("ana@slowdns.example")).doesNotThrowAnyException();
    }
}
