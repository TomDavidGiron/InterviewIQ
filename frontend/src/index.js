import React from "react";
import ReactDOM from "react-dom/client";
import { ThemeProvider, CssBaseline } from "@mui/material";
import { Analytics } from "@vercel/analytics/react";
import App from "./App";
import theme from "./theme";
import "./index.css";

const root = ReactDOM.createRoot(document.getElementById("root"));
root.render(
  <React.StrictMode>
    <ThemeProvider theme={theme}>
      <CssBaseline />
      <App />
      {/* Anonymous page-view counts on Vercel (no cookies); does nothing outside a Vercel deployment */}
      <Analytics />
    </ThemeProvider>
  </React.StrictMode>
);
