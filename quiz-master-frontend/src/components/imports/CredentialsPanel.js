import React, { useState } from "react";
import Button from "../ui/Button";
import orgServices from "../../services/orgServices";
import { saveBlob } from "../../lib/download";
import { fmtDateTime } from "../../lib/format";

const GONE = {
  CREDENTIALS_ALREADY_DOWNLOADED: ["DOWNLOADED", "The credentials file was already downloaded. It can be downloaded only once."],
  CREDENTIALS_EXPIRED: ["EXPIRED", "The credentials file has expired and is no longer available."],
};

/**
 * One-time credentials download. States: NONE (no new accounts) | AVAILABLE | DOWNLOADED | EXPIRED.
 * The file is never kept in the page; the Blob is saved and dropped.
 */
const CredentialsPanel = ({ view, onChange }) => {
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState(null);
  const state = view.credentialsState;
  if (state === "NONE" || !state) return null;

  const download = async () => {
    setBusy(true);
    setMessage(null);
    try {
      const blob = await orgServices.downloadImportCredentials(view.id);
      saveBlob(blob, `import-${view.id}-credentials.csv`);
      onChange({ ...view, credentialsState: "DOWNLOADED", credentialsAvailable: false });
    } catch (e) {
      const gone = e.api && GONE[e.api.code];
      if (gone) {
        setMessage(gone[1]);
        onChange({ ...view, credentialsState: gone[0], credentialsAvailable: false });
      } else {
        setMessage((e.api && e.api.message) || "Could not download the credentials. Try again.");
      }
    } finally {
      setBusy(false);
    }
  };

  if (state === "AVAILABLE") {
    return (
      <section aria-label="Temporary passwords" className="mb-qm-6 rounded-qm border-2 border-amber-500 bg-amber-50 p-qm-4">
        <h3 className="text-base font-bold text-amber-900">Download now - available once</h3>
        <p className="mt-1 text-amber-900">
          The new accounts have temporary passwords. They are shown in this file only, and the file can be downloaded one time.
          It expires {fmtDateTime(view.credentialsExpiresAt)}. Keep it safe and share each password only with its owner.
        </p>
        <div className="mt-qm-3">
          <Button onClick={download} loading={busy}>Download credentials (CSV)</Button>
        </div>
        {message && <p role="alert" className="mt-qm-3 font-semibold text-qm-danger">{message}</p>}
      </section>
    );
  }
  return (
    <section aria-label="Temporary passwords" className="mb-qm-6 rounded-qm border border-qm-border bg-qm-surface p-qm-4">
      <h3 className="text-base font-bold">{state === "DOWNLOADED" ? "Credentials downloaded" : "Credentials expired"}</h3>
      <p className="mt-1 text-qm-muted-text">
        {state === "DOWNLOADED" ? "The credentials file was downloaded and cannot be downloaded again." : "The credentials file expired and is no longer available."}
      </p>
      <div className="mt-qm-3"><Button disabled>{state === "DOWNLOADED" ? "Downloaded" : "Expired"}</Button></div>
      {message && <p role="alert" className="mt-qm-3 font-semibold text-qm-danger">{message}</p>}
    </section>
  );
};
export default CredentialsPanel;
