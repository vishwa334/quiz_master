import React, { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import SlugField from "../../components/creator/SlugField";
import useSession from "../../lib/useSession";
import useDebounced from "../../lib/useDebounced";
import usePageMeta from "../../lib/usePageMeta";
import { creatorWorkspace, fullName, isPlatformAdmin, updateSession } from "../../lib/session";
import creatorServices from "../../services/creatorServices";
import accountServices from "../../services/accountServices";

/** "Create your creator profile": display name + public link. On success the session moves into the new workspace. */
const CreateCreatorPage = () => {
  usePageMeta("Create your creator profile");
  const { user, memberships } = useSession();
  const navigate = useNavigate();
  const [displayName, setDisplayName] = useState(() => fullName(user));
  const [slug, setSlug] = useState("");
  const [slugTouched, setSlugTouched] = useState(false);
  const [suggestion, setSuggestion] = useState("");
  const [slugState, setSlugState] = useState("idle");
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const name = useDebounced(displayName.trim(), 400);
  const touched = useRef(false);
  touched.current = slugTouched;
  const existing = creatorWorkspace(memberships);

  useEffect(() => {
    if (!name) return undefined;
    let alive = true;
    creatorServices
      .slugSuggestion(name)
      .then((r) => {
        if (!alive || !r) return;
        setSuggestion(r.slug || "");
        if (!touched.current && r.slug) setSlug(r.slug);
      })
      .catch(() => {});
    return () => {
      alive = false;
    };
  }, [name]);

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (!displayName.trim()) next.displayName = "Enter the name learners will see";
    if (!slug.trim()) next.slug = "Choose your public link";
    else if (slugState === "taken" || slugState === "reserved" || slugState === "invalid") next.slug = "Choose a link that is available";
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      const res = await creatorServices.becomeCreator({ displayName: displayName.trim(), slug: slug.trim().toLowerCase() });
      // The token is already switched into the new workspace: keep it, then refresh the memberships.
      updateSession({ jwtToken: res.jwtToken, activeOrganisationId: res.organisationId });
      try {
        const me = await accountServices.fetchMe();
        updateSession({ user: me.user, memberships: me.memberships, activeOrganisationId: me.activeOrganisationId, mustChangePassword: me.mustChangePassword });
      } catch (err) {
        /* the dashboard refreshes the session again */
      }
      toast.success("Your creator profile is ready", { position: "top-center" });
      navigate("/creator/dashboard", { replace: true });
    } catch (err) {
      const api = err.api || {};
      if (api.code === "SLUG_TAKEN") setErrors({ slug: api.message || "This link is already taken" });
      else if (api.fields && Object.keys(api.fields).length) setErrors(api.fields);
      else setErrors({ form: api.message || "Could not create your creator profile." });
    } finally {
      setBusy(false);
    }
  };

  if (isPlatformAdmin(user)) {
    return (
      <div>
        <PageHeader title="Create your creator profile" />
        <Card><p role="alert">Platform administrators cannot become creators. Use a normal account to create a creator profile.</p></Card>
      </div>
    );
  }

  return (
    <div className="mx-auto max-w-2xl">
      <PageHeader title="Create your creator profile" subtitle="Pick the name learners will see and the web address of your public page. You can add the rest later." />
      {existing && (
        <p role="note" className="mb-qm-4 rounded-qm bg-teal-50 px-qm-4 py-qm-3 text-teal-900">
          You already have a creator profile ({existing.organisationName}). Use the workspace switcher in the account menu to open it.
        </p>
      )}
      <Card>
        <form onSubmit={submit} noValidate>
          <FormField label="Display name" required maxLength={80} value={displayName} error={errors.displayName} hint="Shown on your public page." onChange={(e) => setDisplayName(e.target.value)} />
          <SlugField
            value={slug}
            error={errors.slug}
            suggestion={suggestion}
            onChange={(v) => { setSlugTouched(true); setSlug(v); }}
            onUseSuggestion={(v) => { setSlugTouched(true); setSlug(v); }}
            onState={setSlugState}
          />
          {errors.form && <p role="alert" className="mb-qm-4 rounded-qm bg-red-50 px-qm-4 py-qm-3 font-semibold text-red-900">{errors.form}</p>}
          <Button type="submit" loading={busy} disabled={slugState === "checking"}>Create my creator profile</Button>
        </form>
      </Card>
    </div>
  );
};
export default CreateCreatorPage;
