import React, { useState } from "react";
import Button from "./Button";

/** Copies `value` to the clipboard; shows "Copied" for a moment. Falls back to a hint when the browser blocks it. */
const CopyButton = ({ value, label = "Copy", size = "sm", variant = "secondary", ...rest }) => {
  const [state, setState] = useState("idle");
  const copy = async () => {
    try {
      await Promise.race([navigator.clipboard.writeText(value), new Promise((_, no) => setTimeout(() => no(new Error("timeout")), 2000))]); // never wait forever on a browser permission prompt
      setState("done");
    } catch (e) {
      setState("failed");
    }
    setTimeout(() => setState("idle"), 2000);
  };
  return (
    <Button size={size} variant={variant} onClick={copy} {...rest}>
      <span aria-live="polite">{state === "done" ? "Copied" : state === "failed" ? "Select and copy manually" : label}</span>
    </Button>
  );
};
export default CopyButton;
