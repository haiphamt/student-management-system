export type Role = "ADMIN" | "ACADEMIC_STAFF" | "TEACHER" | "STUDENT";

export interface Actor {
  id: number;
  username: string;
  displayName: string;
  role: Role;
  studentId: number | null;
  permissions: string[];
}

export const roleLabel: Record<Role, string> = {
  ADMIN: "Quản trị",
  ACADEMIC_STAFF: "Giáo vụ",
  TEACHER: "Giáo viên",
  STUDENT: "Học sinh",
};

export const access = {
  "/students/add": "STUDENT_WRITE",
  "/students": "STUDENT_VIEW",
  "/students/search": "STUDENT_VIEW",
  "/students/edit": "STUDENT_WRITE",
  "/school-years": "SCHOOL_VIEW",
  "/classes": "SCHOOL_VIEW",
  "/class-list": "ROSTER_VIEW",
  "/teaching": "TEACHING_VIEW",
  "/transcript": "GRADE_VIEW",
  "/grade-requests": ["GRADE_REQUEST", "GRADE_APPROVE"],
  "/summary/subject": "REPORT_VIEW",
  "/summary/term": "REPORT_VIEW",
  "/me": "SELF_VIEW",
  "/accounts": "USER_MANAGE",
  "/roles": "ROLE_MANAGE",
  "/import-data": "USER_MANAGE",
  "/config/student-rules": "CONFIG_VIEW",
  "/config/class-rules": "CONFIG_VIEW",
  "/config/subject-rules": "CONFIG_VIEW",
  "/config/score-types": "CONFIG_VIEW",
  "/config/pass-score": "CONFIG_VIEW",
} as const;

export type AppPath = keyof typeof access;

export function can(actor: Actor | null, required: string | readonly string[]): boolean {
  if (!actor) return false;
  const permissions = typeof required === "string" ? [required] : required;
  return permissions.some((permission) => actor.permissions.includes(permission));
}

export function firstPath(actor: Actor | null): AppPath | undefined {
  return (Object.keys(access) as AppPath[]).find((path) => canOpen(actor, path));
}

export function canOpen(actor: Actor | null, path: AppPath): boolean {
  return (path !== "/import-data" || actor?.role === "ADMIN") && can(actor, access[path]);
}
