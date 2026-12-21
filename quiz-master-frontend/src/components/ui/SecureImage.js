import React, { useEffect, useState } from "react";
import learningServices from "../../services/learningServices";

/** Covers of college-only and department-only learning content are served only to people who may see them (they need the login token). */
export const isProtectedCover = (src) => typeof src === "string" && /^\/api\/learning\/items\/\d+\/cover(\?|$)/.test(src);

/**
 * An image tag that also works for protected covers: those are fetched as a file with the login token and shown through a temporary
 * address that is released when the image goes away. Every other address is used as it is.
 */
const SecureImage = ({ src, alt = "", fallback = null, ...rest }) => {
  const protectedSrc = isProtectedCover(src);
  const [shown, setShown] = useState(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    setFailed(false);
    if (!protectedSrc) { setShown(null); return undefined; }
    let live = true;
    let url = null;
    setShown(null);
    learningServices
      .coverBlob(src)
      .then((blob) => {
        if (!live) return;
        url = URL.createObjectURL(blob);
        setShown(url);
      })
      .catch(() => live && setFailed(true));
    return () => {
      live = false;
      if (url) URL.revokeObjectURL(url);
    };
  }, [src, protectedSrc]);

  if (!src) return fallback;
  if (!protectedSrc) return <img src={src} alt={alt} {...rest} />;
  if (failed || !shown) return fallback;
  return <img src={shown} alt={alt} {...rest} />;
};
export default SecureImage;
