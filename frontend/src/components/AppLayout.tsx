import { Layout } from "antd";
import type { ReactNode } from "react";
import {
  UserOutlined,
  PlusOutlined,
  SearchOutlined,
  FormOutlined,
  CalendarOutlined,
  UnorderedListOutlined,
  FileTextOutlined,
  BarChartOutlined,
  PieChartOutlined,
  SettingOutlined,
  IdcardOutlined,
  TeamOutlined,
  FileOutlined,
  CheckCircleOutlined,
  LogoutOutlined,
  SafetyCertificateOutlined,
  SolutionOutlined,
  AuditOutlined,
  ProfileOutlined,
  UploadOutlined,
} from "@ant-design/icons";
import { Link, Outlet, useLocation, useNavigate } from "react-router-dom";
import { canOpen, roleLabel, type AppPath } from "../auth/access";
import { useSession } from "../auth/context";

const { Sider, Content } = Layout;

type Entry =
  | { kind: "header"; icon: ReactNode; label: string }
  | { kind: "item"; icon: ReactNode; label: string; path: AppPath; child?: boolean };

const entries: Entry[] = [
  { kind: "header", icon: <UserOutlined />, label: "Quản lý học sinh" },
  { kind: "item", icon: <TeamOutlined />, label: "Danh sách học sinh", path: "/students", child: true },
  { kind: "item", icon: <PlusOutlined />, label: "Thêm học sinh", path: "/students/add", child: true },
  { kind: "item", icon: <SearchOutlined />, label: "Tra cứu học sinh", path: "/students/search", child: true },
  { kind: "item", icon: <FormOutlined />, label: "Sửa học sinh", path: "/students/edit", child: true },
  { kind: "item", icon: <CalendarOutlined />, label: "Quản lý năm học", path: "/school-years" },
  { kind: "item", icon: <TeamOutlined />, label: "Danh sách lớp", path: "/classes" },
  { kind: "item", icon: <UnorderedListOutlined />, label: "Lập danh sách lớp", path: "/class-list" },
  { kind: "item", icon: <SolutionOutlined />, label: "Phân công giảng dạy", path: "/teaching" },
  { kind: "item", icon: <FileTextOutlined />, label: "Bảng điểm môn học", path: "/transcript" },
  { kind: "item", icon: <AuditOutlined />, label: "Đề nghị sửa điểm", path: "/grade-requests" },
  { kind: "header", icon: <BarChartOutlined />, label: "Báo cáo tổng kết" },
  { kind: "item", icon: <PieChartOutlined />, label: "Tổng kết môn", path: "/summary/subject", child: true },
  { kind: "item", icon: <BarChartOutlined />, label: "Tổng kết học kỳ", path: "/summary/term", child: true },
  { kind: "item", icon: <ProfileOutlined />, label: "Hồ sơ và điểm của tôi", path: "/me" },
  { kind: "header", icon: <SettingOutlined />, label: "Cài đặt" },
  { kind: "item", icon: <IdcardOutlined />, label: "Quy định học sinh", path: "/config/student-rules", child: true },
  { kind: "item", icon: <TeamOutlined />, label: "Quy định lớp", path: "/config/class-rules", child: true },
  { kind: "item", icon: <FileOutlined />, label: "Quy định môn", path: "/config/subject-rules", child: true },
  { kind: "item", icon: <FileTextOutlined />, label: "Loại kiểm tra", path: "/config/score-types", child: true },
  { kind: "item", icon: <CheckCircleOutlined />, label: "Điểm đạt", path: "/config/pass-score", child: true },
  { kind: "header", icon: <SafetyCertificateOutlined />, label: "Quản trị" },
  { kind: "item", icon: <UserOutlined />, label: "Tài khoản", path: "/accounts", child: true },
  { kind: "item", icon: <SafetyCertificateOutlined />, label: "Quyền theo vai trò", path: "/roles", child: true },
  { kind: "item", icon: <UploadOutlined />, label: "Nhập dữ liệu Excel", path: "/import-data", child: true },
];

export default function AppLayout() {
  const navigate = useNavigate();
  const location = useLocation();
  const { actor, end } = useSession();

  const visible = entries.filter((entry, index) => {
    if (entry.kind === "item") return canOpen(actor, entry.path);
    for (const child of entries.slice(index + 1)) {
      if (child.kind === "header" || !child.child) break;
      if (canOpen(actor, child.path)) return true;
    }
    return false;
  });

  const logout = () => {
    end();
    navigate("/auth/login", { replace: true });
  };

  return (
    <Layout style={{ height: "100vh", overflow: "hidden" }}>
      <style>{`
        .sms-sider { height: 100dvh;
          background: #fff; border-right: 1px solid #f0f0f0; overflow: hidden; }
        .sms-sider .ant-layout-sider-children { height: 100%; display: flex; flex-direction: column; }
        .sms-logo { padding: 14px 20px; font-size: 17px; font-weight: 700; color: #1f1f1f; }
        .sms-menu { flex: 1; overflow-y: auto; overflow-x: hidden; padding-bottom: 4px; }
        .sms-identity { padding: 0 20px 10px; color: #595959; font-size: 12px; }
        .sms-header { display: flex; align-items: center; gap: 10px; padding: 7px 20px;
          color: #1f1f1f; font-weight: 600; font-size: 14px; margin-top: 4px; }
        .sms-item { display: flex; align-items: center; gap: 10px; margin: 2px 12px; padding: 6px 12px;
          border-radius: 8px; color: #1f1f1f; font-size: 14px; cursor: pointer; transition: background .15s; }
        .sms-item.child { padding-left: 30px; }
        .sms-item:hover { background: rgba(0,0,0,0.04); }
        .sms-item.active { background: #1677ff; color: #fff; }
        .sms-item .anticon, .sms-header .anticon { font-size: 16px; flex: 0 0 16px; }
        .sms-logout { display: flex; align-items: center; justify-content: center; gap: 8px;
          padding: 10px; color: #595959; cursor: pointer; background: transparent; border: 0; font: inherit; }
        .sms-logout:hover { color: rgba(0,0,0,0.85); }
        @media (max-width: 720px) {
          .sms-sider.ant-layout-sider { flex-basis: 54px !important; width: 54px !important; min-width: 54px !important; max-width: 54px !important; }
          .sms-logo, .sms-identity, .sms-header, .sms-item span:not(.anticon), .sms-logout span:not(.anticon) { display: none; }
          .sms-item, .sms-item.child { justify-content: center; margin: 4px; padding: 10px; }
        }
      `}</style>
      <Sider theme="light" width={240} className="sms-sider">
        <div className="sms-logo">Quản lý học sinh</div>
        {actor && <div className="sms-identity">{actor.displayName} · {roleLabel[actor.role]}</div>}
        <nav className="sms-menu" aria-label="Điều hướng chính">
          {visible.map((e, i) =>
            e.kind === "header" ? (
              <div className="sms-header" key={`h-${i}`}>
                {e.icon}
                <span>{e.label}</span>
              </div>
            ) : (
              <Link
                key={e.path}
                to={e.path}
                title={e.label}
                aria-label={e.label}
                aria-current={location.pathname === e.path ? "page" : undefined}
                className={
                  "sms-item" +
                  (e.child ? " child" : "") +
                  (location.pathname === e.path ? " active" : "")
                }
              >
                {e.icon}
                <span>{e.label}</span>
              </Link>
            )
          )}
        </nav>
        <button className="sms-logout" type="button" aria-label="Đăng xuất" onClick={logout}>
          <LogoutOutlined />
          <span>Đăng xuất</span>
        </button>
      </Sider>
      <Layout style={{ background: "#f0f2f5", height: "100vh" }}>
        <Content style={{ padding: 12, overflow: "auto" }}>
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  );
}
