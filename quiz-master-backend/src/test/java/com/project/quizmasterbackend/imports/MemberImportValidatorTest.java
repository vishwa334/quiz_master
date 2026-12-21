package com.project.quizmasterbackend.imports;

import com.project.quizmasterbackend.imports.CsvImportParser.RawRow;
import com.project.quizmasterbackend.imports.MemberImportValidator.ExistingUser;
import com.project.quizmasterbackend.imports.MemberImportValidator.Result;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;
import com.project.quizmasterbackend.models.ImportRowOutcome;
import com.project.quizmasterbackend.models.MembershipRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MemberImportValidatorTest {

    final Map<String, Department> depts = new HashMap<>();
    final Map<String, ExistingUser> usersByEmail = new HashMap<>();
    final Set<String> takenUsernames = new HashSet<>();
    final Set<String> takenRegNos = new HashSet<>();
    MemberImportValidator validator;
    int rowNo = 1;

    @BeforeEach
    void setUp() {
        dept(1, "Maths", DepartmentStatus.ACTIVE);
        dept(2, "Physics", DepartmentStatus.ACTIVE);
        dept(3, "Old Dept", DepartmentStatus.ARCHIVED);
        validator = new MemberImportValidator(new MemberImportValidator.Lookups() {
            public Department department(String n) { return depts.get(n); }
            public ExistingUser userByEmail(String e) { return usersByEmail.get(e); }
            public boolean usernameTaken(String u) { return takenUsernames.contains(u); }
            public boolean registrationNoTaken(String r) { return takenRegNos.contains(r); }
        });
    }

    void dept(long id, String name, DepartmentStatus status) {
        Department d = new Department();
        d.setId(id);
        d.setName(name);
        d.setStatus(status);
        depts.put(name.toLowerCase(), d);
    }

    RawRow row(String role, String first, String last, String email, String username, String departments, String reg, String phone) {
        Map<String, String> c = new LinkedHashMap<>();
        c.put("role", role);
        c.put("first_name", first);
        c.put("last_name", last);
        c.put("email", email);
        c.put("username", username);
        c.put("departments", departments);
        c.put("registration_no", reg);
        c.put("phone", phone);
        return new RawRow(++rowNo, c, false);
    }

    RawRow student(String email, String reg) {
        return row("STUDENT", "Ravi", "K", email, "", "Maths", reg, "");
    }

    Result validate(RawRow r) {
        return validator.validate(r);
    }

    @Test
    void validStudentAndTeacherRows() {
        Result s = validate(row("student", "Ravi", "K", "Ravi@X.edu", "", "maths", "R-1", "123"));
        assertThat(s.outcome()).isEqualTo(ImportRowOutcome.VALID);
        assertThat(s.data().role()).isEqualTo(MembershipRole.STUDENT);
        assertThat(s.data().email()).isEqualTo("Ravi@X.edu");
        assertThat(s.data().departments()).hasSize(1);
        assertThat(s.data().registrationNo()).isEqualTo("R-1");
        assertThat(s.generatedUsername()).isEqualTo("ravi");
        assertThat(s.data().existingUserId()).isNull();

        Result t = validate(row("TEACHER", "Asha", "", "asha@x.edu", "asha.r", "Maths; Physics ;maths", "ignored", ""));
        assertThat(t.outcome()).isEqualTo(ImportRowOutcome.VALID);
        assertThat(t.data().departments()).hasSize(2);
        assertThat(t.data().registrationNo()).isNull();
        assertThat(t.data().username()).isEqualTo("asha.r");
        assertThat(t.generatedUsername()).isNull();
    }

    @Test
    void roleErrors() {
        assertThat(validate(row("", "A", "", "a@x.edu", "", "Maths", "R", "")).errors()).containsKey("role");
        assertThat(validate(row("COLLEGE_ADMIN", "A", "", "b@x.edu", "", "Maths", "R", "")).errors().get("role")).contains("TEACHER or STUDENT");
    }

    @Test
    void nameEmailPhoneAndLengthErrors() {
        assertThat(validate(row("TEACHER", "", "", "a@x.edu", "", "Maths", "", "")).errors()).containsKey("first_name");
        assertThat(validate(row("TEACHER", "x".repeat(101), "", "b@x.edu", "", "Maths", "", "")).errors().get("first_name")).contains("100");
        assertThat(validate(row("TEACHER", "A", "y".repeat(101), "c@x.edu", "", "Maths", "", "")).errors()).containsKey("last_name");
        assertThat(validate(row("TEACHER", "A", "", "d@x.edu", "", "Maths", "", "1".repeat(21))).errors()).containsKey("phone");
        assertThat(validate(row("TEACHER", "A", "", "", "", "Maths", "", "")).errors().get("email")).contains("required");
        assertThat(validate(row("TEACHER", "A", "", "not-an-email", "", "Maths", "", "")).errors().get("email")).contains("not a valid");
        assertThat(validate(row("TEACHER", "A", "", "a b@x.edu", "", "Maths", "", "")).errors()).containsKey("email");
        assertThat(validate(row("TEACHER", "A", "", "a".repeat(250) + "@x.edu", "", "Maths", "", "")).errors().get("email")).contains("255");
    }

    @Test
    void usernameRules() {
        assertThat(validate(row("TEACHER", "A", "", "u1@x.edu", "ab", "Maths", "", "")).errors()).containsKey("username");
        assertThat(validate(row("TEACHER", "A", "", "u2@x.edu", "bad name!", "Maths", "", "")).errors()).containsKey("username");
        assertThat(validate(row("TEACHER", "A", "", "u3@x.edu", "x".repeat(101), "Maths", "", "")).errors()).containsKey("username");
        takenUsernames.add("taken");
        assertThat(validate(row("TEACHER", "A", "", "u4@x.edu", "taken", "Maths", "", "")).errors().get("username")).contains("already taken");
        assertThat(validate(row("TEACHER", "A", "", "u5@x.edu", "free.name", "Maths", "", "")).outcome()).isEqualTo(ImportRowOutcome.VALID);
        assertThat(validate(row("TEACHER", "A", "", "u6@x.edu", "FREE.name", "Maths", "", "")).errors().get("username")).contains("more than once");
    }

    @Test
    void departmentRules() {
        assertThat(validate(row("TEACHER", "A", "", "d1@x.edu", "", "", "", "")).errors().get("departments")).contains("required");
        assertThat(validate(row("TEACHER", "A", "", "d2@x.edu", "", " ; ;", "", "")).errors().get("departments")).contains("required");
        assertThat(validate(row("TEACHER", "A", "", "d3@x.edu", "", "Nowhere", "", "")).errors().get("departments")).contains("unknown department \"Nowhere\"");
        assertThat(validate(row("TEACHER", "A", "", "d4@x.edu", "", "Old Dept", "", "")).errors().get("departments")).contains("archived");
        assertThat(validate(row("STUDENT", "A", "", "d5@x.edu", "", "Maths;Physics", "R5", "")).errors().get("departments")).contains("exactly one");
        assertThat(validate(row("TEACHER", "A", "", "d6@x.edu", "", "Maths;Nowhere;Old Dept", "", "")).errors().get("departments"))
                .contains("Nowhere").contains("archived");
        assertThat(validate(row("STUDENT", "A", "", "d7@x.edu", "", "Maths;maths", "R7", "")).outcome()).isEqualTo(ImportRowOutcome.VALID);
    }

    @Test
    void registrationNumberRules() {
        assertThat(validate(student("r1@x.edu", "")).errors().get("registration_no")).contains("required for students");
        assertThat(validate(student("r2@x.edu", "R".repeat(51))).errors().get("registration_no")).contains("50");
        takenRegNos.add("used-1");
        assertThat(validate(student("r3@x.edu", "USED-1")).errors().get("registration_no")).contains("already used");
        assertThat(validate(student("r4@x.edu", "New-1")).outcome()).isEqualTo(ImportRowOutcome.VALID);
        assertThat(validate(student("r5@x.edu", "NEW-1")).errors().get("registration_no")).contains("more than once");
    }

    @Test
    void duplicateEmailInFileOnlyFlagsTheSecondValidRow() {
        assertThat(validate(student("dup@x.edu", "D1")).outcome()).isEqualTo(ImportRowOutcome.VALID);
        Result second = validate(student("DUP@x.edu", "D2"));
        assertThat(second.outcome()).isEqualTo(ImportRowOutcome.ERROR);
        assertThat(second.errors().get("email")).contains("more than once");
    }

    @Test
    void anInvalidRowDoesNotClaimItsValuesForLaterRows() {
        Result bad = validate(row("STUDENT", "A", "", "claim@x.edu", "", "Nowhere", "C1", ""));
        assertThat(bad.outcome()).isEqualTo(ImportRowOutcome.ERROR);
        assertThat(validate(student("claim@x.edu", "C1")).outcome()).isEqualTo(ImportRowOutcome.VALID);
    }

    @Test
    void existingUserGetsOnlyAMembership() {
        usersByEmail.put("old@x.edu", new ExistingUser(77, "oldname", false, Set.of(MembershipRole.STUDENT)));
        Result r = validate(row("TEACHER", "Old", "", "Old@x.edu", "ignored.name", "Maths", "", ""));
        assertThat(r.outcome()).isEqualTo(ImportRowOutcome.EXISTING_USER);
        assertThat(r.data().existingUserId()).isEqualTo(77L);
        assertThat(r.data().username()).isEqualTo("oldname");
        assertThat(r.generatedUsername()).isNull();
    }

    @Test
    void existingUserWithTheSameRoleInTheCollegeIsAnError() {
        usersByEmail.put("old@x.edu", new ExistingUser(77, "oldname", false, Set.of(MembershipRole.TEACHER)));
        Result r = validate(row("TEACHER", "Old", "", "old@x.edu", "", "Maths", "", ""));
        assertThat(r.outcome()).isEqualTo(ImportRowOutcome.ERROR);
        assertThat(r.errors().get("email")).contains("already has the TEACHER role");
    }

    @Test
    void platformAdminAccountIsAnError() {
        usersByEmail.put("root@x.edu", new ExistingUser(1, "root", true, Set.of()));
        Result r = validate(row("TEACHER", "Root", "", "root@x.edu", "", "Maths", "", ""));
        assertThat(r.outcome()).isEqualTo(ImportRowOutcome.ERROR);
        assertThat(r.errors().get("email")).contains("platform admin");
    }

    @Test
    void severalErrorsInOneRowAreAllReported() {
        Result r = validate(row("BOSS", "", "", "bad", "x", "Nowhere", "", ""));
        assertThat(r.errors()).containsKeys("role", "first_name", "email", "username", "departments");
        assertThat(r.data()).isNull();
    }

    @Test
    void extraCellsAreAnError() {
        RawRow r = row("TEACHER", "A", "", "x1@x.edu", "", "Maths", "", "");
        Result res = validate(new RawRow(r.rowNo(), r.cells(), true));
        assertThat(res.outcome()).isEqualTo(ImportRowOutcome.ERROR);
        assertThat(res.errors()).containsKey("row");
    }

    // ---------------------------------------------------------------- username generation

    @Test
    void generatedUsernamesAreUniqueInTheFileAndAgainstTheDatabase() {
        takenUsernames.add("sam");
        Set<String> seen = new HashSet<>();
        for (String email : new String[]{"sam@a.edu", "sam@b.edu", "SAM@c.edu", "sam@d.edu", "sam.x@e.edu"}) {
            Result r = validate(student(email, "G-" + email));
            assertThat(r.outcome()).isEqualTo(ImportRowOutcome.VALID);
            assertThat(seen.add(r.generatedUsername().toLowerCase())).as(r.generatedUsername()).isTrue();
        }
        assertThat(seen).containsExactlyInAnyOrder("sam2", "sam3", "sam4", "sam5", "sam.x");
    }

    @Test
    void generatedUsernameAvoidsAnExplicitOneClaimedEarlierInTheFile() {
        assertThat(validate(row("TEACHER", "A", "", "t1@x.edu", "kim", "Maths", "", "")).outcome()).isEqualTo(ImportRowOutcome.VALID);
        assertThat(validate(student("kim@x.edu", "K1")).generatedUsername()).isEqualTo("kim2");
    }

    @Test
    void usernameBaseIsCleanedAndAtLeastThreeCharacters() {
        assertThat(MemberImportValidator.usernameBase("John+Tag.Smith@x.edu")).isEqualTo("johntag.smith");
        assertThat(MemberImportValidator.usernameBase("al@x.edu")).isEqualTo("useral");
        assertThat(MemberImportValidator.usernameBase("++@x.edu")).isEqualTo("user");
        assertThat(MemberImportValidator.usernameBase("a".repeat(120) + "@x.edu")).hasSize(90);
    }
}
