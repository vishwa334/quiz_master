import React from "react";
import MembersView from "../../components/org/MembersView";
import usePageMeta from "../../lib/usePageMeta";

/** Teacher: students in the teacher's own departments (read-only). */
const TeacherStudentsPage = () => {
  usePageMeta("My students");
  return <MembersView mode="teacher" />;
};
export default TeacherStudentsPage;
