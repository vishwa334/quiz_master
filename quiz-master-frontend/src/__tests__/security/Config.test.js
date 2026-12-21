import { isConfigured, pins, required } from "../../security/config";

describe("security config", () => {
  afterEach(() => {
    delete process.env.REACT_APP_QMSEC_PINS;
    delete process.env.REACT_APP_QMSEC_REQUIRED;
  });
  test("nothing is configured by default", () => {
    expect(pins().size).toBe(0);
    expect(isConfigured()).toBe(false);
    expect(required()).toBe(false);
  });
  test("parses kid:hash pairs and ignores malformed entries", () => {
    const h = "RtQszPYARQqdSezEqsZDaqoAZpBz_IelDITVPQPg6FE";
    process.env.REACT_APP_QMSEC_PINS = ` a-1:${h} , bad , :${h}, b:short, c.2:${h}`;
    expect(Array.from(pins().keys())).toEqual(["a-1", "c.2"]);
    expect(isConfigured()).toBe(true);
  });
  test("required only for the word true", () => {
    process.env.REACT_APP_QMSEC_REQUIRED = "TRUE";
    expect(required()).toBe(true);
    process.env.REACT_APP_QMSEC_REQUIRED = "yes";
    expect(required()).toBe(false);
  });
});
