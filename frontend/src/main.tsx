import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter } from "react-router-dom";
import { ConfigProvider } from "antd";
import "antd/dist/reset.css";
import "./index.css";
import Entry from "./Entry";
import AuthProvider from "./auth/AuthProvider";

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <ConfigProvider modal={{ centered: true }} theme={{ token: { colorPrimary: "#1677ff", fontFamily: "var(--sms-font-family)" } }}>
      <BrowserRouter>
        <AuthProvider><Entry /></AuthProvider>
      </BrowserRouter>
    </ConfigProvider>
  </StrictMode>
);
