import React from "react";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import DeviceList from "./DeviceList";
import deviceServices from "../../services/deviceServices";

/** Administrator view of one person's devices (list and revoke). Only offered while the security layer is on. */
const UserDevicesModal = ({ user, onClose }) => (
  <Modal open={!!user} title={user ? `Devices of ${user.username}` : ""} onClose={onClose} wide footer={<Button variant="ghost" onClick={onClose}>Close</Button>}>
    {user && (
      <DeviceList
        storageKey="admin-user-devices" caption={`Devices of ${user.username}`} fetcher={deviceServices.listForUser} params={{ userId: user.userId }}
        onRevoke={(d) => deviceServices.revokeAsAdmin(d.deviceId)}
      />
    )}
  </Modal>
);
export default UserDevicesModal;
