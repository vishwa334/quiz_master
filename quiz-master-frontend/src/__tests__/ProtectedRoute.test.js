import React from "react";
import { screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { render } from "@testing-library/react";
import ProtectedRoute from "../components/ui/ProtectedRoute";
import { setSession } from "../testUtils";

beforeEach(() => localStorage.clear());

const app = (path) =>
  render(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/login" element={<p>login page</p>} />
        <Route path="/profile" element={<p>member home</p>} />
        <Route path="/change-password" element={<ProtectedRoute><p>change password</p></ProtectedRoute>} />
        <Route path="/adminProfile" element={<ProtectedRoute roles={["ADMIN"]}><p>admin home</p></ProtectedRoute>} />
        <Route path="/secret" element={<ProtectedRoute><p>secret</p></ProtectedRoute>} />
      </Routes>
    </MemoryRouter>
  );

test("redirects to login when logged out", () => {
  app("/secret");
  expect(screen.getByText("login page")).toBeInTheDocument();
});

test("lets a logged-in person through", () => {
  setSession();
  app("/secret");
  expect(screen.getByText("secret")).toBeInTheDocument();
});

test("sends a non-admin away from an admin route", () => {
  setSession({ roles: ["USER"] });
  app("/adminProfile");
  expect(screen.getByText("member home")).toBeInTheDocument();
});

test("admin may open an admin route", () => {
  setSession({ roles: ["ADMIN"] });
  app("/adminProfile");
  expect(screen.getByText("admin home")).toBeInTheDocument();
});

test("forces the password change page first", () => {
  setSession({ mustChangePassword: true });
  app("/secret");
  expect(screen.getByText("change password")).toBeInTheDocument();
});
