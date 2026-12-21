import React, { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import EmptyState from "../../components/ui/EmptyState";
import DeviceList from "../../components/security/DeviceList";
import deviceServices from "../../services/deviceServices";
import useSecurityActive from "../../lib/useSecurityActive";
import usePageMeta from "../../lib/usePageMeta";
import { refresh } from "../../security/hooks";

/** Phase 16.5: the browsers that can sign requests for the signed-in person. Shows nothing but an explanation while the security layer is off. */
const MyDevicesPage = () => {
  usePageMeta("My devices");
  const active = useSecurityActive();
  const [here, setHere] = useState(null);

  useEffect(() => {
    refresh(); // asks the server only when key pins are configured
  }, []);
  useEffect(() => {
    if (!active) return undefined;
    let alive = true;
    import("../../security/device").then((m) => m.currentDeviceId()).then((id) => alive && setHere(id)).catch(() => undefined);
    return () => {
      alive = false;
    };
  }, [active]);

  if (!active) {
    return (
      <div>
        <PageHeader title="My devices" subtitle="Browsers that can sign requests for your account." />
        <EmptyState title="Secure devices are not turned on" text="Nothing needs to be done here. This page lists your browsers once the platform turns the feature on." action={<Link to="/profile">Back to profile</Link>} />
      </div>
    );
  }
  return (
    <div>
      <PageHeader title="My devices" subtitle="Browsers that can sign requests for your account. Revoke any you no longer use; up to 10 can be active." />
      <DeviceList storageKey="my-devices" caption="My devices" fetcher={deviceServices.listOwn} onRevoke={(d) => deviceServices.revokeOwn(d.deviceId)} currentDeviceId={here} />
    </div>
  );
};
export default MyDevicesPage;
