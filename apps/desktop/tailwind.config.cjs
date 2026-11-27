/** @type {import('tailwindcss').Config} */
module.exports = {
  content: ["./src/renderer/**/*.{ts,tsx,html}"],
  corePlugins: {
    preflight: false,
  },
  theme: {
    extend: {
      colors: {
        ink: "#08090d",
        cream: "#f6f3ec",
        mint: "#9af7d9",
        mute: "#9b97a6",
      },
      fontFamily: {
        sans: ["Outfit", "Segoe UI", "sans-serif"],
      },
    },
  },
  plugins: [],
};
