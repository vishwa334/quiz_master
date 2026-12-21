import React, { useState } from "react";
import { toast } from "react-toastify";
import Button from "../../ui/Button";
import Badge from "../../ui/Badge";
import Card from "../../ui/Card";
import FormField from "../../ui/FormField";
import ConfirmModal from "../../ui/ConfirmModal";
import CollectionView from "../../ui/CollectionView";
import quizManageServices from "../../../services/quizManageServices";
import orgServices from "../../../services/orgServices";
import useCursorList from "../../../lib/useCursorList";
import useDebounced from "../../../lib/useDebounced";
import useDepartmentOptions from "../../../lib/useDepartmentOptions";
import { fmtDate } from "../../../lib/format";
import { apiMessage } from "../../../lib/quizRules";
import { plural } from "../../../lib/plural";

const MAX_TARGETS = 200;

/**
 * Quiz builder, Assign tab (college quizzes shared with the college). Pick departments and/or students, assign, and see or
 * remove what is assigned. The pickers show what the server lets this person assign (a teacher: their own departments and students).
 */
const QuizAssignTab = ({ quizId, published }) => {
  const assigned = useCursorList((p) => quizManageServices.listAssignments(quizId, p), {}, { limit: 20 });
  const { departments, loading: depsLoading, error: depsError } = useDepartmentOptions(true);
  const [deptIds, setDeptIds] = useState([]);
  const [students, setStudents] = useState(() => new Map());
  const [search, setSearch] = useState("");
  const q = useDebounced(search, 300);
  const studentList = useCursorList((p) => orgServices.listMembers({ ...p, role: "STUDENT", status: "ACTIVE" }), { q }, { limit: 20 });
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);
  const [removing, setRemoving] = useState(null);

  const toggleDept = (id) => setDeptIds((old) => (old.includes(id) ? old.filter((x) => x !== id) : [...old, id]));
  const toggleStudent = (m) => setStudents((old) => {
    const next = new Map(old);
    if (next.has(m.userId)) next.delete(m.userId);
    else next.set(m.userId, m);
    return next;
  });
  const targets = deptIds.length + students.size;

  const assign = async () => {
    setSaving(true);
    setError(null);
    try {
      const res = await quizManageServices.assign(quizId, { departmentIds: deptIds, userIds: [...students.keys()] });
      const created = (res.created || []).length;
      toast.success(`${plural(created, "assignment")} added${res.alreadyAssigned ? `, ${res.alreadyAssigned} already assigned` : ""}.`, { position: "top-center" });
      setDeptIds([]);
      setStudents(new Map());
      assigned.reload();
    } catch (e) {
      setError(apiMessage(e.api, "Could not assign the quiz."));
    } finally {
      setSaving(false);
    }
  };

  const unassign = async () => {
    try {
      await quizManageServices.unassign(quizId, removing.id);
      toast.success("Assignment removed.", { position: "top-center" });
      setRemoving(null);
      assigned.reload();
    } catch (e) {
      toast.error(apiMessage(e.api), { position: "top-center" });
      setRemoving(null);
    }
  };

  const assignedColumns = [
    { key: "target", header: "Assigned to", render: (a) => <span className="font-semibold">{a.targetType === "DEPARTMENT" ? a.departmentName : a.userName}</span> },
    { key: "type", header: "Type", render: (a) => <Badge tone={a.targetType === "DEPARTMENT" ? "primary" : "accent"}>{a.targetType === "DEPARTMENT" ? "Department" : "Student"}</Badge> },
    { key: "students", header: "Students", render: (a) => a.studentCount },
    { key: "by", header: "Assigned by", render: (a) => a.assignedByName || "-" },
    { key: "date", header: "Date", render: (a) => fmtDate(a.assignedAt) },
    { key: "actions", header: "Remove", render: (a) => <Button size="sm" variant="ghost" aria-label={`Remove assignment of ${a.targetType === "DEPARTMENT" ? a.departmentName : a.userName}`} onClick={() => setRemoving(a)}>Remove</Button> },
  ];
  const studentColumns = [
    { key: "select", header: <span className="sr-only">Select</span>, render: (m) => <input type="checkbox" className="h-5 w-5" aria-label={`Select ${m.firstName} ${m.lastName}`} checked={students.has(m.userId)} onChange={() => toggleStudent(m)} /> },
    { key: "name", header: "Student", render: (m) => <span className="font-semibold">{[m.firstName, m.lastName].filter(Boolean).join(" ") || m.username}</span> },
    { key: "email", header: "Email", render: (m) => m.email || "-" },
    { key: "dept", header: "Department", render: (m) => (m.departments || []).map((d) => d.name).join(", ") || "-" },
    { key: "reg", header: "Reg. no.", render: (m) => m.registrationNo || "-" },
  ];

  return (
    <div className="space-y-qm-6">
      {!published && <p role="status" className="rounded-qm bg-amber-50 p-qm-3 text-sm text-amber-900">Students are told about this quiz when it is published. You can prepare the assignment now.</p>}
      <Card>
        <h2 className="text-lg font-bold">Give this quiz to</h2>
        <div className="mt-qm-3 grid gap-qm-6 lg:grid-cols-2">
          <fieldset>
            <legend className="mb-1 text-sm font-semibold">Departments</legend>
            {depsLoading && <p role="status" className="text-qm-muted-text">Loading...</p>}
            {depsError && <p role="alert" className="text-qm-danger">{depsError}</p>}
            {!depsLoading && departments.length === 0 && !depsError && <p className="text-sm text-qm-muted-text">No departments to choose from.</p>}
            <div className="max-h-56 overflow-y-auto">
              {departments.map((d) => (
                <label key={d.id} className="flex items-center gap-2 py-1">
                  <input type="checkbox" className="h-5 w-5" checked={deptIds.includes(d.id)} onChange={() => toggleDept(d.id)} /> {d.name}
                </label>
              ))}
            </div>
          </fieldset>
          <div>
            <FormField label="Find students" type="search" placeholder="Name, email or registration number" value={search} onChange={(e) => setSearch(e.target.value)} />
            <CollectionView
              storageKey="assign-students"
              defaultView="table"
              caption="Students"
              columns={studentColumns}
              items={studentList.items}
              getKey={(m) => m.userId}
              loading={studentList.loading}
              error={studentList.error}
              hasMore={studentList.hasMore}
              onLoadMore={studentList.loadMore}
              emptyTitle="No students found"
              emptyText="Try another search."
            />
          </div>
        </div>
        {error && <p role="alert" className="mt-qm-3 font-semibold text-qm-danger">{error}</p>}
        <div className="mt-qm-4 flex flex-wrap items-center gap-qm-3">
          <Button onClick={assign} loading={saving} disabled={targets === 0 || targets > MAX_TARGETS}>
            Assign to {plural(deptIds.length, "department")} and {plural(students.size, "student")}
          </Button>
          {targets > MAX_TARGETS && <span role="alert" className="text-sm font-semibold text-qm-danger">Choose at most {MAX_TARGETS} at a time.</span>}
        </div>
      </Card>
      <div>
        <h2 className="mb-qm-3 text-lg font-bold">Assigned</h2>
        <CollectionView
          storageKey="quiz-assignments"
          caption="Assignments"
          columns={assignedColumns}
          items={assigned.items}
          getKey={(a) => a.id}
          loading={assigned.loading}
          error={assigned.error}
          hasMore={assigned.hasMore}
          onLoadMore={assigned.loadMore}
          emptyTitle="Not assigned yet"
          emptyText="Choose departments or students above."
        />
      </div>
      <ConfirmModal
        open={!!removing}
        title="Remove this assignment?"
        message="Those students no longer see this quiz in My exams, unless they are assigned another way. Attempts already made are kept."
        confirmLabel="Remove"
        danger
        onConfirm={unassign}
        onCancel={() => setRemoving(null)}
      />
    </div>
  );
};
export default QuizAssignTab;
