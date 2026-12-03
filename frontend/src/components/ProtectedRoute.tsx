import { Navigate } from "react-router-dom";
import type { ReactNode } from "react";
import { Button, Result, Spin } from "antd";
import { useSession } from "../auth/context";
import { canOpen, type AppPath } from "../auth/access";
import { Link } from "react-router-dom";

// Guards routes that require a logged-in user.
export default function ProtectedRoute({ children, path, area }: {
  children: ReactNode;
  path?: AppPath;
  area?: "admin" | "academic";
}) {
  const { actor, loading } = useSession();
  if (loading) return <Spin fullscreen />;
  if (!actor) {
    return <Navigate to="/auth/login" replace />;
  }
  if (area === "academic" && actor.role === "ADMIN") {
    return <Navigate to="/admin" replace />;
  }
  if ((area === "admin" && actor.role !== "ADMIN") || (path && !canOpen(actor, path))) {
    return <Result status="403" title="Bạn chưa có quyền truy cập" extra={<Link to="/"><Button>Về trang chính</Button></Link>} />;
  }
  return <>{children}</>;
}
