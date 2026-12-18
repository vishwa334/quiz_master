import React from "react";
import CollegeListView from "./CollegeListView";
import usePageMeta from "../../../lib/usePageMeta";

/** Applications = colleges whose status is APPLIED. */
const ApplicationsPage = () => {
  usePageMeta("Applications");
  return <CollegeListView title="College applications" subtitle="Colleges that applied and wait for your decision." fixedStatus="APPLIED" />;
};
export default ApplicationsPage;
