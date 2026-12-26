package com.apirat.shop.catalog.presentation.csv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.apirat.shop.catalog.domain.exception.InvalidProductException;
import com.apirat.shop.catalog.presentation.csv.CsvText.Row;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;

class CsvTextTest {

    @Test
    void readsQuotesCommasAndLineBreaksInsideAValue() {
        assertThat(CsvText.parse("a,b\r\n\"x, \"\"y\"\"\nz\",\r\n,\r\n\nlast,1"))
                .containsExactly(
                        new Row(1, List.of("a", "b")),
                        new Row(2, List.of("x, \"y\"\nz", "")),
                        new Row(6, List.of("last", "1")));
    }

    @Test
    void readsWhatItWrote() {
        List<String> values = List.of("plain", "", "a,b", "say \"hi\"", "two\nlines", "เสื้อ");
        String text = CsvText.format(values);
        assertThat(CsvText.parse(text)).containsExactly(new Row(1, values));
        assertThat(CsvText.decode((CsvText.BYTE_ORDER_MARK + text).getBytes(StandardCharsets.UTF_8)))
                .isEqualTo(text);
    }

    @Test
    void refusesWhatItCannotRead() {
        byte[] thaiOfWindows = "เสื้อ".getBytes(Charset.forName("x-windows-874"));
        assertThatThrownBy(() -> CsvText.decode(thaiOfWindows)).isInstanceOf(InvalidProductException.class);
        assertThatThrownBy(() -> CsvText.parse("a,\"b")).isInstanceOf(InvalidProductException.class);
    }
}
