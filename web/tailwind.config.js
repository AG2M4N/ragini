/** @type {import('tailwindcss').Config} */
export default {
  content: [
    "./index.html",
    "./src/**/*.{ts,tsx}",
  ],
  theme: {
    extend: {
      colors: {
        // surfaces — warm charcoals with slight olive undertone
        bg:        "#0e0d0b",   // page background
        card:      "#15140f",   // card surface
        cardalt:   "#1c1a14",   // inputs, raised surfaces, table header
        ink3:      "#26231b",   // hover, active row
        ink4:      "#322e23",   // heavier divider, chip

        // text — warm paper whites
        paper:      "#f3ecdb",
        "paper-2":  "#d9d1bd",
        "paper-dim":"#a59d8a",
        "paper-mute":"#76705f",

        // accent — saffron / warm amber
        accent:      "#e6a648",
        "accent-2":  "#f0bd6e",
        "accent-dim":"#8a6428",

        // functional — restrained, natural pigments
        success: "#86b89c",     // sage — paid, ready, online
        danger:  "#d8654a",     // terracotta — dues, errors
        warning: "#d6a851",     // mustard — discount, attention
        info:    "#7ea7c8",     // dusty sky — sent

        // legacy alias used by existing components
        dim:     "#a59d8a",
      },
      fontFamily: {
        sans:  ['"Geist"', "system-ui", "-apple-system", "Segoe UI", "sans-serif"],
        serif: ['"Newsreader"', '"Iowan Old Style"', "Georgia", "serif"],
        mono:  ['"JetBrains Mono"', "ui-monospace", "Menlo", "monospace"],
      },
      borderRadius: {
        sm: "6px",
        DEFAULT: "10px",
        md: "10px",
        lg: "14px",
        xl: "20px",
      },
      boxShadow: {
        soft: "0 1px 0 rgba(255,255,255,0.03) inset, 0 8px 24px -8px rgba(0,0,0,0.5)",
      },
    },
  },
  plugins: [],
};
