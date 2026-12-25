package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TaxInvoiceTest {

    @ParameterizedTest
    @CsvSource({
        "1101700230708,true",
        "1101700230705,false",
        "110170023070,false",
        "11017002307080,false",
        "110170023070x,false",
        "๑๑๐๑๗๐๐๒๓๐๗๐๘,false",
        ",false"
    })
    void theLastDigitOfATaxIdChecksTheOthers(String text, boolean valid) {
        assertThat(TaxInvoice.isTaxId(text)).isEqualTo(valid);
    }
}
