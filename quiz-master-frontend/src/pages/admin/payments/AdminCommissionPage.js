import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../../components/ui/PageHeader";
import Card from "../../../components/ui/Card";
import Button from "../../../components/ui/Button";
import FormField from "../../../components/ui/FormField";
import CollectionView from "../../../components/ui/CollectionView";
import ActionMenu from "../../../components/ui/ActionMenu";
import ConfirmModal from "../../../components/ui/ConfirmModal";
import paymentServices from "../../../services/paymentServices";
import useCursorList from "../../../lib/useCursorList";
import usePageMeta from "../../../lib/usePageMeta";
import { paymentMessage } from "../../../lib/payments";
import { fmtDate } from "../../../lib/format";

const validRate = (text) => {
  const s = String(text).trim();
  if (!/^\d{1,3}(\.\d{1,2})?$/.test(s)) return null;
  const n = Number(s);
  return n >= 0 && n <= 100 ? s : null;
};

/** Platform admin: the default platform commission and per-creator overrides. A change only affects later sales. */
const AdminCommissionPage = () => {
  usePageMeta("Commission");
  const [rate, setRate] = useState("");
  const [saved, setSaved] = useState(null);
  const [rateError, setRateError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [userId, setUserId] = useState("");
  const [override, setOverride] = useState("");
  const [overrideError, setOverrideError] = useState(null);
  const [removing, setRemoving] = useState(null);
  const list = useCursorList(paymentServices.commissionOverrides, {});

  useEffect(() => {
    paymentServices.commissionDefault().then((c) => { setSaved(c); setRate(String(c.ratePercent)); }).catch((e) => setRateError(paymentMessage(e.api, "Could not load the default rate.")));
  }, []);

  const saveDefault = async (e) => {
    e.preventDefault();
    const ok = validRate(rate);
    if (!ok) return setRateError("Enter a percentage from 0 to 100 (up to 2 decimals).");
    setSaving(true);
    setRateError(null);
    try {
      const c = await paymentServices.setCommissionDefault(Number(ok));
      setSaved(c);
      setRate(String(c.ratePercent));
      toast.success("Default commission saved. It applies to new sales.", { position: "top-center" });
    } catch (err) {
      setRateError((err.api && err.api.fields && err.api.fields.ratePercent) || paymentMessage(err.api));
    } finally {
      setSaving(false);
    }
  };

  const saveOverride = async (e) => {
    e.preventDefault();
    const ok = validRate(override);
    if (!/^\d+$/.test(userId.trim())) return setOverrideError("Enter the creator's user ID (a number).");
    if (!ok) return setOverrideError("Enter a percentage from 0 to 100 (up to 2 decimals).");
    setSaving(true);
    setOverrideError(null);
    try {
      await paymentServices.setCommissionOverride(userId.trim(), Number(ok));
      toast.success("Creator rate saved.", { position: "top-center" });
      setUserId("");
      setOverride("");
      list.reload();
    } catch (err) {
      setOverrideError((err.api && err.api.fields && err.api.fields.ratePercent) || paymentMessage(err.api));
    } finally {
      setSaving(false);
    }
  };

  const remove = async () => {
    setSaving(true);
    try {
      await paymentServices.removeCommissionOverride(removing.sellerUserId);
      toast.success("Override removed. The default rate applies again.", { position: "top-center" });
      setRemoving(null);
      list.reload();
    } catch (err) {
      toast.error(paymentMessage(err.api), { position: "top-center" });
    } finally {
      setSaving(false);
    }
  };

  const columns = [
    { key: "creator", header: "Creator", render: (c) => <span className="font-semibold">{c.sellerName || `User ${c.sellerUserId}`}</span> },
    { key: "userId", header: "User ID", render: (c) => c.sellerUserId },
    { key: "rate", header: "Commission", render: (c) => `${c.ratePercent}%` },
    { key: "updated", header: "Updated", render: (c) => fmtDate(c.updatedAt) },
    { key: "actions", header: "Actions", render: (c) => <ActionMenu label={`Actions for ${c.sellerName || c.sellerUserId}`} actions={[{ key: "remove", label: "Remove override", danger: true, onClick: () => setRemoving(c) }]} /> },
  ];

  return (
    <div>
      <PageHeader title="Commission" subtitle="The share the platform keeps from each paid quiz sale. A change applies to later sales only." />
      <div className="grid gap-qm-4 lg:grid-cols-2">
        <Card as="section" aria-labelledby="qm-default-rate">
          <h2 id="qm-default-rate" className="text-lg font-bold">Default rate</h2>
          <form onSubmit={saveDefault} className="mt-qm-3" noValidate>
            <FormField label="Default commission (%)" inputMode="decimal" value={rate} onChange={(e) => setRate(e.target.value)} error={rateError} hint={saved ? `Current: ${saved.ratePercent}%` : undefined} />
            <Button type="submit" loading={saving}>Save default</Button>
          </form>
        </Card>
        <Card as="section" aria-labelledby="qm-add-override">
          <h2 id="qm-add-override" className="text-lg font-bold">Set a creator rate</h2>
          <form onSubmit={saveOverride} className="mt-qm-3" noValidate>
            <FormField label="Creator user ID" inputMode="numeric" value={userId} onChange={(e) => setUserId(e.target.value)} />
            <FormField label="Commission for this creator (%)" inputMode="decimal" value={override} onChange={(e) => setOverride(e.target.value)} error={overrideError} />
            <Button type="submit" loading={saving}>Save creator rate</Button>
          </form>
        </Card>
      </div>
      <h2 className="mb-qm-3 mt-qm-6 text-lg font-bold">Creator overrides</h2>
      <CollectionView storageKey="admin-commission" caption="Creator commission overrides" columns={columns} items={list.items} getKey={(c) => c.sellerUserId} loading={list.loading} error={list.error} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No overrides" emptyText="Every creator pays the default rate." />
      <ConfirmModal open={!!removing} title="Remove this override?" message="This creator pays the default rate on later sales." confirmLabel="Remove" danger loading={saving} onConfirm={remove} onCancel={() => setRemoving(null)} />
    </div>
  );
};
export default AdminCommissionPage;
