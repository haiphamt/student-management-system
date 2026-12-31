import { lazy, Suspense, useState, type ComponentType } from "react";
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
const LazyApp = lazy(() => loadApp().catch(() => ({ default: ReloadApp })));

export default function Entry() {
  const { actor, loading } = useSession();
  const [App, setApp] = useState<ComponentType>(() => LazyApp);
  // Render an already downloaded workspace directly, avoiding a Suspense
  // fallback on the critical path between sign-in and the first data request.
  const prepareApp = async () => {
    if (App !== LazyApp) return;
    const { default: loaded } = await loadApp();
    setApp(() => loaded);
  };
  return (
    <Routes>
      <Route path="/auth/login" element={<LoginPage prepareApp={prepareApp} />} />
      <Route path="*" element={actor || loading
        ? <Suspense fallback={<Spin fullscreen />}><App /></Suspense>
        : <Navigate to="/auth/login" replace />} />
    </Routes>
  );
}
