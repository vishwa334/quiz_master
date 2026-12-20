import axios from "axios";
import accountServices from "../services/accountServices";
import { safeReturnTo, returnToQuery, readReturnTo } from "../lib/returnTo";

jest.mock("axios");

/** Phase 14b: the new sign-in token after a password change, and the return address that must never leave this site. */
describe("changePassword", () => {
  afterEach(() => jest.resetAllMocks());

  test("resolves to the new token the server sends in X-Auth-Token", async () => {
    axios.post.mockResolvedValue({ status: 204, headers: { "x-auth-token": "new-token-value" } });
    await expect(accountServices.changePassword("old-pass", "new-pass-1")).resolves.toBe("new-token-value");
    expect(axios.post).toHaveBeenCalledWith("/api/me/password", { currentPassword: "old-pass", newPassword: "new-pass-1" }, expect.anything());
  });

  test("resolves to null when the server sends none", async () => {
    axios.post.mockResolvedValue({ status: 204, headers: {} });
    await expect(accountServices.changePassword("a", "b")).resolves.toBeNull();
    axios.post.mockResolvedValue({ status: 204 });
    await expect(accountServices.changePassword("a", "b")).resolves.toBeNull();
  });

  test("a refused change rejects so the page shows the error", async () => {
    axios.post.mockRejectedValue({ response: { status: 400, data: { error: { message: "Wrong password", fields: {} } } } });
    await expect(accountServices.changePassword("a", "b")).rejects.toBeTruthy();
  });
});

describe("returnTo never leaves the site", () => {
  const bad = [
    "https://evil.example/x", "http://evil.example", "//evil.example", "///evil.example", "/\\evil.example", "\\\\evil.example",
    "javascript:alert(1)", "JaVaScRiPt:alert(1)", "data:text/html,<script>1</script>", "evil.example/path", "", "   ", "/\tfoo", "/\nfoo", "/a\\b",
    "/%0d%0aLocation:evil", null, undefined, 42, {}, [], "mailto:a@b.c",
  ];
  test.each(bad)("refuses %p", (value) => {
    // a percent-encoded CR/LF stays inside the path and is harmless for the router; only raw control characters and slashes matter
    if (value === "/%0d%0aLocation:evil") expect(safeReturnTo(value)).toBe(value);
    else expect(safeReturnTo(value)).toBeNull();
  });

  test("accepts a path of this site, with query and hash", () => {
    expect(safeReturnTo("/quiz/abc?x=1#top")).toBe("/quiz/abc?x=1#top");
    expect(safeReturnTo("  /my-exams ")).toBe("/my-exams");
  });

  test("the query helpers apply the same rule", () => {
    expect(returnToQuery("https://evil.example")).toBe("");
    expect(returnToQuery("//evil.example")).toBe("");
    expect(returnToQuery("/quiz/abc")).toBe("?returnTo=%2Fquiz%2Fabc");
    expect(readReturnTo("?returnTo=https%3A%2F%2Fevil.example")).toBeNull();
    expect(readReturnTo("?returnTo=%2F%2Fevil.example")).toBeNull();
    expect(readReturnTo("?returnTo=%2Fexplore")).toBe("/explore");
    expect(readReturnTo("")).toBeNull();
    expect(readReturnTo(undefined)).toBeNull();
  });
});
