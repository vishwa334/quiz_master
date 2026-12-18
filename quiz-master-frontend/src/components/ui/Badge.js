import React from "react";
import cx from "./cx";

const TONES = {
  neutral: "bg-slate-100 text-slate-700",
  primary: "bg-indigo-100 text-indigo-900",
  accent: "bg-teal-100 text-teal-900",
  success: "bg-green-100 text-green-900",
  warning: "bg-amber-100 text-amber-900",
  danger: "bg-red-100 text-red-900",
};

const Badge = ({ tone = "neutral", className, children, ...rest }) => (
  <span className={cx("inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold", TONES[tone], className)} {...rest}>
    {children}
  </span>
);
export default Badge;
