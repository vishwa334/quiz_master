import React, { useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import CopyButton from "../../components/ui/CopyButton";
import ConfirmModal from "../../components/ui/ConfirmModal";
import LoadingBlock from "../../components/ui/LoadingBlock";
import SlugField from "../../components/creator/SlugField";
import useCreatorProfile, { publicUrl } from "../../lib/creatorProfile";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDate } from "../../lib/format";
import creatorServices from "../../services/creatorServices";

/** Public link settings: change the link (once every 30 days; the old link keeps redirecting). */
const CreatorLinkPage = () => {
  usePageMeta("Public link");
  const { profile, loading, error, reload, setProfile } = useCreatorProfile();
  const [slug, setSlug] = useState("");
  const [state, setState] = useState("idle");
  const [problem, setProblem] = useState("");
  const [confirm, setConfirm] = useState(false);
  const [busy, setBusy] = useState(false);

  const wanted = slug.trim().toLowerCase();
  const canSubmit = profile && profile.canChangeSlug && wanted && wanted !== profile.slug && state === "available";

  const change = async () => {
    setBusy(true);
    setProblem("");
    try {
      const updated = await creatorServices.changeSlug(wanted);
      setProfile(updated);
      setSlug("");
      toast.success("Your public link was changed", { position: "top-center" });
    } catch (err) {
      const api = err.api || {};
      if (api.code === "SLUG_CHANGE_TOO_SOON") {
        const next = fmtDate(api.data && api.data.nextChangeAt);
        setProblem(`You changed your link recently. You can change it again on ${next}.`);
        reload();
      } else {
        setProblem((api.fields && api.fields.slug) || api.message || "Could not change the link.");
      }
    } finally {
      setBusy(false);
      setConfirm(false);
    }
  };

  return (
    <div className="mx-auto max-w-2xl">
      <PageHeader title="Public link" subtitle="The web address of your public page." />
      <LoadingBlock loading={loading} error={error} onRetry={reload}>
        {profile && (
          <Card>
            <h2 className="text-lg font-bold">Current link</h2>
            <p className="mt-qm-2 break-all rounded-qm bg-slate-100 px-qm-3 py-qm-2 text-sm">{publicUrl(profile.slug)}</p>
            <div className="mt-qm-2"><CopyButton value={publicUrl(profile.slug)} label="Copy link" /></div>
            <hr className="my-qm-6 border-qm-border" />
            <h2 className="text-lg font-bold">Change link</h2>
            <p className="mb-qm-3 text-sm text-qm-muted-text">You can change your link once every 30 days. Your old link keeps working and sends people to the new one.</p>
            {!profile.canChangeSlug ? (
              <p role="note" className="rounded-qm bg-amber-50 px-qm-4 py-qm-3 text-amber-900">
                You changed your link recently. You can change it again on <strong>{fmtDate(profile.slugNextChangeAt)}</strong>.
              </p>
            ) : (
              <form onSubmit={(e) => { e.preventDefault(); if (canSubmit) setConfirm(true); }} noValidate>
                <SlugField value={slug} onChange={setSlug} current={profile.slug} onState={setState} />
                {problem && <p role="alert" className="mb-qm-4 rounded-qm bg-red-50 px-qm-4 py-qm-3 font-semibold text-red-900">{problem}</p>}
                <Button type="submit" disabled={!canSubmit}>Change link</Button>
              </form>
            )}
            {!profile.canChangeSlug && problem && <p role="alert" className="mt-qm-3 font-semibold text-qm-danger">{problem}</p>}
          </Card>
        )}
      </LoadingBlock>
      <ConfirmModal
        open={confirm}
        title="Change your public link?"
        message={`Your page will move to ${publicUrl(wanted)}. You cannot change it again for 30 days.`}
        confirmLabel="Change link"
        loading={busy}
        onConfirm={change}
        onCancel={() => setConfirm(false)}
      />
    </div>
  );
};
export default CreatorLinkPage;
