import React from "react";
import DepartmentsView from "../../components/org/DepartmentsView";
import usePageMeta from "../../lib/usePageMeta";

const TeacherDepartmentsPage = () => {
  usePageMeta("My departments");
  return <DepartmentsView mode="teacher" />;
};
export default TeacherDepartmentsPage;
