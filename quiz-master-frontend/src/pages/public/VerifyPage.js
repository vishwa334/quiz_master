import React, { useEffect, useState } from "react";
import { useNavigate, useParams } from "react-router-dom";
import PublicLayout from "./PublicLayout";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import Badge from "../../components/ui/Badge";
import resultServices from "../../services/resultServices";
import { pct } from "../../lib/resultRules";
import { fmtDate } from "../../lib/format";

const Row = ({ label, children }) => (
  <div className="grid gap-0.5 py-1.5 sm:grid-cols-3">
    <dt className="text-sm font-semibold text-qm-muted-text">{label}</dt>
    <dd className="sm:col-span-2 break-words">{children}</dd>
  </div>
);

export const VerifyForm = ({ initial = "" }) => {
  const navigate = useNavigate();
  const [code, setCode] = useState(initial);
  const [error, setError] = useState(null);
  const submit = (e) => {
    e.preventDefault();
    const c = code.trim().toUpperCase();
    if (!c) return setError("Enter the verification code printed on the result card or certificate.");
    setError(null);
    navigate(`/verify/${encodeURIComponent(c)}`);
  };
  return (
    <form onSubmit={submit} noValidate aria-label="Verify a code">
      <FormField label="Verification code" required maxLength={16} autoComplete="off" placeholder="QM-XXXX-XXXX" value={code} onChange={(e) => setCode(e.target.value)} error={error} />
      <Button type="submit">Verify</Button>
    </form>
  );
};

/** What the public check shows: genuine (VALID) or withdrawn (REVOKED), with only the safe fields the server returns. */
export const VerifyResult = ({ data }) => {
  const revoked = data.status === "REVOKED";
  const what = data.kind === "CERTIFICATE" ? "certificate" : "result card";
  return (
    <Card>
      <div role="status" className={`mb-qm-4 rounded-qm p-qm-4 text-lg font-bold ${revoked ? "bg-red-50 text-red-900" : "bg-green-50 text-green-900"}`}>
        {revoked ? `This ${what} has been revoked and is no longer valid.` : `This ${what} is genuine.`}
      </div>
      <dl className="divide-y divide-qm-border">
        <Row label="Type">{data.kind === "CERTIFICATE" ? "Certificate" : "Result card"}</Row>
        <Row label="Status"><Badge tone={revoked ? "danger" : "success"}>{revoked ? "Revoked" : "Valid"}</Badge></Row>
        <Row label="Student">{data.studentName}</Row>
        <Row label="Quiz">{data.quizTitle}</Row>
        <Row label="Issued by">{data.ownerName}</Row>
        {data.result && <Row label="Result">{data.result}</Row>}
        {data.grade && <Row label="Grade">{data.grade}</Row>}
        {data.percentage !== undefined && data.percentage !== null && <Row label="Percentage">{pct(data.percentage)}</Row>}
        <Row label="Date">{fmtDate(data.date)}</Row>
      </dl>
    </Card>
  );
};

/** Public /verify and /verify/:code (no login). */
const VerifyPage = () => {
  const { code } = useParams();
  const [state, setState] = useState({ loading: !!code, data: null, error: null, status: null });

  useEffect(() => {
    if (!code) return undefined;
    let live = true;
    setState({ loading: true, data: null, error: null, status: null });
    resultServices.verify(code).then(
      (data) => live && setState({ loading: false, data, error: null, status: 200 }),
      (e) => {
        if (!live) return;
        const status = (e.api && e.api.status) || 0;
        const error = status === 404 ? "No result or certificate matches this code. Check the code and try again."
          : status === 429 ? "Too many checks. Please wait a minute and try again."
          : "Could not check the code right now. Please try again.";
        setState({ loading: false, data: null, error, status });
      }
    );
    return () => { live = false; };
  }, [code]);

  return (
    <PublicLayout title="Verify a result or certificate" description="Check that a Quiz Master result card or certificate is genuine." narrow>
      <h1 className="mb-qm-2 font-heading text-2xl font-bold">Verify a result or certificate</h1>
      <p className="mb-qm-4 text-qm-muted-text">Enter the verification code from a Quiz Master result card or certificate, or scan its QR code.</p>
      <Card className="mb-qm-4"><VerifyForm key={code || "blank"} initial={code || ""} /></Card>
      {state.loading && <p role="status" className="text-qm-muted-text">Checking...</p>}
      {state.error && <p role="alert" className="rounded-qm bg-red-50 p-qm-4 font-semibold text-red-900">{state.error}</p>}
      {state.data && <VerifyResult data={state.data} />}
    </PublicLayout>
  );
};
export default VerifyPage;
