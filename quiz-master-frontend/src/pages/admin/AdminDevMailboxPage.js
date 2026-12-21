import React, { useEffect, useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import Button from "../../components/ui/Button";
import Modal from "../../components/ui/Modal";
import LoadingBlock from "../../components/ui/LoadingBlock";
import adminServices from "../../services/adminServices";
import useCursorList from "../../lib/useCursorList";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDateTime } from "../../lib/format";

/** The message viewer. The HTML body is untrusted: it only ever renders in a fully sandboxed iframe. */
export const MessageViewer = ({ messageId, onClose }) => {
  const [msg, setMsg] = useState(null);
  const [error, setError] = useState(null);
  const [tab, setTab] = useState("html");

  useEffect(() => {
    if (!messageId) return undefined;
    let live = true;
    setMsg(null);
    setError(null);
    setTab("html");
    adminServices.getDevMailboxMessage(messageId).then((m) => live && setMsg(m)).catch((e) => live && setError((e.api && e.api.message) || "Could not load the message."));
    return () => { live = false; };
  }, [messageId]);

  return (
    <Modal open={!!messageId} title={msg ? msg.subject : "Message"} onClose={onClose} wide footer={<Button variant="ghost" onClick={onClose}>Close</Button>}>
      <LoadingBlock loading={!msg && !error} error={error}>
        {msg && (
          <div>
            <p className="text-sm text-qm-muted-text">To {msg.toAddress} - from {msg.fromAddress} - {fmtDateTime(msg.createdAt)}</p>
            <div role="tablist" aria-label="Message format" className="mt-qm-3 flex gap-qm-2">
              {[["html", "HTML"], ["text", "Text"]].map(([k, label]) => (
                <button key={k} type="button" role="tab" aria-selected={tab === k} onClick={() => setTab(k)}
                  className={`rounded-qm px-3 py-1 text-sm font-semibold ${tab === k ? "bg-qm-primary text-white" : "bg-slate-100 text-qm-text"}`}>{label}</button>
              ))}
            </div>
            <div role="tabpanel" className="mt-qm-3">
              {tab === "html" ? (
                <iframe title="Email preview" sandbox="" srcDoc={msg.bodyHtml || ""} className="h-[28rem] w-full rounded-qm border border-qm-border bg-white" />
              ) : (
                <pre className="max-h-[28rem] overflow-auto whitespace-pre-wrap rounded-qm border border-qm-border bg-slate-50 p-qm-3 text-sm">{msg.bodyText || "(no text version)"}</pre>
              )}
            </div>
          </div>
        )}
      </LoadingBlock>
    </Modal>
  );
};

/** Emails written by the DEV provider instead of being sent. For development and demos only. */
const AdminDevMailboxPage = () => {
  usePageMeta("Dev mailbox");
  const list = useCursorList(adminServices.listDevMailbox, {});
  const [openId, setOpenId] = useState(null);
  const columns = [
    { key: "to", header: "To", render: (m) => m.toAddress },
    { key: "subject", header: "Subject", render: (m) => m.subject },
    { key: "at", header: "Received", render: (m) => fmtDateTime(m.createdAt) },
    { key: "actions", header: "Message", render: (m) => <Button size="sm" variant="secondary" aria-label={`Open message to ${m.toAddress}: ${m.subject}`} onClick={() => setOpenId(m.id)}>View</Button> },
  ];
  return (
    <div>
      <PageHeader title="Dev mailbox" subtitle="Emails that were stored here instead of being sent. Used when the DEV provider is active." />
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey="dev-mailbox" caption="Dev mailbox" columns={columns} items={list.items} getKey={(m) => m.id} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="The dev mailbox is empty" emptyText="Emails appear here when the DEV provider is active." />
      <MessageViewer messageId={openId} onClose={() => setOpenId(null)} />
    </div>
  );
};
export default AdminDevMailboxPage;
