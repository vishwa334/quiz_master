import React from "react";
import { useParams } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import ImportReview from "../../components/imports/ImportReview";
import usePageMeta from "../../lib/usePageMeta";

const ImportDetailPage = () => {
  usePageMeta("Import");
  const { id } = useParams();
  return (
    <div>
      <PageHeader title={`Import #${id}`} actions={<Button variant="ghost" to="/college/imports">All imports</Button>} />
      <ImportReview key={id} importId={id} />
    </div>
  );
};
export default ImportDetailPage;
