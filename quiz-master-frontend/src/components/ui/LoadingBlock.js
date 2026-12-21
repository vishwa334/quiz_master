import React from "react";

/** Standard loading / error block for a page section. */
const LoadingBlock = ({ loading, error, onRetry, children }) => {
  if (loading) return <p role="status" className="py-qm-6 text-center text-qm-muted-text">Loading...</p>;
  if (error) {
    return (
      <div role="alert" className="rounded-qm border border-red-200 bg-red-50 p-qm-4 text-red-900">
        <p className="font-semibold">{error}</p>
        {onRetry && <button type="button" onClick={onRetry} className="mt-2 font-semibold underline">Try again</button>}
      </div>
    );
  }
  return children;
};
export default LoadingBlock;
