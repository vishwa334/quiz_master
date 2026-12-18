import React from "react";
import Card from "./Card";

const StatCard = ({ label, value, hint }) => (
  <Card>
    <p className="text-sm font-semibold text-qm-muted-text">{label}</p>
    <p className="mt-1 text-3xl font-bold text-qm-primary font-heading">{value}</p>
    {hint && <p className="mt-1 text-sm text-qm-muted-text">{hint}</p>}
  </Card>
);
export default StatCard;
