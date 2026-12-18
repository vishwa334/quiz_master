package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.imports.CsvImportParser.RawRow;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CsvImportParserTest {

    private static final String HEADER = "role,first_name,last_name,email,username,departments,registration_no,phone\n";

    private static byte[] utf8(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static String fileMessage(Runnable r) {
        try {
            r.run();
        } catch (FieldValidationException e) {
            return e.getFields().get("file");
        }
        throw new AssertionError("expected a 400 on field file");
    }

    @Test
    void parsesAWellFormedFile() {
        List<RawRow> rows = CsvImportParser.parse(utf8(HEADER + "TEACHER,Asha,Rao,asha@x.edu,,Maths;Physics,,123\nSTUDENT,Ravi,K,ravi@x.edu,rk,CS,R-1,\n"));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).rowNo()).isEqualTo(2);
        assertThat(rows.get(0).get("departments")).isEqualTo("Maths;Physics");
        assertThat(rows.get(0).get("phone")).isEqualTo("123");
        assertThat(rows.get(1).rowNo()).isEqualTo(3);
        assertThat(rows.get(1).get("username")).isEqualTo("rk");
        assertThat(rows.get(1).get("phone")).isEmpty();
    }

    @Test
    void byteOrderMarkIsIgnored() {
        byte[] body = utf8(HEADER + "STUDENT,Ravi,K,ravi@x.edu,,CS,R-1,\n");
        byte[] withBom = new byte[body.length + 3];
        withBom[0] = (byte) 0xEF;
        withBom[1] = (byte) 0xBB;
        withBom[2] = (byte) 0xBF;
        System.arraycopy(body, 0, withBom, 3, body.length);
        List<RawRow> rows = CsvImportParser.parse(withBom);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("role")).isEqualTo("STUDENT");
    }

    @Test
    void quotedCellsKeepCommasQuotesAndLineBreaks() {
        List<RawRow> rows = CsvImportParser.parse(utf8(HEADER
                + "STUDENT,\"Ravi, Jr\",\"O\"\"Brien\",r@x.edu,,\"CS;\nMaths\",R-1,\n"));
        assertThat(rows.get(0).get("first_name")).isEqualTo("Ravi, Jr");
        assertThat(rows.get(0).get("last_name")).isEqualTo("O\"Brien");
        assertThat(rows.get(0).get("departments")).isEqualTo("CS;\nMaths");
    }

    @Test
    void headerAliasesAndCaseAndOrderAreFree() {
        List<RawRow> rows = CsvImportParser.parse(utf8(
                "E-Mail, FirstName ,ROLE,Department,Reg No,Surname,Mobile\nr@x.edu,Ravi,student,CS,R-9,Kumar,555\n"));
        RawRow r = rows.get(0);
        assertThat(r.get("email")).isEqualTo("r@x.edu");
        assertThat(r.get("first_name")).isEqualTo("Ravi");
        assertThat(r.get("role")).isEqualTo("student");
        assertThat(r.get("departments")).isEqualTo("CS");
        assertThat(r.get("registration_no")).isEqualTo("R-9");
        assertThat(r.get("last_name")).isEqualTo("Kumar");
        assertThat(r.get("phone")).isEqualTo("555");
        assertThat(r.get("username")).isEmpty();
    }

    @Test
    void unknownColumnsAreIgnoredSoErrorsCsvCanBeUploadedAgain() {
        List<RawRow> rows = CsvImportParser.parse(utf8(HEADER.trim() + ",errors\nSTUDENT,A,B,a@x.edu,,CS,R1,,\"email: bad\"\n"));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).extraCells()).isFalse();
    }

    @Test
    void missingRequiredColumnIsNamed() {
        String msg = fileMessage(() -> CsvImportParser.parse(utf8("role,first_name,departments\nSTUDENT,A,CS\n")));
        assertThat(msg).contains("email").doesNotContain("first_name");
    }

    @Test
    void duplicateHeaderIsRejected() {
        assertThat(fileMessage(() -> CsvImportParser.parse(utf8("role,first_name,email,e-mail,departments\nSTUDENT,A,a@x.edu,b@x.edu,CS\n"))))
                .contains("more than once");
    }

    @Test
    void thousandRowsAreAcceptedAndThousandAndOneRejected() {
        StringBuilder ok = new StringBuilder(HEADER);
        for (int i = 0; i < 1000; i++) ok.append("STUDENT,A,B,s").append(i).append("@x.edu,,CS,R").append(i).append(",\n");
        assertThat(CsvImportParser.parse(utf8(ok.toString()))).hasSize(1000);
        ok.append("STUDENT,A,B,s1000@x.edu,,CS,R1000,\n");
        assertThat(fileMessage(() -> CsvImportParser.parse(utf8(ok.toString())))).contains("1000");
    }

    @Test
    void fileOverOneMegabyteIsRejected() {
        byte[] big = new byte[CsvImportParser.MAX_BYTES + 1];
        java.util.Arrays.fill(big, (byte) 'a');
        assertThat(fileMessage(() -> CsvImportParser.parse(big))).contains("1 MB");
    }

    @Test
    void emptyHeaderOnlyAndNonUtf8FilesAreRejected() {
        assertThat(fileMessage(() -> CsvImportParser.parse(new byte[0]))).contains("empty");
        assertThat(fileMessage(() -> CsvImportParser.parse(utf8(HEADER)))).contains("no data rows");
        assertThat(fileMessage(() -> CsvImportParser.parse(new byte[]{'a', ',', (byte) 0xFF, (byte) 0xFE, '\n', 'b'}))).contains("UTF-8");
    }

    @Test
    void unterminatedQuoteIsRejected() {
        assertThat(fileMessage(() -> CsvImportParser.parse(utf8(HEADER + "STUDENT,\"A,B,a@x.edu,,CS,R1,\n"))))
                .contains("not a valid CSV");
    }

    @Test
    void blankLinesAndEmptyCellRowsAreSkippedButRowNumbersFollowTheSpreadsheet() {
        List<RawRow> rows = CsvImportParser.parse(utf8(HEADER + "\n,,,,,,,\nSTUDENT,A,B,a@x.edu,,CS,R1,\n"));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).rowNo()).isEqualTo(3);
    }

    @Test
    void extraCellsBeyondTheHeaderAreFlagged() {
        List<RawRow> rows = CsvImportParser.parse(utf8(HEADER + "STUDENT,A,B,a@x.edu,,CS,R1,,surprise\n"));
        assertThat(rows.get(0).extraCells()).isTrue();
    }

    @Test
    void cellsThatLookLikeFormulasAreJustText() {
        List<RawRow> rows = CsvImportParser.parse(utf8(HEADER + "STUDENT,=cmd|' /C calc'!A0,@B,a@x.edu,,CS,+R1,\n"));
        assertThat(rows.get(0).get("first_name")).startsWith("=");
        assertThat(rows.get(0).get("last_name")).isEqualTo("@B");
    }

    @Test
    void parserRejectsNullAsEmpty() {
        assertThatThrownBy(() -> CsvImportParser.parse(null)).isInstanceOf(FieldValidationException.class);
    }
}
