import test from "node:test";
import assert from "node:assert/strict";
import { applySavedFlag, isPostSaved } from "./savedPostHelpers.js";

test("isPostSaved reads saved and isSaved flags safely", () => {
  assert.equal(isPostSaved({ saved: true }), true);
  assert.equal(isPostSaved({ isSaved: true }), true);
  assert.equal(isPostSaved({ saved: false, isSaved: true }), false);
  assert.equal(isPostSaved({ saved: false }), false);
  assert.equal(isPostSaved({}), false);
  assert.equal(isPostSaved(null), false);
});

test("applySavedFlag updates only matching post id and preserves other posts", () => {
  const target = { id: "p1", title: "Target", saved: false, isSaved: false };
  const other = { id: "p2", title: "Other", saved: true, isSaved: true };

  assert.deepEqual(applySavedFlag(target, "p1", true), {
    id: "p1",
    title: "Target",
    saved: true,
    isSaved: true,
  });
  assert.equal(applySavedFlag(other, "p1", false), other);
  assert.equal(applySavedFlag(null, "p1", true), null);
});
