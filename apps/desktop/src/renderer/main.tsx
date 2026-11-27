import React from "react";
import { createRoot } from "react-dom/client";
import "../../../../design/ghost.css";
import "./premium.css";
import "./index.css";
import { App } from "./App";

const root = document.getElementById("root");
if (!root) throw new Error("GhostVPN has nowhere to render.");
createRoot(root).render(
  <React.StrictMode>
    <App />
  </React.StrictMode>,
);
