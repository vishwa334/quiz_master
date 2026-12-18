import React from "react";
import cx from "./cx";
import { initials } from "../../lib/session";

const SIZES = { sm: "h-8 w-8 text-xs", md: "h-10 w-10 text-sm", lg: "h-14 w-14 text-lg" };

/** Circle with the person's initials (no photo upload yet). */
const Avatar = ({ user, size = "md", className }) => (
  <span
    aria-hidden="true"
    className={cx("inline-flex items-center justify-center rounded-full bg-qm-primary text-white font-heading font-bold select-none", SIZES[size], className)}
  >
    {initials(user)}
  </span>
);
export default Avatar;
