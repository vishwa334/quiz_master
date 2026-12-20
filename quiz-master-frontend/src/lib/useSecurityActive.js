import { useEffect, useState } from "react";
import { isActive, subscribe } from "../security/hooks";

/** True only while the server's security layer is on AND this browser verified its key set. Never makes a request itself. */
export default function useSecurityActive() {
  const [active, setActive] = useState(isActive());
  useEffect(() => {
    setActive(isActive());
    return subscribe(setActive);
  }, []);
  return active;
}
