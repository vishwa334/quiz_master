import React from "react";
import MembersView from "../../components/org/MembersView";
import usePageMeta from "../../lib/usePageMeta";

const CollegeMembersPage = () => {
  usePageMeta("Members");
  return <MembersView mode="admin" />;
};
export default CollegeMembersPage;
