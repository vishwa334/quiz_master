package com.project.quizmasterbackend.imports;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CsvWriterTest {

    @Test
    void cellsStartingWithFormulaCharactersAreNeutralised() {
        assertThat(CsvWriter.cell("=1+1")).isEqualTo("'=1+1");
        assertThat(CsvWriter.cell("+cmd")).isEqualTo("'+cmd");
        assertThat(CsvWriter.cell("-5")).isEqualTo("'-5");
        assertThat(CsvWriter.cell("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(CsvWriter.cell("\tx")).isEqualTo("'\tx");
        assertThat(CsvWriter.cell("\rx")).startsWith("\"'\r");
    }

    @Test
    void ordinaryCellsAreUntouchedAndSpecialOnesQuoted() {
        assertThat(CsvWriter.cell("plain")).isEqualTo("plain");
        assertThat(CsvWriter.cell("a=b")).isEqualTo("a=b");
        assertThat(CsvWriter.cell(null)).isEmpty();
        assertThat(CsvWriter.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(CsvWriter.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(CsvWriter.cell("two\nlines")).isEqualTo("\"two\nlines\"");
    }

    @Test
    void rowsEndWithCrLfAndBomVariantStartsWithTheMark() {
        CsvWriter w = new CsvWriter().row(List.of("a", "=b"));
        assertThat(new String(w.bytes(), StandardCharsets.UTF_8)).isEqualTo("a,'=b\r\n");
        byte[] bom = w.bytesWithBom();
        assertThat(bom[0]).isEqualTo((byte) 0xEF);
        assertThat(bom[2]).isEqualTo((byte) 0xBF);
        assertThat(bom).hasSize(w.bytes().length + 3);
    }
}
