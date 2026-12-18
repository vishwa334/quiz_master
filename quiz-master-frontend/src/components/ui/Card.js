import React from "react";
import cx from "./cx";

const Card = ({ as: Tag = "div", className, padded = true, children, ...rest }) => (
  <Tag className={cx("rounded-qm border border-qm-border bg-qm-surface shadow-qm-sm", padded && "p-qm-6", className)} {...rest}>
    {children}
  </Tag>
);
export default Card;
