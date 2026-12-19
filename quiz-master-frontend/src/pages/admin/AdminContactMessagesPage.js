import React, { useCallback, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import FormField from "../../components/ui/FormField";
import FilterBar from "../../components/ui/FilterBar";
import Badge from "../../components/ui/Badge";
import ActionMenu from "../../components/ui/ActionMenu";
import Modal from "../../components/ui/Modal";
import Button from "../../components/ui/Button";
import adminServices from "../../services/adminServices";
import useCursorList from "../../lib/useCursorList";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDateTime } from "../../lib/format";

const STATUS = { NEW: { label: "New", tone: "warning" }, READ: { label: "Read", tone: "success" }, ARCHIVED: { label: "Archived", tone: "neutral" } };
// State machine (mirrors the server): NEW -> READ | ARCHIVED, READ -> NEW | ARCHIVED, ARCHIVED -> READ.
const NEXT = { NEW: ["READ", "ARCHIVED"], READ: ["NEW", "ARCHIVED"], ARCHIVED: ["READ"] };
const MOVE_LABEL = { READ: "Mark as read", NEW: "Mark as new", ARCHIVED: "Archive" };

/** Platform admin: messages from the public contact form. */
const AdminContactMessagesPage = () => {
  usePageMeta("Contact messages");
  const [status, setStatus] = useState("");
  const [open, setOpen] = useState(null);
  const closeOpen = useCallback(() => setOpen(null), []);
  const list = useCursorList(adminServices.listContactMessages, { status });

  const move = async (m, next) => {
    try {
      const row = await adminServices.setContactMessageStatus(m.id, next);
      if (status && status !== row.status) list.reload();
      else list.replace(row, (x) => x.id);
      setOpen((o) => (o && o.id === row.id ? row : o));
    } catch (e) {
      toast.error((e.api && e.api.message) || "Could not change the status.", { position: "top-center" });
    }
  };

  const view = (m) => {
    setOpen(m);
    if (m.status === "NEW") move(m, "READ");
  };

  const columns = [
    { key: "subject", header: "Subject", render: (m) => <button type="button" className="text-left font-semibold text-qm-primary underline" onClick={() => view(m)}>{m.subject}</button> },
    { key: "from", header: "From", render: (m) => `${m.name} <${m.email}>` },
    { key: "status", header: "Status", render: (m) => <Badge tone={STATUS[m.status].tone}>{STATUS[m.status].label}</Badge> },
    { key: "when", header: "Received", render: (m) => fmtDateTime(m.createdAt) },
    {
      key: "actions", header: "Actions",
      render: (m) => <ActionMenu label={`Actions for ${m.subject}`} actions={[
        { key: "open", label: "Open", onClick: () => view(m) },
        ...(NEXT[m.status] || []).map((n) => ({ key: n, label: MOVE_LABEL[n], onClick: () => move(m, n) })),
      ]} />,
    },
  ];

  return (
    <div>
      <PageHeader title="Contact messages" subtitle="Messages sent from the public Contact page, newest first." />
      <FilterBar label="Filter messages">
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All messages</option>
          {Object.entries(STATUS).map(([k, v]) => <option key={k} value={k}>{v.label}</option>)}
        </FormField>
      </FilterBar>
      <CollectionView storageKey="admin-contact-messages" caption="Contact messages" columns={columns} items={list.items} getKey={(m) => m.id} loading={list.loading} error={list.error} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No messages" emptyText="Messages from the Contact page appear here." />
      <Modal
        open={!!open}
        title={open ? open.subject : ""}
        onClose={closeOpen}
        labelledBy="qm-contact-title"
        footer={open && (
          <>
            {(NEXT[open.status] || []).map((n) => <Button key={n} variant="secondary" onClick={() => move(open, n)}>{MOVE_LABEL[n]}</Button>)}
            <Button onClick={closeOpen}>Close</Button>
          </>
        )}
      >
        {open && (
          <div>
            <p className="text-sm text-qm-muted-text">From {open.name} ({open.email}) on {fmtDateTime(open.createdAt)}</p>
            <p className="mt-qm-3 whitespace-pre-wrap break-words">{open.message}</p>
          </div>
        )}
      </Modal>
    </div>
  );
};
export default AdminContactMessagesPage;
