import test from "node:test";
import assert from "node:assert/strict";
import {
  IST_TIMEZONE,
  compareServerDatesDesc,
  formatDateIST,
  formatDateTimeIST,
  formatMonthYearIST,
  formatNotificationTime,
  formatRelativeTime,
  formatShortDateTimeIST,
  parseServerDate,
} from "./dateUtils.js";

test("parseServerDate parses UTC, +05:30, bare IST, SQL-space IST, date-only IST, array IST, and epoch timestamps accurately", () => {
  assert.equal(IST_TIMEZONE, "Asia/Kolkata");

  // 8:50:53.634 PM IST == 3:20:53.634 PM UTC
  const expectedMs = Date.UTC(2026, 11, 31, 15, 20, 53, 634);
  assert.equal(parseServerDate("2026-12-31T15:20:53.634752Z")?.getTime(), expectedMs);
  assert.equal(parseServerDate("2026-12-31T20:50:53.634752+05:30")?.getTime(), expectedMs);
  assert.equal(parseServerDate("2026-12-31T20:50:53.634752+0530")?.getTime(), expectedMs);
  assert.equal(parseServerDate("2026-12-31T20:50:53.634752")?.getTime(), expectedMs);
  assert.equal(parseServerDate("2026-12-31 20:50:53.634752")?.getTime(), expectedMs);
  assert.equal(parseServerDate([2026, 12, 31, 20, 50, 53, 634752000])?.getTime(), expectedMs);
  assert.equal(parseServerDate(expectedMs)?.getTime(), expectedMs);
  assert.equal(parseServerDate(new Date(expectedMs))?.getTime(), expectedMs);
  assert.equal(parseServerDate("2026-12-31")?.getTime(), Date.UTC(2026, 11, 30, 18, 30, 0, 0));

  assert.equal(parseServerDate(null), null);
  assert.equal(parseServerDate(undefined), null);
  assert.equal(parseServerDate(""), null);
  assert.equal(parseServerDate("   "), null);
  assert.equal(parseServerDate("not-a-date"), null);
  assert.equal(parseServerDate(NaN), null);
  assert.equal(parseServerDate([2026, 12]), null);
});

test("IST formatters display 8:50 PM IST without double conversion across wire formats", () => {
  assert.equal(formatDateTimeIST("2026-12-31T20:50:53.634752+05:30", "—", { includeZone: true }), "Dec 31, 2026, 08:50 PM IST");
  assert.equal(formatDateTimeIST("2026-12-31T20:50:53.634752", "—", { includeZone: true }), "Dec 31, 2026, 08:50 PM IST");
  assert.equal(formatDateTimeIST([2026, 12, 31, 20, 50, 53, 634752000], "—", { includeZone: true }), "Dec 31, 2026, 08:50 PM IST");
  assert.equal(formatDateTimeIST("2026-12-31T15:20:53.634752Z", "—", { includeZone: true }), "Dec 31, 2026, 08:50 PM IST");
  assert.equal(formatShortDateTimeIST("2026-12-31T20:50:53+05:30"), "Dec 31, 08:50 PM");

  // Midnight rollover check: 2026-12-31T01:30:00+05:30 stays Dec 31, and 2026-12-30T20:00:00Z becomes Dec 31 01:30 AM IST
  assert.equal(formatDateTimeIST("2026-12-31T01:30:00+05:30", "—", { includeZone: true }), "Dec 31, 2026, 01:30 AM IST");
  assert.equal(formatDateTimeIST("2026-12-30T20:00:00Z", "—", { includeZone: true }), "Dec 31, 2026, 01:30 AM IST");
  assert.equal(formatDateIST("2026-12-31T01:30:00"), "Dec 31, 2026");
  assert.equal(formatMonthYearIST("2027-01-01T01:30:00"), "Jan 2027");

  // Null/invalid fallbacks
  assert.equal(formatDateTimeIST(null), "—");
  assert.equal(formatDateIST(undefined), "—");
  assert.equal(formatMonthYearIST("invalid", null), null);
  assert.equal(formatShortDateTimeIST("", "just now"), "just now");
});

test("relative time and notification time handle recent, past, future skew, and missing values", () => {
  const now = Date.now();
  assert.equal(formatRelativeTime(null, "recently"), "recently");
  assert.equal(formatRelativeTime(new Date(now - 20_000).toISOString()), "just now");
  assert.equal(formatRelativeTime(new Date(now + 15_000).toISOString()), "just now");
  assert.match(formatRelativeTime(new Date(now - 5 * 60_000).toISOString()), /5 minutes ago/);

  assert.equal(formatNotificationTime(null), "just now");
  assert.equal(formatNotificationTime(new Date(now - 10_000).toISOString()), "just now");
  assert.equal(formatNotificationTime(new Date(now - 5 * 60_000).toISOString()), "5m");
  assert.equal(formatNotificationTime(new Date(now - 2 * 3600_000).toISOString()), "2h");
  assert.equal(formatNotificationTime(new Date(now - 3 * 86400_000).toISOString()), "3d");
  assert.equal(formatNotificationTime("2025-12-30T20:00:00Z"), "Dec 31");
});

test("compareServerDatesDesc sorts newest timestamps first across IST and UTC formats", () => {
  const input = [
    null,
    "2026-12-31T20:00:00", // 14:30 UTC
    "2026-12-31T15:20:00Z", // 15:20 UTC = 20:50 IST (newest)
    "2026-12-31T20:30:00+05:30", // 15:00 UTC
  ];
  const sorted = [...input].sort(compareServerDatesDesc);
  assert.deepEqual(sorted, [
    "2026-12-31T15:20:00Z",
    "2026-12-31T20:30:00+05:30",
    "2026-12-31T20:00:00",
    null,
  ]);
});
