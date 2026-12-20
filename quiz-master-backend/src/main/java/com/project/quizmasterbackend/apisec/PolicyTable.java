package com.project.quizmasterbackend.apisec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The route policy of qm-sec/1 (spec 12.4): which request and response mode each route has, and in which group. The table is ordered and the
 * first match wins. Pattern grammar: segments split on "/"; a literal segment matches exactly (case-sensitive); "*" matches one non-empty segment;
 * "**" (last segment only) matches zero or more segments; method "*" matches any method.
 *
 * <p>The table is written here as data (one entry per method and pattern, the "rows" of spec 12.4 are numbered in the comments). Rows 5 and 34 list
 * the exact file routes found in the controllers of Phase 16.4. It is published inside the signed key set (only while the switch is on); nothing in
 * this class reads a request, so with the switch off it changes nothing.
 */
public final class PolicyTable {

    public static final String NONE = "NONE";
    public static final String SIGN = "SIGN";
    public static final String ES = "ENCRYPT_SIGN";

    /** One routed entry; the JSON of the key set uses the short field names of the spec (m, p, req, res, g, idem). */
    public record Entry(String m, String p, String req, String res, int g, boolean idem) {
        public Map<String, Object> toJson() {
            Map<String, Object> j = new LinkedHashMap<>();
            j.put("m", m);
            j.put("p", p);
            j.put("req", req);
            j.put("res", res);
            j.put("g", g);
            j.put("idem", idem);
            return j;
        }
    }

    private static final List<Entry> BASE = new ArrayList<>();

    private static void row(String methods, String patterns, String req, String res, int g, boolean idem) {
        for (String m : methods.split(",")) {
            for (String p : patterns.split(" ")) BASE.add(new Entry(m.trim(), p, req, res, g, idem));
        }
    }

    static {
        // ---- Excluded (group 3) and the security endpoints
        row("*", "/api/login /api/register /api/auth/forgot-password /api/auth/reset-password /api/auth/verify-email", NONE, NONE, 3, false);           // 1
        row("POST", "/api/payments/stripe/webhook", NONE, NONE, 3, false);                                                                            // 2
        row("*", "/api/public/**", NONE, NONE, 3, false);                                                                                              // 3
        row("GET", "/api/learning/items/*/download /api/learning/items/*/cover /api/categories/tree", NONE, NONE, 3, false);                          // 4
        // 5: downloads the browser opens as files (exact routes of the controllers: ExportController, ReportController, OrgImportController, OrgResultsController)
        row("GET", "/api/exports/*/download /api/reports/*/export /api/org/imports/template /api/org/imports/*/errors.csv /api/org/quizzes/*/results.csv", NONE, NONE, 3, false);
        row("GET", "/api/security/keys", NONE, SIGN, 3, false);                                                                                        // 6
        row("GET", "/api/security/time", NONE, NONE, 3, false);                                                                                        // 6
        row("POST", "/api/security/devices/challenges /api/security/devices", NONE, NONE, 3, false);                                                   // 7
        row("GET,DELETE", "/api/security/devices /api/security/devices/*", NONE, NONE, 3, false);                                                      // 8
        row("POST", "/api/security/devices/*/activate /api/security/devices/*/rotate", SIGN, SIGN, 2, false);                                          // 9
        // ---- Group 1 (encrypt and sign)
        row("POST", "/api/attempts", ES, ES, 1, false);                                                                                                // 10
        row("GET", "/api/attempts/*", SIGN, ES, 1, false);                                                                                             // 11
        row("PUT", "/api/attempts/*/answers/* /api/attempts/*/answers", ES, ES, 1, false);                                                            // 12 (autosave switch)
        row("POST", "/api/attempts/*/events", ES, ES, 1, false);                                                                                       // 13 (autosave switch)
        row("POST", "/api/attempts/*/submit", ES, ES, 1, true);                                                                                        // 14
        row("GET", "/api/me/attempts /api/attempts/*/result-card /api/attempts/*/review /api/me/certificates", SIGN, ES, 1, false);                    // 15
        row("GET", "/api/attempts/*/result-card.pdf /api/certificates/* /api/payments/*/receipt.pdf /api/admin/payments/export.csv", SIGN, NONE, 1, false); // 16
        row("POST", "/api/quizResult/submit", ES, ES, 1, true);                                                                                        // 17
        row("GET", "/api/quizResult/ /api/quizResult/all", SIGN, ES, 1, false);                                                                        // 18
        row("GET", "/api/me", SIGN, ES, 1, false);                                                                                                     // 19
        row("POST", "/api/me/password /api/me/email /api/me/memberships", ES, ES, 1, false);                                                           // 20
        row("POST", "/api/quizzes/*/checkout", ES, ES, 1, true);                                                                                       // 21
        row("POST", "/api/payments/demo/*/complete", ES, ES, 1, false);                                                                                // 22
        row("POST", "/api/payments/*/refund-requests", ES, ES, 1, true);                                                                               // 23
        row("GET", "/api/payments/* /api/me/payments", SIGN, ES, 1, false);                                                                            // 24
        row("*", "/api/creator/earnings/summary /api/creator/earnings /api/creator/payout-account /api/creator/payout-account/onboarding-link", ES, ES, 1, false); // 25
        row("POST", "/api/admin/payments/*/refund", ES, ES, 1, true);                                                                                  // 26
        row("*", "/api/admin/payments /api/admin/payments/* /api/admin/refunds /api/admin/refunds/*/approve /api/admin/refunds/*/reject /api/admin/finance/summary /api/admin/settlements /api/admin/commission/**", ES, ES, 1, false); // 27
        row("*", "/api/admin/emails /api/admin/emails/** /api/admin/dev-mailbox /api/admin/dev-mailbox/*", ES, ES, 1, false);                         // 28
        row("*", "/api/admin/platform-settings", ES, ES, 1, false);                                                                                    // 29
        row("POST", "/api/org/imports", ES, ES, 1, false);                                                                                             // 30
        row("POST", "/api/org/imports/*/credentials-ticket", ES, ES, 1, false);                                                                        // 31
        row("GET", "/api/org/imports/*/credentials.csv", SIGN, NONE, 1, false);                                                                        // 32
        // ---- Group 2 (sign only)
        row("POST", "/api/org/imports/*/commit /api/org/members/bulk", SIGN, SIGN, 2, true);                                                           // 33
        // 34: other file answers of group 2 (question bank CSV and its templates; the request is sealed, the file is not; nothing here may be ENCRYPT_SIGN)
        row("GET", "/api/org/questions/export.csv /api/org/questions/import/template /api/org/questions/import/*/errors.csv", SIGN, NONE, 2, false);
        row("*", "/api/**", SIGN, SIGN, 2, false);                                                                                                     // 35
        row("*", "/**", NONE, NONE, 3, false);                                                                                                         // 36 (anything not under /api/)
    }

    private PolicyTable() {
    }

    /** The full table; with {@code autosaveSignOnly} the autosave routes (rows 12 and 13) become SIGN/SIGN (spec 12.1, decision Q4 fallback). */
    public static List<Entry> entries(boolean autosaveSignOnly) {
        if (!autosaveSignOnly) return List.copyOf(BASE);
        List<Entry> out = new ArrayList<>(BASE.size());
        for (Entry e : BASE) out.add(isAutosave(e) ? new Entry(e.m(), e.p(), SIGN, SIGN, e.g(), e.idem()) : e);
        return out;
    }

    /** The table as the JSON objects of the key set (spec 8.1). */
    public static List<Map<String, Object>> json(boolean autosaveSignOnly) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Entry e : entries(autosaveSignOnly)) out.add(e.toJson());
        return out;
    }

    private static boolean isAutosave(Entry e) {
        return (e.m().equals("PUT") && (e.p().equals("/api/attempts/*/answers/*") || e.p().equals("/api/attempts/*/answers")))
                || (e.m().equals("POST") && e.p().equals("/api/attempts/*/events"));
    }

    /** First match for a method and a canonical path (see {@link Canonicalizer#path}). Always finds one: the last entry matches everything. */
    public static Optional<Entry> match(String method, String canonicalPath, boolean autosaveSignOnly) {
        for (Entry e : entries(autosaveSignOnly)) {
            if ((e.m().equals("*") || e.m().equals(method)) && matches(e.p(), canonicalPath)) return Optional.of(e);
        }
        return Optional.empty();
    }

    /** Pattern grammar of spec 12.4. A trailing slash of the path must be in the pattern too ("/api/quizResult/"). */
    static boolean matches(String pattern, String path) {
        String[] pat = pattern.substring(1).split("/", -1);
        String[] seg = path.substring(1).split("/", -1);
        for (int i = 0; i < pat.length; i++) {
            if (pat[i].equals("**")) return i == pat.length - 1;          // zero or more segments, last position only
            if (i >= seg.length) return false;
            if (pat[i].equals("*")) {
                if (seg[i].isEmpty()) return false;
            } else if (!pat[i].equals(seg[i])) {
                return false;
            }
        }
        return pat.length == seg.length;
    }
}
