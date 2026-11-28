import { describe, it } from "node:test";
import assert from "node:assert/strict";
import { inspectLink } from "../src/shared/linkCheck";

describe("inspectLink", () => {
  it("treats a normal https site as safe", () => {
    const v = inspectLink("https://ghostflix.uk/watch");
    assert.equal(v.risk, "safe");
    assert.equal(v.host, "ghostflix.uk");
  });
  it("flags a raw IP login page as danger", () => {
    const v = inspectLink("http://185.22.4.10/login");
    assert.equal(v.risk, "danger");
  });
  it("flags javascript urls", () => {
    assert.equal(inspectLink("javascript:alert(1)").risk, "danger");
  });
  it("honours an OpenPhish hit", () => {
    const v = inspectLink("https://phish.example/login", false, true);
    assert.equal(v.risk, "danger");
  });
});
