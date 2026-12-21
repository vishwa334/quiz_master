import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import DepartmentPicker from "./DepartmentPicker";
import orgServices from "../../services/orgServices";
import { validateDepartments } from "../../lib/memberRules";

/** Change the departments of one member, following the role rule. */
const EditDepartmentsModal = ({ member, departments, onClose, onSaved }) => {
  const [ids, setIds] = useState([]);
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    if (member) {
      setIds((member.departments || []).map((d) => d.id));
      setError(null);
    }
  }, [member]);

  const save = async () => {
    const problem = validateDepartments(member.role, ids);
    setError(problem);
    if (problem) return;
    setBusy(true);
    try {
      const updated = await orgServices.changeDepartments(member.membershipId, ids);
      toast.success("Departments updated", { position: "top-center" });
      onSaved(updated);
    } catch (e) {
      setError((e.api && (e.api.fields.departmentIds || e.api.message)) || "Could not update the departments.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open={!!member}
      title={member ? `Departments of ${member.firstName} ${member.lastName || ""}` : ""}
      onClose={onClose}
      labelledBy="qm-edit-dept-title"
      footer={<><Button variant="ghost" onClick={onClose}>Cancel</Button><Button loading={busy} onClick={save}>Save departments</Button></>}
    >
      {member && <DepartmentPicker role={member.role} departments={departments} value={ids} onChange={setIds} error={error} />}
    </Modal>
  );
};
export default EditDepartmentsModal;
