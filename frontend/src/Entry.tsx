import { lazy, Suspense } from "react";
import { Navigate, Route, Routes } from "react-router-dom";
import { Button, Spin } from "antd";
import LoginPage from "./pages/LoginPage";
import { useSession } from "./auth/context";

const loadApp = () => import("./App");
function ReloadApp() {
  return <main role="alert">
    Không tải được giao diện. <Button onClick={() => window.location.reload()}>Tải lại trang</Button>
  </main>;
}
const App = lazy(() => loadApp().catch(() => ({ default: ReloadApp })));

export default function Entry() {
  const { actor, loading } = useSession();
  return (
    <Routes>
      <Route path="/auth/login" element={<LoginPage prepareApp={loadApp} />} />
      <Route path="*" element={actor || loading
        ? <Suspense fallback={<Spin fullscreen />}><App /></Suspense>
        : <Navigate to="/auth/login" replace />} />
    </Routes>
  );
}
