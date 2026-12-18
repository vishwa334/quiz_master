/** @type {import('tailwindcss').Config} */
module.exports = {
  content: ["./src/**/*.{js,jsx,ts,tsx}"],
  theme: {
    extend: {
      colors: {
        qm: {
          primary: "var(--qm-primary)",
          "primary-600": "var(--qm-primary-600)",
          accent: "var(--qm-accent)",
          "accent-700": "var(--qm-accent-700)",
          bg: "var(--qm-bg)",
          surface: "var(--qm-surface)",
          text: "var(--qm-text)",
          muted: "var(--qm-muted)",
          "muted-text": "var(--qm-muted-text)",
          border: "var(--qm-border)",
          danger: "var(--qm-danger)",
          success: "var(--qm-success)",
          "success-700": "var(--qm-success-700)",
        },
      },
      fontFamily: {
        heading: ["Quicksand", '"Artifakt Element"', "system-ui", "sans-serif"],
        body: ['"Artifakt Element"', "system-ui", "-apple-system", '"Segoe UI"', "Roboto", "sans-serif"],
      },
      borderRadius: { qm: "var(--qm-radius)" },
      boxShadow: { "qm-sm": "var(--qm-shadow-sm)", "qm-md": "var(--qm-shadow-md)" },
      spacing: { "qm-1": "4px", "qm-2": "8px", "qm-3": "12px", "qm-4": "16px", "qm-6": "24px", "qm-8": "32px", "qm-12": "48px" },
    },
  },
  plugins: [],
};
