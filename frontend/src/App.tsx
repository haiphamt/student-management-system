import { Navigate, Route, Routes } from "react-router-dom";
import { Button, Result } from "antd";
import type { ReactNode } from "react";
import { firstPath, type AdminPath, type AppPath } from "./auth/access";
import { useSession } from "./auth/context";
import ProtectedRoute from "./components/ProtectedRoute";
import AppLayout from "./components/AppLayout";
import AddStudentPage from "./pages/students/AddStudentPage";
import SearchStudentPage from "./pages/students/SearchStudentPage";
import EditStudentPage from "./pages/students/EditStudentPage";
import StudentDirectoryPage from "./pages/students/StudentDirectoryPage";
import SchoolYearPage from "./pages/SchoolYearPage";
import ClassListPage from "./pages/ClassListPage";
import ClassesPage from "./pages/ClassesPage";
import WorkProgressPage from "./pages/WorkProgressPage";
import GradeBookPage from "./pages/GradeBookPage";
import GradeRequestsPage from "./pages/GradeRequestsPage";
import ReportPage from "./pages/ReportPage";
import AnnualReportPage from "./pages/AnnualReportPage";
import StudentResultSlipPage from "./pages/StudentResultSlipPage";
import TeachingPage from "./pages/TeachingPage";
import HomeroomPage from "./pages/HomeroomPage";
import ScoreFeedbackPage from "./pages/ScoreFeedbackPage";
import PersonalPage from "./pages/PersonalPage";
import AccountsPage from "./pages/AccountsPage";
import RolesPage from "./pages/RolesPage";
import ImportDataPage from "./pages/ImportDataPage";
import StudentRulesPage from "./pages/config/StudentRulesPage";
import ClassRulesPage from "./pages/config/ClassRulesPage";
import SubjectRulesPage from "./pages/config/SubjectRulesPage";
import PassScorePage from "./pages/config/PassScorePage";
import ScoreTypesPage from "./pages/config/ScoreTypesPage";

const academicScreens: Record<Exclude<AppPath, AdminPath>, ReactNode> = {
  "/work-progress": <WorkProgressPage />,
  "/students": <StudentDirectoryPage />,
  "/students/add": <AddStudentPage />,
  "/students/import": <ImportDataPage studentsOnly />,
  "/students/search": <SearchStudentPage />,
  "/students/edit": <EditStudentPage />,
  "/school-years": <SchoolYearPage />,
  "/import-data": <ImportDataPage />,
  "/class-list": <ClassListPage />,
  "/classes": <ClassesPage />,
  "/teaching": <TeachingPage />,
  "/homeroom": <HomeroomPage key="homeroom" />,
  "/subject-assessments": <HomeroomPage key="subject-assessments" subjectsOnly />,
  "/transcript": <GradeBookPage />,
  "/grade-requests": <GradeRequestsPage />,
  "/summary/subject": <ReportPage key="subject" bySubject />,
  "/summary/term": <ReportPage key="term" bySubject={false} />,
  "/summary/year": <AnnualReportPage />,
  "/summary/year-assessment": <HomeroomPage key="year-assessment" annual />,
  "/summary/student": <StudentResultSlipPage key="staff" />,
  "/me": <PersonalPage key="profile" view="profile" />,
  "/me/class": <PersonalPage key="class" view="class" />,
  "/me/grades": <PersonalPage key="grades" view="grades" />,
  "/me/attendance": <PersonalPage key="attendance" view="attendance" />,
  "/me/year": <PersonalPage key="year" view="year" />,
  "/me/feedback": <ScoreFeedbackPage self />,
  "/score-feedback": <ScoreFeedbackPage />,
  "/me/results": <StudentResultSlipPage key="self" self />,
  "/config/student-rules": <StudentRulesPage />,
  "/config/class-rules": <ClassRulesPage />,
  "/config/subject-rules": <SubjectRulesPage />,
  "/config/score-types": <ScoreTypesPage />,
  "/config/pass-score": <PassScorePage />,
};

const adminScreens: Record<AdminPath, ReactNode> = {
  "/admin/accounts": <AccountsPage />,
  "/admin/roles": <RolesPage />,
};

const previousAdminRoutes = {
  "/accounts": "/admin/accounts",
  "/roles": "/admin/roles",
} as const satisfies Record<string, AdminPath>;

function HomePage() {
  const { actor, end } = useSession();
  const path = firstPath(actor);
  return path ? <Navigate to={path} replace /> : <Result status="403" title="Tài khoản chưa được cấp quyền"
    subTitle="Liên hệ quản trị viên để được cấp quyền hoặc đăng nhập bằng tài khoản khác."
    extra={<Button type="primary" onClick={end}>Đăng xuất</Button>} />;
}

export default function App() {
  return (
    <Routes>
      <Route path="/" element={<ProtectedRoute><HomePage /></ProtectedRoute>} />
      <Route
        path="/admin"
        element={
          <ProtectedRoute area="admin">
            <AppLayout admin />
          </ProtectedRoute>
        }
      >
        <Route index element={<HomePage />} />
        {(Object.keys(adminScreens) as AdminPath[]).map((path) => (
          <Route key={path} path={path} element={<ProtectedRoute path={path}>{adminScreens[path]}</ProtectedRoute>} />
        ))}
        <Route path="*" element={<Navigate to="/admin" replace />} />
      </Route>
      <Route element={<ProtectedRoute area="academic"><AppLayout /></ProtectedRoute>}>
        {(Object.keys(academicScreens) as (keyof typeof academicScreens)[]).map((path) => (
          <Route key={path} path={path} element={<ProtectedRoute path={path}>{academicScreens[path]}</ProtectedRoute>} />
        ))}
      </Route>
      {Object.entries(previousAdminRoutes).map(([path, target]) => (
        <Route key={path} path={path} element={<ProtectedRoute path={target}><Navigate to={target} replace /></ProtectedRoute>} />
      ))}
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
