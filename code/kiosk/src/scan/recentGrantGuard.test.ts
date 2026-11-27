import { describe, expect, it } from "vitest";
import { shouldSuppressRecentGrant } from "./recentGrantGuard";

describe("recent successful grant guard", () => {
  it("suppresses the same employee for less than 10 seconds", () => {
    const grants = new Map([[2211572, 100_000]]);
    expect(shouldSuppressRecentGrant(2211572, grants, 109_999)).toBe(true);
  });

  it("allows the same employee after 10 seconds", () => {
    const grants = new Map([[2211572, 100_000]]);
    expect(shouldSuppressRecentGrant(2211572, grants, 110_000)).toBe(false);
  });

  it("keeps independent successful grants for different employees", () => {
    const grants = new Map([
      [2211572, 100_000],
      [2211573, 105_000],
    ]);
    expect(shouldSuppressRecentGrant(2211572, grants, 106_000)).toBe(true);
    expect(shouldSuppressRecentGrant(2211573, grants, 106_000)).toBe(true);
  });

  it("does not suppress an employee without a successful grant", () => {
    expect(shouldSuppressRecentGrant(2211572, new Map(), 105_000)).toBe(false);
  });

  it("does not suppress when the current time precedes the grant timestamp", () => {
    const grants = new Map([[2211572, 100_000]]);
    expect(shouldSuppressRecentGrant(2211572, grants, 99_999)).toBe(false);
  });
});
