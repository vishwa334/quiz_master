import React from "react";

/**
 * A faint, repeated, tilted label over the whole exam window: who is taking it and which attempt. It does not stop a
 * screenshot, but any picture of the questions carries the student's name. It never catches a click.
 */
const ExamWatermark = ({ name, username, attemptId, rows = 7, cols = 4 }) => {
  const label = [name, username && `(${username})`, attemptId != null && `#${attemptId}`].filter(Boolean).join(" ");
  const cells = Array.from({ length: rows * cols });
  return (
    <div
      aria-hidden="true"
      data-testid="exam-watermark"
      className="pointer-events-none fixed inset-0 z-40 select-none overflow-hidden"
    >
      <div className="absolute -inset-[30%] grid -rotate-[24deg] content-around justify-around gap-x-12 gap-y-16" style={{ gridTemplateColumns: `repeat(${cols}, max-content)` }}>
        {cells.map((_, i) => (
          <span key={i} className="whitespace-nowrap font-heading text-lg font-bold text-slate-900 opacity-[0.07]">{label}</span>
        ))}
      </div>
    </div>
  );
};
export default ExamWatermark;
