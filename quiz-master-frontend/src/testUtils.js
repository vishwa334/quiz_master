import React from "react";
import { render } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import { Provider } from "react-redux";
import store from "./store";

export const renderAt = (ui, path = "/") =>
  render(
    <Provider store={store}>
      <MemoryRouter initialEntries={[path]}>{ui}</MemoryRouter>
    </Provider>
  );

export const setSession = ({ roles = ["USER"], memberships = [], activeOrganisationId = null, mustChangePassword = false } = {}) => {
  localStorage.setItem("user", JSON.stringify({ userId: 1, firstName: "Asha", lastName: "Rao", username: "asha", email: "asha@example.com", roles: roles.map((r) => ({ roleName: r })) }));
  localStorage.setItem("jwtToken", JSON.stringify("tok"));
  localStorage.setItem("memberships", JSON.stringify(memberships));
  localStorage.setItem("activeOrganisationId", JSON.stringify(activeOrganisationId));
  localStorage.setItem("mustChangePassword", JSON.stringify(mustChangePassword));
};

export const membership = (organisationId, name, role = "TEACHER") => ({
  membershipId: organisationId, organisationId, organisationName: name, organisationStatus: "ACTIVE", role, status: "ACTIVE", registrationNo: null, departments: [],
});
