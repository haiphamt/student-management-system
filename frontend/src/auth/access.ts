export type Role = string;

export interface Actor {
  id: number;
  username: string;
  displayName: string;
  role: Role;
  studentId: number | null;
  permissions: string[];
}

export const roleLabel: Partial<Record<Role, string>> = {
  ADMIN: "Quản trị",
  ACADEMIC_STAFF: "Giáo vụ",
  TEACHER: "Giáo viên",
  STUDENT: "Học sinh",
  SCHOOL_LEADERSHIP: "Ban giám hiệu",
};

export const adminAccess = {
  "/admin/accounts": "USER_MANAGE",
  "/admin/roles": "ROLE_MANAGE",
} as const;

const access = {
  "/work-progress": "REPORT_VIEW",
  "/students/add": "STUDENT_WRITE",
  "/students/import": "STUDENT_WRITE",
  "/students": "STUDENT_VIEW",
  "/students/search": "STUDENT_VIEW",
  "/students/edit": "STUDENT_WRITE",
  "/school-years": "SCHOOL_VIEW",
  "/import-data": "SCHOOL_WRITE",
  "/classes": "SCHOOL_VIEW",
  "/class-list": "ROSTER_VIEW",
  "/teaching": "TEACHING_VIEW",
  "/homeroom": "HOMEROOM_VIEW",
  "/subject-assessments": "HOMEROOM_VIEW",
  "/transcript": "GRADE_VIEW",
  "/grade-requests": ["GRADE_REQUEST", "GRADE_APPROVE"],
  "/summary/subject": "REPORT_VIEW",
  "/summary/term": "REPORT_VIEW",
  "/summary/year": "REPORT_VIEW",
  "/summary/year-assessment": "HOMEROOM_VIEW",
  "/summary/student": "REPORT_VIEW",
  "/me": "SELF_VIEW",
  "/me/class": "SELF_VIEW",
  "/me/grades": "SELF_VIEW",
  "/me/attendance": "SELF_VIEW",
  "/me/year": "SELF_VIEW",
  "/me/feedback": "SELF_VIEW",
  "/score-feedback": "GRADE_REQUEST",
  "/me/results": "SELF_VIEW",
  "/config/student-rules": "CONFIG_VIEW",
  "/config/class-rules": "CONFIG_VIEW",
  "/config/subject-rules": "CONFIG_VIEW",
  "/config/score-types": "CONFIG_VIEW",
  "/config/pass-score": "CONFIG_VIEW",
  ...adminAccess,
} as const;

export type AppPath = keyof typeof access;
export type AdminPath = keyof typeof adminAccess;

export function can(actor: Actor | null, required: string | readonly string[]): boolean {
  if (!actor) return false;
  const permissions = typeof required === "string" ? [required] : required;
  return permissions.some((permission) => actor.permissions.includes(permission));
}

export function firstPath(actor: Actor | null): AppPath | undefined {
  if (actor?.role === "TEACHER" && canOpen(actor, "/transcript")) return "/transcript";
  return (Object.keys(access) as AppPath[]).find((path) => canOpen(actor, path));
}

export function canOpen(actor: Actor | null, path: AppPath): boolean {
  if (path === "/work-progress" && (actor?.role !== "ACADEMIC_STAFF" || !can(actor, "SCHOOL_VIEW"))) return false;
  if ((path === "/subject-assessments" || path === "/score-feedback") && actor?.role !== "TEACHER") return false;
  const isAdminPath = path in adminAccess;
  return isAdminPath === (actor?.role === "ADMIN") && can(actor, access[path]);
}
