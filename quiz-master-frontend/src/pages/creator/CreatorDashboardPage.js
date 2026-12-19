import React from "react";
import { Link } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import CopyButton from "../../components/ui/CopyButton";
import LoadingBlock from "../../components/ui/LoadingBlock";
import useCreatorProfile, { completenessItems, completenessPercent, publicUrl } from "../../lib/creatorProfile";
import usePageMeta from "../../lib/usePageMeta";

/** Creator home: profile completeness, the public link, and your quizzes and earnings. */
const CreatorDashboardPage = () => {
  usePageMeta("Creator dashboard");
  const { profile, loading, error, reload } = useCreatorProfile();
  const percent = completenessPercent(profile);
  return (
    <div>
      <PageHeader
        title={profile ? profile.displayName : "Creator dashboard"}
        subtitle="Your creator workspace at a glance."
        actions={<Button to="/creator/profile">Edit profile</Button>}
      />
      <LoadingBlock loading={loading} error={error} onRetry={reload}>
        {profile && (
          <div className="grid gap-qm-4 lg:grid-cols-2">
            <Card>
              <h2 className="text-lg font-bold">Profile completeness</h2>
              <div className="mt-qm-3" role="progressbar" aria-valuenow={percent} aria-valuemin={0} aria-valuemax={100} aria-label="Profile completeness">
                <div className="h-3 w-full overflow-hidden rounded-full bg-slate-200"><div className="h-3 bg-qm-accent-700" style={{ width: `${percent}%` }} /></div>
              </div>
              <p className="mt-1 text-sm text-qm-muted-text">{percent}% complete</p>
              <ul className="mt-qm-3 space-y-1">
                {completenessItems(profile).map((i) => (
                  <li key={i.key} className="flex items-center gap-2 text-sm">
                    <Badge tone={i.done ? "success" : "neutral"}>{i.done ? "Done" : "To do"}</Badge>
                    {i.done ? <span>{i.label}</span> : <Link to={i.to} className="font-semibold text-qm-primary">{i.label}</Link>}
                  </li>
                ))}
              </ul>
            </Card>
            <Card>
              <h2 className="text-lg font-bold">Your public page</h2>
              <p className="mt-qm-3 break-all rounded-qm bg-slate-100 px-qm-3 py-qm-2 text-sm" data-testid="public-link">{publicUrl(profile.slug)}</p>
              <div className="mt-qm-3 flex flex-wrap gap-qm-2">
                <CopyButton value={publicUrl(profile.slug)} label="Copy link" />
                <Button size="sm" variant="secondary" to={`/creator/${profile.slug}`}>View public page</Button>
                <Button size="sm" variant="ghost" to="/creator/link">Change link</Button>
              </div>
            </Card>
            <Card>
              <h2 className="text-lg font-bold">Quizzes</h2>
              <p className="mt-2 text-qm-muted-text">Build and publish your own quizzes, free or paid.</p>
              <Button className="mt-qm-3" size="sm" variant="secondary" to="/manage/quizzes">Manage quizzes</Button>
            </Card>
            <Card>
              <h2 className="text-lg font-bold">Earnings and payouts</h2>
              <p className="mt-2 text-qm-muted-text">See what your paid quizzes earned and connect your payout account.</p>
              <Button className="mt-qm-3" size="sm" variant="secondary" to="/creator/earnings">Open earnings</Button>
            </Card>
          </div>
        )}
      </LoadingBlock>
    </div>
  );
};
export default CreatorDashboardPage;
