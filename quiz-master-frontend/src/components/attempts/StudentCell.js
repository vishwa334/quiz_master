import React from "react";

/** Who took the attempt: name, with the username and (college) registration number beneath. */
const StudentCell = ({ student }) => (
  <span className="block">
    <span className="font-semibold">{student.name || student.username}</span>
    <span className="block text-xs text-qm-muted-text">{[student.username, student.registrationNo].filter(Boolean).join(" - ")}</span>
  </span>
);
export default StudentCell;
