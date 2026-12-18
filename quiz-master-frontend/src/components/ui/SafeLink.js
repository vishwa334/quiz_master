import React from "react";
import { Link } from "react-router-dom";

/** Link from admin-editable content: "/path" -> router link, "https://..." -> external link, anything else -> plain text. */
const SafeLink = ({ to, children, ...rest }) => {
  if (typeof to === "string" && to.startsWith("/") && !to.startsWith("//")) return <Link to={to} {...rest}>{children}</Link>;
  if (typeof to === "string" && /^https:\/\//i.test(to)) return <a href={to} target="_blank" rel="noopener noreferrer" {...rest}>{children}</a>;
  return <span className={rest.className}>{children}</span>;
};
export default SafeLink;
