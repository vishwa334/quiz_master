import React, { useMemo } from "react";
import QRCode from "qrcode";

/** QR code of `value` drawn as SVG squares (no innerHTML, prints sharply). */
const QrCode = ({ value, size = 112, label = "QR code to verify this result" }) => {
  const cells = useMemo(() => {
    try {
      const q = QRCode.create(value, { errorCorrectionLevel: "M" });
      const n = q.modules.size;
      const out = [];
      for (let y = 0; y < n; y++) for (let x = 0; x < n; x++) if (q.modules.get(x, y)) out.push([x, y]);
      return { n, out };
    } catch (e) {
      return null;
    }
  }, [value]);
  if (!cells) return null;
  const pad = 2;
  const total = cells.n + pad * 2;
  return (
    <svg role="img" aria-label={label} width={size} height={size} viewBox={`0 0 ${total} ${total}`} shapeRendering="crispEdges" className="shrink-0 bg-white">
      <rect width={total} height={total} fill="#fff" />
      {cells.out.map(([x, y]) => <rect key={`${x}-${y}`} x={x + pad} y={y + pad} width="1" height="1" fill="#000" />)}
    </svg>
  );
};
export default QrCode;
