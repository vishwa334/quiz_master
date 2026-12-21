import React from "react";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import StatusBadge from "../../components/ui/StatusBadge";
import CollectionView from "../../components/ui/CollectionView";
import ActionMenu from "../../components/ui/ActionMenu";
import resultServices from "../../services/resultServices";
import useCursorList from "../../lib/useCursorList";
import { downloadWithToast, pct } from "../../lib/resultRules";
import { fmtDate } from "../../lib/format";
import usePageMeta from "../../lib/usePageMeta";

/** My certificates (/my-certificates): cursor list, Grid | Table. A revoked certificate stays listed with its status and cannot be downloaded. */
const MyCertificatesPage = () => {
  usePageMeta("My certificates");
  const list = useCursorList(resultServices.myCertificates, {}, { limit: 20 });
  const columns = [
    { key: "quiz", header: "Quiz", render: (c) => <span className="font-semibold">{c.quizTitle}</span> },
    { key: "from", header: "Issued by", render: (c) => c.ownerName || "-" },
    { key: "score", header: "Percentage / grade", render: (c) => `${pct(c.percentage)}${c.grade ? ` / ${c.grade}` : ""}` },
    { key: "issued", header: "Issued", render: (c) => fmtDate(c.issuedAt) },
    { key: "code", header: "Verification code", render: (c) => <span className="font-mono">{c.verificationCode}</span> },
    { key: "status", header: "Status", render: (c) => <StatusBadge status={c.status} /> },
    {
      key: "actions", header: "Actions",
      render: (c) => (
        <ActionMenu
          label={`Actions for the certificate of ${c.quizTitle}`}
          actions={[
            ...(c.status === "ISSUED" ? [{ key: "pdf", label: "Download PDF", ariaLabel: `Download certificate of ${c.quizTitle}`, onClick: () => downloadWithToast(() => resultServices.certificatePdf(c.id), `certificate-${c.id}.pdf`, "Could not download the certificate.") }] : []),
            { key: "verify", label: "Verification page", onClick: () => window.open(`/verify/${encodeURIComponent(c.verificationCode)}`, "_blank", "noopener") },
          ]}
        />
      ),
    },
  ];
  return (
    <div>
      <PageHeader title="My certificates" subtitle="Certificates your teachers have issued to you." />
      <CollectionView
        storageKey="my-certificates"
        defaultView="grid"
        caption="My certificates"
        columns={columns}
        items={list.items}
        getKey={(c) => c.id}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No certificates yet"
        emptyText="When a teacher issues a certificate for a quiz you passed, it appears here."
        emptyAction={<Button to="/quizResults">See my results</Button>}
      />
    </div>
  );
};
export default MyCertificatesPage;
