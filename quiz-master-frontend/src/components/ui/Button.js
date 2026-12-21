import React from "react";
import { Link } from "react-router-dom";
import cx from "./cx";

const VARIANTS = {
  primary: "bg-qm-primary text-white hover:bg-qm-primary-600 border-transparent",
  accent: "bg-qm-accent-700 text-white hover:bg-teal-800 border-transparent",
  secondary: "bg-qm-surface text-qm-primary border-qm-primary hover:bg-indigo-50",
  ghost: "bg-transparent text-qm-text border-transparent hover:bg-slate-100",
  danger: "bg-qm-danger text-white hover:bg-red-700 border-transparent",
};
const SIZES = { sm: "px-3 py-1.5 text-sm", md: "px-4 py-2 text-sm", lg: "px-6 py-3 text-base" };

/** Button, or a router link / external link when `to` / `href` is given. */
const Button = React.forwardRef(({ variant = "primary", size = "md", loading = false, to, href, className, children, disabled, type = "button", ...rest }, ref) => {
  const classes = cx(
    "inline-flex items-center justify-center gap-2 rounded-qm border font-semibold font-heading transition-colors",
    "disabled:opacity-60 disabled:cursor-not-allowed no-underline",
    VARIANTS[variant], SIZES[size], className
  );
  if (to) return <Link ref={ref} to={to} className={classes} {...rest}>{children}</Link>;
  if (href) return <a ref={ref} href={href} className={classes} rel="noopener noreferrer" {...rest}>{children}</a>;
  return (
    <button ref={ref} type={type} className={classes} disabled={disabled || loading} aria-busy={loading || undefined} {...rest}>
      {loading && <span className="inline-block h-4 w-4 animate-spin rounded-full border-2 border-current border-t-transparent" aria-hidden="true" />}
      {children}
    </button>
  );
});
Button.displayName = "Button";
export default Button;
