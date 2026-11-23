import { Navigate, Route, Routes } from "react-router-dom";
import { Result } from "antd";
import type { ReactNode } from "react";
import { firstPath, type AppPath } from "./auth/access";
import { useSession } from "./auth/context";
import LoginPage from "./pages/LoginPage";
import ProtectedRoute from "./components/ProtectedRoute";
import AppLayout from "./components/AppLayout";
import AddStudentPage from "./pages/students/AddStudentPage";
import SearchStudentPage from "./pages/students/SearchStudentPage";
import EditStudentPage from "./pages/students/EditStudentPage";
import StudentDirectoryPage from "./pages/students/StudentDirectoryPage";
import SchoolYearPage from "./pages/SchoolYearPage";
import ClassListPage from "./pages/ClassListPage";
import ClassesPage from "./pages/ClassesPage";
import GradeBookPage from "./pages/GradeBookPage";
import GradeRequestsPage from "./pages/GradeRequestsPage";
import ReportPage from "./pages/ReportPage";
import TeachingPage from "./pages/TeachingPage";
import PersonalPage from "./pages/PersonalPage";
import AccountsPage from "./pages/AccountsPage";
import RolesPage from "./pages/RolesPage";
import ImportDataPage from "./pages/ImportDataPage";
import StudentRulesPage from "./pages/config/StudentRulesPage";
import ClassRulesPage from "./pages/config/ClassRulesPage";
import SubjectRulesPage from "./pages/config/SubjectRulesPage";
import PassScorePage from "./pages/config/PassScorePage";
import ScoreTypesPage from "./pages/config/ScoreTypesPage";

const screens: Record<AppPath, ReactNode> = {
  "/students": <StudentDirectoryPage />,
  "/students/add": <AddStudentPage />,
  "/students/search": <SearchStudentPage />,
  "/students/edit": <EditStudentPage />,
  "/school-years": <SchoolYearPage />,
  "/class-list": <ClassListPage />,
  "/classes": <ClassesPage />,
  "/teaching": <TeachingPage />,
  "/transcript": <GradeBookPage />,
  "/grade-requests": <GradeRequestsPage />,
  "/summary/subject": <ReportPage key="subject" bySubject />,
  "/summary/term": <ReportPage key="term" bySubject={false} />,
  "/me": <PersonalPage />,
  "/accounts": <AccountsPage />,
  "/roles": <RolesPage />,
  "/import-data": <ImportDataPage />,
  "/config/student-rules": <StudentRulesPage />,
  "/config/class-rules": <ClassRulesPage />,
  "/config/subject-rules": <SubjectRulesPage />,
  "/config/score-types": <ScoreTypesPage />,
  "/config/pass-score": <PassScorePage />,
};

function HomePage() {
  const { actor } = useSession();
  const path = firstPath(actor);
  return path ? <Navigate to={path} replace /> : <Result status="403" title="Tài khoản chưa được cấp quyền" />;
}

export default function App() {
  return (
    <Routes>
      <Route path="/auth/login" element={<LoginPage />} />
      <Route
        path="/"
        element={
          <ProtectedRoute>
            <AppLayout />
          </ProtectedRoute>
        }
      >
        <Route index element={<HomePage />} />
        {(Object.keys(screens) as AppPath[]).map((path) => (
          <Route key={path} path={path} element={<ProtectedRoute path={path}>{screens[path]}</ProtectedRoute>} />
        ))}
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
