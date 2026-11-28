import React from "react";
import { createRoot } from "react-dom/client";
import "./premium.css";
import "./index.css";
import { App } from "./App";

// Press glow: remember where a button was pressed so the CSS glow spreads from that point.
document.addEventListener("pointerdown", (event) => {
  const button = (event.target as HTMLElement | null)?.closest("button");
  if (!button || button.disabled) return;
  const rect = button.getBoundingClientRect();
  button.style.setProperty("--rx", `${event.clientX - rect.left}px`);
  button.style.setProperty("--ry", `${event.clientY - rect.top}px`);
  button.classList.remove("rippling");
  void button.offsetWidth;
  button.classList.add("rippling");
  window.setTimeout(() => button.classList.remove("rippling"), 700);
});

const root = document.getElementById("root");
if (!root) throw new Error("GhostVPN has nowhere to render.");
createRoot(root).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
