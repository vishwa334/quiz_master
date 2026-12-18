import React from "react";
import CollegeListView from "./CollegeListView";
import usePageMeta from "../../../lib/usePageMeta";

const CollegesPage = () => {
  usePageMeta("Colleges");
  return <CollegeListView title="Colleges" subtitle="Every college on the platform." showCreate />;
};
export default CollegesPage;
