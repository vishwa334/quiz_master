import React, { useEffect, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { useDispatch, useSelector } from "react-redux";
import PublicLayout from "./public/PublicLayout";
import Card from "../components/ui/Card";
import Button from "../components/ui/Button";
import FormField from "../components/ui/FormField";
import PasswordField from "../components/ui/PasswordField";
import { login } from "../actions/authActions";
import * as authConstants from "../constants/authConstants";
import { readReturnTo, returnToQuery } from "../lib/returnTo";
import { dashboardPath, getActiveOrganisationId, getMemberships, getMustChangePassword, getUser, isLoggedIn, isPlatformAdmin, switchableMemberships } from "../lib/session";

const LoginPage = () => {
  const [username, setUsername] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const dispatch = useDispatch();
  const navigate = useNavigate();
  const location = useLocation();
  const loading = useSelector((state) => state.loginReducer.loading);
  const returnTo = readReturnTo(location.search);
  const from = (location.state && location.state.from) || returnTo;

  const goAfterLogin = (user, mustChange) => {
    if (mustChange) return navigate("/change-password", { replace: true });
    // Two or more workspaces and none active yet: let the person pick one.
    const active = getActiveOrganisationId();
    if (!isPlatformAdmin(user) && (active === null || active === undefined) && switchableMemberships(getMemberships()).length >= 2) {
      return navigate("/choose-workspace", { replace: true, state: { from } });
    }
    return navigate(from || dashboardPath(user), { replace: true });
  };

  useEffect(() => {
    if (isLoggedIn()) goAfterLogin(getUser(), getMustChangePassword());
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const submit = (e) => {
    e.preventDefault();
    setError("");
    login(dispatch, username.trim(), password).then((action) => {
      if (action.type === authConstants.USER_LOGIN_SUCCESS) {
        goAfterLogin(action.payload, action.session && action.session.mustChangePassword);
      } else {
        setError("Wrong username, email or password. Please check and try again.");
      }
    });
  };

  return (
    <PublicLayout title="Log in" description="Log in to Quiz Master." narrow>
      <Card>
        <h1 className="text-2xl font-bold">Log in</h1>
        <p className="mt-1 text-qm-muted-text">Use your username or your email address.</p>
        <form onSubmit={submit} className="mt-qm-6">
          <FormField label="Username or email" required autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} />
          <PasswordField label="Password" required autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} />
          {error && <p role="alert" className="mb-qm-4 rounded-qm bg-red-50 px-qm-4 py-qm-3 font-semibold text-red-900">{error}</p>}
          <Button type="submit" loading={loading} className="w-full">Log in</Button>
        </form>
        <p className="mt-qm-4 text-sm"><Link to="/forgot-password" className="font-semibold text-qm-primary">Forgot your password?</Link></p>
        <p className="mt-qm-6 text-sm text-qm-muted-text">
          New here? <Link to={`/register${returnToQuery(returnTo)}`} state={location.state} className="font-semibold text-qm-primary">Create an account</Link>
          {" "}or <Link to="/college-registration" className="font-semibold text-qm-primary">register your college</Link>.
        </p>
      </Card>
    </PublicLayout>
  );
};

export default LoginPage;
