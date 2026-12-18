import React from "react";
import FormField from "../ui/FormField";
import useSlugCheck from "../../lib/useSlugCheck";

const TEXT = {
  checking: { tone: "text-qm-muted-text", text: () => "Checking if this link is free..." },
  available: { tone: "text-qm-accent-700", text: () => "This link is available." },
  current: { tone: "text-qm-muted-text", text: (m) => m },
  taken: { tone: "text-qm-danger", text: (m) => m || "This link is already taken. Try another one." },
  reserved: { tone: "text-qm-danger", text: (m) => m || "This link is reserved. Try another one." },
  invalid: { tone: "text-qm-danger", text: (m) => m || "Use 3 to 40 letters, digits and single hyphens." },
  error: { tone: "text-qm-danger", text: (m) => m },
};

/** Public-link input with a live availability check and a preview of the full address. Reports its state to the parent. */
const SlugField = ({ value, onChange, current = "", error, onState, suggestion, onUseSuggestion }) => {
  const check = useSlugCheck(value, { current });
  const { state, message } = check;
  React.useEffect(() => {
    if (onState) onState(state);
  }, [state, onState]);
  const status = TEXT[state];
  const origin = typeof window !== "undefined" ? window.location.origin : "";
  return (
    <div>
      <FormField
        label="Public link"
        required
        value={value}
        error={error}
        maxLength={40}
        autoComplete="off"
        autoCapitalize="none"
        spellCheck={false}
        hint="Letters, digits and single hyphens, 3 to 40 characters."
        onChange={(e) => onChange(e.target.value.toLowerCase())}
        className="!mb-1"
      />
      <p className="mb-qm-1 break-all text-sm text-qm-muted-text">Your page: {origin}/creator/<strong>{value || "your-link"}</strong></p>
      <p className={`mb-qm-4 min-h-[1.25rem] text-sm font-semibold ${status ? status.tone : ""}`} role="status" aria-live="polite">
        {status ? status.text(message) : ""}
        {suggestion && suggestion !== value && (state === "taken" || state === "reserved" || state === "invalid") && onUseSuggestion && (
          <>
            {" "}
            <button type="button" className="font-semibold text-qm-primary underline" onClick={() => onUseSuggestion(suggestion)}>Use {suggestion}</button>
          </>
        )}
      </p>
    </div>
  );
};
export default SlugField;
