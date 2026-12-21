import React, { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../components/ui/PageHeader";
import Card from "../components/ui/Card";
import Button from "../components/ui/Button";
import FormField from "../components/ui/FormField";
import StatusBadge from "../components/ui/StatusBadge";
import CollectionView from "../components/ui/CollectionView";
import LoadingBlock from "../components/ui/LoadingBlock";
import ImageUploader from "../components/ui/ImageUploader";
import Avatar from "../components/ui/Avatar";
import NotificationPreferences from "../components/account/NotificationPreferences";
import ChangeEmailForm from "../components/account/ChangeEmailForm";
import accountServices from "../services/accountServices";
import resultServices from "../services/resultServices";
import orgServices from "../services/orgServices";
import { ROLE_LABELS, fullName, isPlatformAdmin, updateSession } from "../lib/session";
import useSession from "../lib/useSession";
import usePageMeta from "../lib/usePageMeta";

const Row = ({ label, children }) => (
  <div className="grid gap-1 py-qm-2 sm:grid-cols-3">
    <dt className="text-sm font-semibold text-qm-muted-text">{label}</dt>
    <dd className="sm:col-span-2">{children || "-"}</dd>
  </div>
);

const EMPTY_JOIN = { joinCode: "", joinAs: "STUDENT", registrationNo: "" };

/** "Join a college": an existing account asks to join through a department join code (starts as pending). */
export const JoinCollegeForm = ({ onJoined }) => {
  const [form, setForm] = useState(EMPTY_JOIN);
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (!form.joinCode.trim()) next.joinCode = "Enter the join code from your college.";
    if (form.joinAs === "STUDENT" && !form.registrationNo.trim()) next.registrationNo = "Enter your registration number.";
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      await orgServices.joinCollege({
        joinCode: form.joinCode.trim().toUpperCase(),
        joinAs: form.joinAs,
        registrationNo: form.joinAs === "STUDENT" ? form.registrationNo.trim() : null,
      });
      toast.success("Request sent. The college admin will review it.", { position: "top-center" });
      setForm(EMPTY_JOIN);
      onJoined();
    } catch (err) {
      const api = err.api || { message: "Could not send the request.", fields: {} };
      setErrors({ ...api.fields, form: Object.keys(api.fields).length ? null : api.message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card>
      <h2 className="text-lg font-bold">Join a college</h2>
      <p className="mb-qm-4 text-qm-muted-text">Ask your college for the join code of your department. Your request stays pending until the college admin approves it.</p>
      <form onSubmit={submit} noValidate aria-label="Join a college" className="max-w-md">
        <FormField label="Join code" required maxLength={12} autoComplete="off" value={form.joinCode} onChange={set("joinCode")} error={errors.joinCode} />
        <FormField as="select" label="I am joining as" value={form.joinAs} onChange={set("joinAs")}>
          <option value="STUDENT">Student</option>
          <option value="TEACHER">Teacher</option>
        </FormField>
        {form.joinAs === "STUDENT" && (
          <FormField label="Registration number" required maxLength={50} value={form.registrationNo} onChange={set("registrationNo")} error={errors.registrationNo} />
        )}
        {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
        <Button type="submit" loading={busy}>Send join request</Button>
      </form>
    </Card>
  );
};

/** Profile of any logged-in person: account details, college memberships with status, and Join a college. */
const ProfilePage = () => {
  usePageMeta("My profile");
  const { user } = useSession();
  const [me, setMe] = useState(null);
  const [state, setState] = useState({ loading: true, error: null });

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      const data = await accountServices.fetchMe();
      setMe(data);
      updateSession({ user: data.user, memberships: data.memberships, activeOrganisationId: data.activeOrganisationId, mustChangePassword: data.mustChangePassword, emailVerified: data.emailVerified });
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load your profile." });
    }
  }, []);
  useEffect(() => {
    load();
  }, [load]);

  const person = me ? me.user : user;
  const onPhoto = (url) => {
    const next = { ...(person || {}), photoUrl: url || null };
    setMe((m) => (m ? { ...m, user: next } : m));
    updateSession({ user: next });
  };
  const memberships = me ? me.memberships : [];
  const columns = [
    { key: "college", header: "College", render: (m) => <span className="font-semibold">{m.organisationName}</span> },
    { key: "role", header: "Role", render: (m) => ROLE_LABELS[m.role] || m.role },
    { key: "departments", header: "Department", render: (m) => (m.departments || []).map((d) => d.name).join(", ") || "-" },
    { key: "reg", header: "Reg. no.", render: (m) => m.registrationNo || "-" },
    { key: "status", header: "Status", render: (m) => <StatusBadge status={m.status} /> },
  ];

  return (
    <div className="max-w-4xl">
      <PageHeader title="My profile" subtitle={fullName(person)} />
      <LoadingBlock loading={state.loading && !person} error={state.error} onRetry={load}>
        {person && (
          <Card className="mb-qm-6">
            <h2 className="mb-qm-3 text-lg font-bold">Profile photo</h2>
            <ImageUploader
              label="Photo"
              imageUrl={person.photoUrl}
              fallback={<Avatar user={{ ...person, photoUrl: null }} size="lg" className="!h-full !w-full !text-2xl" />}
              onUpload={resultServices.setPhoto}
              onRemove={resultServices.removePhoto}
              onChange={onPhoto}
            />
            <p className="mb-qm-4 mt-qm-2 text-sm text-qm-muted-text">Your photo appears on your result cards and in the account menu.</p>
            <dl className="divide-y divide-qm-border">
              <Row label="Name">{fullName(person)}</Row>
              <Row label="Email">{person.email}</Row>
              <Row label="Username">{person.username}</Row>
              <Row label="Phone">{person.phoneNumber}</Row>
            </dl>
            <div className="mt-qm-4"><Button variant="secondary" to="/change-password">Change password</Button></div>
          </Card>
        )}
        {person && (
          <ChangeEmailForm
            currentEmail={person.email}
            pendingEmail={me ? me.pendingEmail : null}
            onRequested={(pendingEmail) => setMe((m) => (m ? { ...m, pendingEmail } : m))}
          />
        )}
        {person && <NotificationPreferences />}
        {!isPlatformAdmin(person) && (
          <>
            <h2 className="mb-qm-3 mt-qm-6 text-lg font-bold">My colleges</h2>
            <div className="mb-qm-6">
              <CollectionView storageKey="my-colleges" caption="My colleges" columns={columns} items={memberships} getKey={(m) => m.membershipId} loading={state.loading} emptyTitle="You are not in a college yet" emptyText="Use the form below with a join code from your college." />
            </div>
            <JoinCollegeForm onJoined={load} />
          </>
        )}
      </LoadingBlock>
    </div>
  );
};
export default ProfilePage;
