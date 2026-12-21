import React, { useEffect, useRef, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import PublicLayout from "./public/PublicLayout";
import Card from "../components/ui/Card";
import recoveryServices from "../services/recoveryServices";
import { isLoggedIn, updateSession } from "../lib/session";

/** Public: confirm the email address with the token from the email link. If the person is signed in, the banner goes away. */
const VerifyEmailPage = () => {
  const token = new URLSearchParams(useLocation().search).get("token") || "";
  const [state, setState] = useState(token ? "WORKING" : "INVALID");
  const [message, setMessage] = useState("");
  const started = useRef(false);

  useEffect(() => {
    if (!token || started.current) return;
    started.current = true;
    recoveryServices
      .verifyEmail(token)
      .then(() => {
        if (isLoggedIn()) updateSession({ emailVerified: true });
        setState("DONE");
      })
      .catch((err) => {
        const api = (err && err.api) || {};
        if (api.code === "TOKEN_INVALID" || !api.status) setState("INVALID");
        else {
          setMessage(api.status === 429 ? "Too many attempts. Please wait a minute and try the link again." : api.message);
          setState("ERROR");
        }
      });
  }, [token]);

  return (
    <PublicLayout title="Verify email" description="Confirm your Quiz Master email address." narrow>
      <Card>
        <h1 className="text-2xl font-bold">Verify your email</h1>
        {state === "WORKING" && <p role="status" className="mt-qm-4 text-qm-muted-text">Checking your link...</p>}
        {state === "DONE" && (
          <div role="status" className="mt-qm-4">
            <p className="rounded-qm bg-green-50 px-qm-4 py-qm-3 font-semibold text-green-900">Your email address is verified. Thank you.</p>
            <p className="mt-qm-4"><Link to={isLoggedIn() ? "/profile" : "/login"} className="font-semibold text-qm-primary">{isLoggedIn() ? "Go to my profile" : "Log in"}</Link></p>
          </div>
        )}
        {state === "INVALID" && (
          <div className="mt-qm-4">
            <p role="alert" className="rounded-qm bg-red-50 px-qm-4 py-qm-3 font-semibold text-red-900">This link is not valid any more. It may have expired or already been used.</p>
            <p className="mt-qm-4 text-sm text-qm-muted-text">Log in and use "Resend link" in the yellow bar to get a new one.</p>
            <p className="mt-qm-2"><Link to="/login" className="font-semibold text-qm-primary">Log in</Link></p>
          </div>
        )}
        {state === "ERROR" && <p role="alert" className="mt-qm-4 font-semibold text-qm-danger">{message || "Could not verify your email. Please try again."}</p>}
      </Card>
    </PublicLayout>
  );
};
export default VerifyEmailPage;
