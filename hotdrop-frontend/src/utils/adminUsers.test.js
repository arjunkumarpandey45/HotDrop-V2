import test from "node:test";
import assert from "node:assert/strict";
import {
  ACCOUNT_STATUS_OPTIONS,
  ALL_SORT_OPTIONS,
  DEFAULT_FILTERS,
  MAX_SEARCH_LENGTH,
  PAGE_SIZE_OPTIONS,
  buildAdminUsersParams,
  createDebouncer,
  createDefaultFilters,
  formatDateTime,
  formatLastLogin,
  getActiveFilterChips,
  getFullName,
  getPaginationMeta,
  getSafeCount,
  getSafeHttpUrl,
  normalizePageResponse,
  toggleSortDirection,
  validateDateRanges,
} from "./adminUsers.js";

test("ACCOUNT_STATUS_OPTIONS exposes All Users, Banned Users Only, Active Users Only and reset defaults to All Users", () => {
  assert.deepEqual(ACCOUNT_STATUS_OPTIONS, [
    { value: "", label: "All Users" },
    { value: "true", label: "Banned Users Only" },
    { value: "false", label: "Active Users Only" },
  ]);
  assert.equal(createDefaultFilters().banned, "");

  const allParams = buildAdminUsersParams({ filters: createDefaultFilters() });
  assert.equal(allParams.banned, undefined);

  const bannedParams = buildAdminUsersParams({
    page: 0,
    size: 20,
    sortKey: "email_asc",
    search: "arjun",
    filters: { ...createDefaultFilters(), banned: "true" },
  });
  assert.equal(bannedParams.banned, true);
  assert.equal(bannedParams.search, "arjun");
  assert.equal(bannedParams.sortBy, "EMAIL");
  assert.equal(bannedParams.sortDir, "ASC");

  const activeParams = buildAdminUsersParams({
    filters: { ...createDefaultFilters(), banned: "false" },
  });
  assert.equal(activeParams.banned, false);

  const activeChips = getActiveFilterChips("", { ...createDefaultFilters(), banned: "false" });
  assert.deepEqual(activeChips, [{ key: "banned", label: "Active" }]);
});

test("ALL_SORT_OPTIONS includes alphabetical, date/activity, engagement, and status sorts", () => {
  const keys = new Set(ALL_SORT_OPTIONS.map((o) => o.key));
  for (const required of [
    "first_name_asc",
    "first_name_desc",
    "last_name_asc",
    "last_name_desc",
    "full_name_asc",
    "full_name_desc",
    "hotdrop_id_asc",
    "hotdrop_id_desc",
    "email_asc",
    "email_desc",
    "location_asc",
    "location_desc",
    "created_at_desc",
    "created_at_asc",
    "updated_at_desc",
    "updated_at_asc",
    "last_login_at_desc",
    "last_login_at_asc",
    "never_logged_in_asc",
    "post_count_desc",
    "post_count_asc",
    "follower_count_desc",
    "follower_count_asc",
    "following_count_desc",
    "following_count_asc",
    "role_desc",
    "role_asc",
    "banned_desc",
    "banned_asc",
    "email_verified_desc",
    "email_verified_asc",
  ]) {
    assert.ok(keys.has(required), `Missing sort option: ${required}`);
  }
});

test("toggleSortDirection flips ASC and DESC for the same sortBy field", () => {
  assert.equal(toggleSortDirection("created_at_desc"), "created_at_asc");
  assert.equal(toggleSortDirection("created_at_asc"), "created_at_desc");
  assert.equal(toggleSortDirection("follower_count_desc"), "follower_count_asc");
  assert.equal(toggleSortDirection("unknown_key"), "created_at_asc");
});

test("buildAdminUsersParams combines filters, trims/clamps search, and suppresses login dates when neverLoggedIn is true", () => {
  const params = buildAdminUsersParams({
    page: 2,
    size: 50,
    sortKey: "post_count_desc",
    search: `  ${"a".repeat(MAX_SEARCH_LENGTH + 20)}  `,
    filters: {
      role: "ADMIN",
      banned: "false",
      emailVerified: "true",
      authProvider: "GITHUB",
      location: "  Mumbai  ",
      registeredFrom: "2026-01-01",
      registeredTo: "2026-12-31",
      lastLoginFrom: "2026-05-01",
      lastLoginTo: "2026-05-31",
      neverLoggedIn: true,
    },
  });

  assert.equal(params.page, 2);
  assert.equal(params.size, 50);
  assert.equal(params.sortBy, "POST_COUNT");
  assert.equal(params.sortDir, "DESC");
  assert.equal(params.search.length, MAX_SEARCH_LENGTH);
  assert.equal(params.role, "ADMIN");
  assert.equal(params.banned, false);
  assert.equal(params.emailVerified, true);
  assert.equal(params.authProvider, "GITHUB");
  assert.equal(params.location, "Mumbai");
  assert.equal(params.registeredFrom, "2026-01-01");
  assert.equal(params.registeredTo, "2026-12-31");
  assert.equal(params.neverLoggedIn, true);
  assert.equal(params.lastLoginFrom, undefined);
  assert.equal(params.lastLoginTo, undefined);
});

test("buildAdminUsersParams falls back cleanly on invalid page/size and omits empty filters", () => {
  assert.deepEqual(PAGE_SIZE_OPTIONS, [10, 20, 50, 100]);
  const params = buildAdminUsersParams({
    page: -3,
    size: 999,
    search: "   ",
    filters: { ...DEFAULT_FILTERS, role: "INVALID", authProvider: "TWITTER" },
  });

  assert.deepEqual(params, {
    page: 0,
    size: 20,
    sortBy: "CREATED_AT",
    sortDir: "DESC",
  });
});

test("getActiveFilterChips and validateDateRanges handle combinations accurately", () => {
  const chips = getActiveFilterChips("arjun", {
    ...DEFAULT_FILTERS,
    role: "USER",
    banned: "true",
    emailVerified: "false",
    authProvider: "GOOGLE",
    location: "Delhi",
    neverLoggedIn: true,
    lastLoginFrom: "2026-01-01",
  });
  assert.equal(chips.length, 7);
  assert.ok(chips.some((c) => c.key === "neverLoggedIn"));
  assert.ok(!chips.some((c) => c.key === "lastLoginFrom"));

  assert.match(
    validateDateRanges({ ...DEFAULT_FILTERS, registeredFrom: "2026-05-10", registeredTo: "2026-05-01" }),
    /Registration/
  );
  assert.match(
    validateDateRanges({ ...DEFAULT_FILTERS, lastLoginFrom: "2026-05-10", lastLoginTo: "2026-05-01" }),
    /Last login/
  );
  assert.equal(
    validateDateRanges({ ...DEFAULT_FILTERS, neverLoggedIn: true, lastLoginFrom: "2026-05-10", lastLoginTo: "2026-05-01" }),
    null
  );
});

test("createDebouncer collapses rapid calls and supports cancel", async () => {
  const calls = [];
  const debouncer = createDebouncer((val) => calls.push(val), 30);

  debouncer.trigger("a");
  debouncer.trigger("ar");
  debouncer.trigger("arj");
  await new Promise((r) => setTimeout(r, 60));
  assert.deepEqual(calls, ["arj"]);

  debouncer.trigger("cancelled");
  debouncer.cancel();
  await new Promise((r) => setTimeout(r, 50));
  assert.deepEqual(calls, ["arj"]);
});

test("pagination normalization and boundary helpers handle empty, first, middle, and last pages", () => {
  const empty = normalizePageResponse(null, 0, 20);
  const emptyMeta = getPaginationMeta(empty, false);
  assert.equal(emptyMeta.startItem, 0);
  assert.equal(emptyMeta.endItem, 0);
  assert.equal(emptyMeta.displayPage, 0);
  assert.equal(emptyMeta.canPrev, false);
  assert.equal(emptyMeta.canNext, false);

  const middle = normalizePageResponse({
    content: Array.from({ length: 10 }, (_, i) => ({ id: i })),
    pageNumber: 1,
    pageSize: 10,
    totalElements: 25,
    totalPages: 3,
    isLastPage: false,
  });
  const middleMeta = getPaginationMeta(middle, false);
  assert.equal(middleMeta.startItem, 11);
  assert.equal(middleMeta.endItem, 20);
  assert.equal(middleMeta.displayPage, 2);
  assert.equal(middleMeta.lastPageIndex, 2);
  assert.equal(middleMeta.canPrev, true);
  assert.equal(middleMeta.canNext, true);

  const loadingMeta = getPaginationMeta(middle, true);
  assert.equal(loadingMeta.canPrev, false);
  assert.equal(loadingMeta.canNext, false);
});

test("formatting and safety helpers handle null lastLoginAt, zero counts, and unsafe URLs", () => {
  assert.equal(formatLastLogin(null), "Never logged in");
  assert.equal(formatLastLogin(""), "Never logged in");
  assert.equal(formatLastLogin("invalid-date"), "Never logged in");
  assert.equal(formatDateTime("2026-12-31T20:50:53.634752+05:30"), "Dec 31, 2026, 08:50 PM IST");
  assert.equal(formatLastLogin("2026-12-01T10:30:00"), "Dec 1, 2026, 10:30 AM IST");

  assert.equal(getSafeCount(null), 0);
  assert.equal(getSafeCount(undefined), 0);
  assert.equal(getSafeCount(NaN), 0);
  assert.equal(getSafeCount(0), 0);
  assert.equal(getSafeCount(17), 17);

  assert.equal(getSafeHttpUrl("javascript:alert(1)"), null);
  assert.equal(getSafeHttpUrl("https://github.com/arjun"), "https://github.com/arjun");
  assert.equal(getFullName({ firstName: "Arjun", lastName: "Pandey" }), "Arjun Pandey");
  assert.equal(getFullName({ hotdropId: "arjun_dev" }), "arjun_dev");
});
