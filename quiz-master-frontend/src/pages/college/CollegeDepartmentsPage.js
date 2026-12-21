import React from "react";
import DepartmentsView from "../../components/org/DepartmentsView";
import usePageMeta from "../../lib/usePageMeta";

const CollegeDepartmentsPage = () => {
  usePageMeta("Departments");
  return <DepartmentsView mode="admin" />;
};
export default CollegeDepartmentsPage;
