// jest-dom adds custom jest matchers for asserting on DOM nodes.
// allows you to do things like:
// expect(element).toHaveTextContent(/react/i)
// learn more: https://github.com/testing-library/jest-dom
import '@testing-library/jest-dom';

// jsdom has no TextEncoder (the QR library needs it)
if (typeof global.TextEncoder === "undefined") {
  // eslint-disable-next-line global-require
  global.TextEncoder = require("util").TextEncoder;
}
