import { Avatar, Drawer, Dropdown, Layout, Tooltip, type MenuProps } from "antd";
import { useCallback, useEffect, useState, useSyncExternalStore, type ReactNode } from "react";
import {
  AppstoreOutlined,
  AuditOutlined,
  BarChartOutlined,
  CalendarOutlined,
  CheckCircleOutlined,
  CloseOutlined,
  FileOutlined,
  FileTextOutlined,
  FormOutlined,
  IdcardOutlined,
  LineChartOutlined,
  LogoutOutlined,
  MenuOutlined,
  OrderedListOutlined,
  PieChartOutlined,
  PlusOutlined,
  ProfileOutlined,
  ReadOutlined,
  RightOutlined,
  SafetyCertificateOutlined,
  SearchOutlined,
  SettingOutlined,
  SolutionOutlined,
  TeamOutlined,
  UploadOutlined,
  UserOutlined,
} from "@ant-design/icons";
import { Link, NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { can, canOpen, firstPath, roleLabel, type AppPath } from "../auth/access";
import { prepareCalendar } from "../api/schoolYears";
import { getHomeroomCatalog } from "../api/homeroom";
import { useSession } from "../auth/context";
import { useRemote } from "./useRemote";
import "./AppLayout.css";

const { Content } = Layout;

function useMediaQuery(query: string) {
  return useSyncExternalStore(
    useCallback((notify: () => void) => {
      const media = window.matchMedia(query);
      media.addEventListener("change", notify);
      return () => media.removeEventListener("change", notify);
    }, [query]),
    () => window.matchMedia(query).matches,
    () => false,
  );
}

type NavigationItem = { icon: ReactNode; label: string; path: AppPath };
type NavigationGroup = { icon: ReactNode; label: string; id: string; items: NavigationItem[] };

const navigation: (NavigationItem | NavigationGroup)[] = [
  { icon: <BarChartOutlined aria-hidden="true" />, label: "Công việc cần xử lý", path: "/work-progress" },
  {
    id: "students", icon: <UserOutlined aria-hidden="true" />, label: "Học sinh",
    items: [
      { icon: <TeamOutlined aria-hidden="true" />, label: "Danh sách học sinh", path: "/students" },
      { icon: <PlusOutlined aria-hidden="true" />, label: "Thêm học sinh", path: "/students/add" },
      { icon: <UploadOutlined aria-hidden="true" />, label: "Nhập hồ sơ học sinh từ Excel", path: "/students/import" },
      { icon: <SearchOutlined aria-hidden="true" />, label: "Tra cứu học sinh", path: "/students/search" },
      { icon: <FormOutlined aria-hidden="true" />, label: "Sửa học sinh", path: "/students/edit" },
    ],
  },
  { icon: <CalendarOutlined aria-hidden="true" />, label: "Quản lý năm học", path: "/school-years" },
  { icon: <UploadOutlined aria-hidden="true" />, label: "Nhập dữ liệu tổng hợp", path: "/import-data" },
  {
    id: "classes", icon: <ReadOutlined aria-hidden="true" />, label: "Lớp học",
    items: [
      { icon: <AppstoreOutlined aria-hidden="true" />, label: "Danh sách lớp", path: "/classes" },
      { icon: <OrderedListOutlined aria-hidden="true" />, label: "Lập danh sách lớp", path: "/class-list" },
      { icon: <SolutionOutlined aria-hidden="true" />, label: "Phân công giảng dạy", path: "/teaching" },
    ],
  },
  { icon: <TeamOutlined aria-hidden="true" />, label: "Công tác chủ nhiệm", path: "/homeroom" },
  {
    id: "grades", icon: <ProfileOutlined aria-hidden="true" />, label: "Điểm số",
    items: [
      { icon: <FileTextOutlined aria-hidden="true" />, label: "Bảng điểm môn học", path: "/transcript" },
      { icon: <FormOutlined aria-hidden="true" />, label: "Đánh giá môn bằng nhận xét", path: "/subject-assessments" },
      { icon: <AuditOutlined aria-hidden="true" />, label: "Đề nghị sửa điểm", path: "/grade-requests" },
      { icon: <FormOutlined aria-hidden="true" />, label: "Phản hồi học sinh", path: "/score-feedback" },
    ],
  },
  {
    id: "reports", icon: <BarChartOutlined aria-hidden="true" />, label: "Báo cáo",
    items: [
      { icon: <PieChartOutlined aria-hidden="true" />, label: "Tổng kết môn học", path: "/summary/subject" },
      { icon: <LineChartOutlined aria-hidden="true" />, label: "Tổng kết học kỳ", path: "/summary/term" },
      { icon: <CalendarOutlined aria-hidden="true" />, label: "Tổng kết năm học", path: "/summary/year" },
      { icon: <AuditOutlined aria-hidden="true" />, label: "Đánh giá và xét cuối năm", path: "/summary/year-assessment" },
      { icon: <FileTextOutlined aria-hidden="true" />, label: "Phiếu kết quả học tập", path: "/summary/student" },
    ],
  },
  { icon: <IdcardOutlined aria-hidden="true" />, label: "Hồ sơ của tôi", path: "/me" },
  { icon: <TeamOutlined aria-hidden="true" />, label: "Lớp học của tôi", path: "/me/class" },
  { icon: <ProfileOutlined aria-hidden="true" />, label: "Kết quả học tập", path: "/me/grades" },
  { icon: <CalendarOutlined aria-hidden="true" />, label: "Chuyên cần và rèn luyện", path: "/me/attendance" },
  { icon: <AuditOutlined aria-hidden="true" />, label: "Kết quả xét cuối năm", path: "/me/year" },
  { icon: <FileTextOutlined aria-hidden="true" />, label: "Phiếu kết quả học tập", path: "/me/results" },
  { icon: <FormOutlined aria-hidden="true" />, label: "Yêu cầu kiểm tra điểm", path: "/me/feedback" },
  {
    id: "settings", icon: <SettingOutlined aria-hidden="true" />, label: "Cài đặt",
    items: [
      { icon: <IdcardOutlined aria-hidden="true" />, label: "Quy định học sinh", path: "/config/student-rules" },
      { icon: <AppstoreOutlined aria-hidden="true" />, label: "Quy định lớp", path: "/config/class-rules" },
      { icon: <FileOutlined aria-hidden="true" />, label: "Quy định môn", path: "/config/subject-rules" },
      { icon: <FileTextOutlined aria-hidden="true" />, label: "Loại kiểm tra", path: "/config/score-types" },
      { icon: <CheckCircleOutlined aria-hidden="true" />, label: "Điểm đạt", path: "/config/pass-score" },
    ],
  },
];

const adminNavigation: (NavigationItem | NavigationGroup)[] = [
  { icon: <UserOutlined aria-hidden="true" />, label: "Tài khoản", path: "/admin/accounts" },
  { icon: <SafetyCertificateOutlined aria-hidden="true" />, label: "Quyền theo vai trò", path: "/admin/roles" },
];

export default function AppLayout({ admin = false }: { admin?: boolean }) {
  const navigate = useNavigate();
  const location = useLocation();
  const { actor, end } = useSession();
  const teacher = actor?.role === "TEACHER";
  const catalog = useRemote(teacher && canOpen(actor, "/homeroom") ? getHomeroomCatalog : null, "Không tải được phân công lớp");
  const canPrepare = location.pathname !== "/students" && canOpen(actor, "/students") && can(actor, "SCHOOL_VIEW");
  useEffect(() => {
    if (canPrepare && location.pathname === "/students/add") prepareCalendar();
  }, [canPrepare, location.pathname]);
  const [groups, setGroups] = useState<Record<string, { open: boolean; locationKey: string }>>({});
  const [compactPreference, setCompactPreference] = useState<boolean>();
  const [drawerAt, setDrawerAt] = useState<string>();
  const [accountOpen, setAccountOpen] = useState(false);
  const isNarrow = useMediaQuery("(max-width: 767px), (max-width: 1024px) and (orientation: portrait)");
  const preferCompact = useMediaQuery("(max-width: 1279px)");
  const compact = !isNarrow && (compactPreference ?? preferCompact);
  const drawerOpen = isNarrow && drawerAt === location.key;
  const closeDrawer = () => setDrawerAt(undefined);
  const navLabel = admin ? "Điều hướng quản trị" : "Điều hướng chính";

  const logout = () => {
    end();
    navigate("/auth/login", { replace: true });
  };

  if (!actor) return null;

  const names = actor.displayName.trim().split(/\s+/);
  const initials = (names.length > 1 ? names[0][0] + names[names.length - 1][0] : names[0].slice(0, 1))
    .toLocaleUpperCase("vi");
  const accountItems: MenuProps["items"] = [
    {
      key: "identity",
      type: "group",
      label: (
        <div className="sms-account-identity">
          <Avatar size={48} className="sms-account-avatar" aria-hidden="true">{initials}</Avatar>
          <div className="sms-account-details">
            <span className="sms-account-role" data-role={actor.role}>{roleLabel[actor.role] ?? actor.role}</span>
            <strong>{actor.displayName}</strong>
            <span>{actor.username}</span>
          </div>
        </div>
      ),
    },
    { type: "divider" },
    ...(canOpen(actor, "/me") ? [{
      key: "profile",
      icon: <IdcardOutlined aria-hidden="true" />,
      label: <Link to="/me">Hồ sơ của tôi</Link>,
    }] : []),
    { key: "logout", icon: <LogoutOutlined aria-hidden="true" />, label: "Đăng xuất" },
  ];

  const renderLink = (item: NavigationItem) => (
    <li key={item.path}>
      <Tooltip title={compact ? item.label : null} placement="right" trigger={["hover", "focus"]}>
        <NavLink className="sms-nav-row" aria-label={item.label} to={item.path} end onClick={closeDrawer}
          onMouseEnter={canPrepare && item.path === "/students" ? prepareCalendar : undefined}
          onFocus={canPrepare && item.path === "/students" ? prepareCalendar : undefined}>
          {item.icon}
          <span className="sms-nav-label">{item.label}</span>
        </NavLink>
      </Tooltip>
    </li>
  );

  const showItem = (item: NavigationItem) => {
    if (!canOpen(actor, item.path)) return false;
    if (!teacher) return true;
    if (item.path === "/homeroom") return !!catalog.value?.classes.some((room) => room.homeroom);
    if (item.path === "/summary/year-assessment") return !!catalog.value?.classes.some((room) => room.homeroom && room.term === 2);
    if (item.path === "/subject-assessments") return Boolean(catalog.value?.qualitativeClassIds?.length);
    return true;
  };

  const menu = (
    <nav id="sms-navigation" className="sms-menu" aria-label={navLabel}>
      <ul className="sms-menu-list">
        {(admin ? adminNavigation : navigation).map((entry) => {
          if ("path" in entry) {
            if (!showItem(entry)) return null;
            return renderLink(entry.path === "/homeroom" && actor.role === "ACADEMIC_STAFF"
              ? { ...entry, label: "Phân công chủ nhiệm" } : entry.path === "/homeroom" && !teacher
              ? { ...entry, label: "Theo dõi chủ nhiệm" } : entry);
          }

          const items = entry.items.filter(showItem).map((item) => {
            if (actor.role !== "ACADEMIC_STAFF") return item;
            if (item.path === "/summary/year-assessment") return { ...item, label: "Kết quả xét cuối năm" };
            return item;
          });
          if (!items.length) return null;

          const active = items.some((item) => item.path === location.pathname);
          const preference = groups[entry.id];
          const open = preference?.locationKey === location.key
            ? preference.open
            : active || preference?.open === true;
          const groupId = `sms-nav-${entry.id}`;
          return (
            <li key={entry.id}>
              <Tooltip title={compact ? entry.label : null} placement="right" trigger={["hover", "focus"]}>
                <button type="button" className="sms-nav-row sms-nav-group" data-active={active}
                  aria-label={entry.label} aria-expanded={open} aria-controls={groupId}
                  onClick={() => setGroups((current) => ({
                    ...current,
                    [entry.id]: { open: !open, locationKey: location.key },
                  }))}>
                  {entry.icon}
                  <span className="sms-nav-label">{entry.label}</span>
                  <RightOutlined aria-hidden="true" className="sms-nav-arrow" />
                </button>
              </Tooltip>
              <ul className="sms-menu-list sms-submenu" id={groupId} hidden={!open}>
                {items.map(renderLink)}
              </ul>
            </li>
          );
        })}
      </ul>
    </nav>
  );

  return (
    <Layout className="sms-shell">
      <header className="sms-topbar print-hide">
        <div className="sms-brand">
          <button className="sms-menu-toggle" type="button"
            aria-label={isNarrow ? (drawerOpen ? "Đóng menu" : "Mở menu") : (compact ? "Mở rộng menu" : "Thu gọn menu")}
            aria-expanded={isNarrow ? drawerOpen : !compact}
            aria-controls={!isNarrow || drawerOpen ? "sms-navigation" : undefined}
            onClick={() => isNarrow
              ? setDrawerAt(drawerOpen ? undefined : location.key)
              : setCompactPreference(!compact)}>
            {drawerOpen ? <CloseOutlined aria-hidden="true" /> : <MenuOutlined aria-hidden="true" />}
          </button>
          <Link to={firstPath(actor) ?? "/"} className="sms-home-link"
            aria-label="Quản lý học sinh, về trang chủ" onClick={closeDrawer}>
            Quản lý học sinh
          </Link>
        </div>
        <Dropdown trigger={["click"]} placement="bottomRight" open={accountOpen} onOpenChange={setAccountOpen}
          autoFocus rootClassName="sms-account-popup print-hide"
          menu={{ items: accountItems, onClick: ({ key }) => {
            setAccountOpen(false);
            if (key === "logout") logout();
          } }}>
          <button className="sms-account-toggle" type="button" aria-label="Menu tài khoản"
            aria-haspopup="menu" aria-expanded={accountOpen}>
            <Avatar size={36} style={{ fontSize: 15 }} className="sms-account-avatar" aria-hidden="true">{initials}</Avatar>
          </button>
        </Dropdown>
      </header>
      <div className="sms-frame">
        {isNarrow ? (
          <Drawer title={navLabel} placement="left" size="min(292px, 88vw)" open={drawerOpen}
            onClose={closeDrawer} rootClassName="sms-mobile-drawer print-hide" styles={{ body: { padding: 0 } }}>
            {menu}
          </Drawer>
        ) : (
          <aside className="sms-sider print-hide" data-compact={compact}>
            {menu}
          </aside>
        )}
        <Content className="sms-content">
          <Outlet context={catalog} />
        </Content>
      </div>
    </Layout>
  );
}
