// Department rules per role (PHASE3_SPEC): student exactly one, teacher at least one, college admin none.
export const ROLE_OPTIONS = [
  { value: "STUDENT", label: "Student" },
  { value: "TEACHER", label: "Teacher" },
  { value: "COLLEGE_ADMIN", label: "College admin" },
];

export const departmentRule = (role) => (role === "STUDENT" ? "ONE" : role === "TEACHER" ? "ONE_OR_MORE" : "NONE");

export const departmentRuleText = (role) =>
  role === "STUDENT" ? "A student belongs to exactly one department." : role === "TEACHER" ? "A teacher belongs to one or more departments." : "A college admin has no departments.";

/** Returns an error message, or null when the department choice is valid for the role. */
export const validateDepartments = (role, ids) => {
  const n = (ids || []).length;
  if (role === "STUDENT" && n !== 1) return "Choose exactly one department for a student.";
  if (role === "TEACHER" && n < 1) return "Choose at least one department for a teacher.";
  if (role === "COLLEGE_ADMIN" && n !== 0) return "A college admin has no departments.";
  return null;
};
