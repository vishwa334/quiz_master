import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import TagInput from "../../components/ui/TagInput";
import LoadingBlock from "../../components/ui/LoadingBlock";
import MediaLibraryModal from "../../components/site/MediaLibraryModal";
import useCreatorProfile from "../../lib/creatorProfile";
import usePageMeta from "../../lib/usePageMeta";
import { mediaUrl } from "../../content/useSiteContent";
import { ILLUSTRATIONS } from "../../assets/illustrations";
import creatorServices from "../../services/creatorServices";

export const LIMITS = { name: 80, bio: 1000, qualifications: 500, tags: 10, tag: 40 };
const LINK_FIELDS = [
  ["website", "Website"],
  ["youtube", "YouTube channel"],
  ["linkedin", "LinkedIn profile"],
];

const toForm = (p) => ({
  displayName: p.displayName || "",
  bio: p.bio || "",
  photoKey: p.photoKey || "",
  photoUrl: p.photoUrl || "",
  qualifications: p.qualifications || "",
  subjects: p.subjects || [],
  links: { website: (p.links && p.links.website) || "", youtube: (p.links && p.links.youtube) || "", linkedin: (p.links && p.links.linkedin) || "" },
});

/** Browser-side checks, same limits as the server (the server stays the authority). */
export const validateProfile = (f) => {
  const e = {};
  if (!f.displayName.trim()) e.displayName = "Enter the name learners will see";
  if (f.bio.length > LIMITS.bio) e.bio = `Bio can have up to ${LIMITS.bio} characters`;
  if (f.qualifications.length > LIMITS.qualifications) e.qualifications = `Qualifications can have up to ${LIMITS.qualifications} characters`;
  LINK_FIELDS.forEach(([k]) => {
    const v = f.links[k].trim();
    if (v && !/^https:\/\/\S+$/i.test(v)) e[`links.${k}`] = "Start the address with https://";
  });
  return e;
};

/** The full form sent to PUT /api/creator/profile (it replaces the whole profile; blank means cleared). */
export const toRequest = (f) => ({
  displayName: f.displayName.trim(),
  bio: f.bio.trim(),
  photoKey: f.photoKey || "",
  qualifications: f.qualifications.trim(),
  subjects: f.subjects,
  links: { website: f.links.website.trim(), youtube: f.links.youtube.trim(), linkedin: f.links.linkedin.trim() },
});

const CreatorProfilePage = () => {
  usePageMeta("Creator profile");
  const { profile, loading, error, reload, setProfile } = useCreatorProfile();
  const [form, setForm] = useState(null);
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const [picker, setPicker] = useState(false);

  useEffect(() => {
    if (profile) setForm(toForm(profile));
  }, [profile]);

  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));
  const setLink = (k) => (e) => setForm((f) => ({ ...f, links: { ...f.links, [k]: e.target.value } }));

  const save = async (e) => {
    e.preventDefault();
    const found = validateProfile(form);
    setErrors(found);
    if (Object.keys(found).length) return;
    setBusy(true);
    try {
      setProfile(await creatorServices.updateProfile(toRequest(form)));
      toast.success("Profile saved", { position: "top-center" });
    } catch (err) {
      const api = err.api || {};
      setErrors({ ...(api.fields || {}), ...(api.fields && Object.keys(api.fields).length ? {} : { form: api.message || "Could not save your profile." }) });
    } finally {
      setBusy(false);
    }
  };

  const photoSrc = form && form.photoKey ? (form.photoUrl && profile && profile.photoKey === form.photoKey ? form.photoUrl : mediaUrl(form.photoKey)) : null;

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title="Creator profile" subtitle="This is what learners see on your public page. Only the display name is required." />
      <LoadingBlock loading={loading} error={error} onRetry={reload}>
        {form && (
          <form onSubmit={save} noValidate>
            <Card className="mb-qm-4">
              <h2 className="text-lg font-bold">Photo</h2>
              <div className="mt-qm-3 flex flex-wrap items-center gap-qm-4">
                <img src={photoSrc || ILLUSTRATIONS.audiences[3]} alt={photoSrc ? "Your profile photo" : "No photo yet"} className="h-24 w-24 rounded-full border border-qm-border object-cover" />
                <div className="flex flex-wrap gap-qm-2">
                  <Button variant="secondary" onClick={() => setPicker(true)}>{photoSrc ? "Change photo" : "Upload photo"}</Button>
                  {photoSrc && <Button variant="ghost" onClick={() => setForm((f) => ({ ...f, photoKey: "", photoUrl: "" }))}>Remove photo</Button>}
                </div>
              </div>
              {errors.photoKey && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{errors.photoKey}</p>}
            </Card>
            <Card className="mb-qm-4">
              <FormField label="Display name" required maxLength={LIMITS.name} value={form.displayName} error={errors.displayName} onChange={set("displayName")} />
              <FormField
                label="Bio"
                as="textarea"
                rows={5}
                value={form.bio}
                error={errors.bio}
                onChange={set("bio")}
                hint={`${form.bio.length} of ${LIMITS.bio} characters`}
              />
              <FormField
                label="Qualifications"
                as="textarea"
                rows={3}
                value={form.qualifications}
                error={errors.qualifications}
                onChange={set("qualifications")}
                hint={`${form.qualifications.length} of ${LIMITS.qualifications} characters`}
              />
              <TagInput
                label="Subjects"
                tags={form.subjects}
                onChange={(subjects) => setForm((f) => ({ ...f, subjects }))}
                max={LIMITS.tags}
                maxLength={LIMITS.tag}
                error={errors.subjects}
              />
            </Card>
            <Card className="mb-qm-4">
              <h2 className="text-lg font-bold">Links</h2>
              <p className="mb-qm-3 text-sm text-qm-muted-text">Optional. Addresses must start with https://</p>
              {LINK_FIELDS.map(([k, label]) => (
                <FormField key={k} label={label} type="url" inputMode="url" placeholder="https://" value={form.links[k]} error={errors[`links.${k}`]} onChange={setLink(k)} />
              ))}
            </Card>
            {errors.form && <p role="alert" className="mb-qm-4 rounded-qm bg-red-50 px-qm-4 py-qm-3 font-semibold text-red-900">{errors.form}</p>}
            <Button type="submit" loading={busy}>Save profile</Button>
          </form>
        )}
      </LoadingBlock>
      <MediaLibraryModal
        open={picker}
        onClose={() => setPicker(false)}
        onSelect={(key) => { setForm((f) => ({ ...f, photoKey: key, photoUrl: "" })); setPicker(false); }}
        listMedia={creatorServices.listMedia}
        uploadMedia={creatorServices.uploadMedia}
        title="Your photos"
        emptyText="Upload your first photo to use it on your public page."
      />
    </div>
  );
};
export default CreatorProfilePage;
