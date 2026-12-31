import { create, read, remove, update } from "./requests";
import type { Role } from "../auth/access";

export interface Account {
  id: number;
  username: string;
  displayName: string;
  role: Role;
  studentId: number | null;
  studentCode?: string | null;
  active: boolean;
}

export type AccountInput = Omit<Account, "id"> & { password?: string };
export interface RoleConfig { id: number; code: Role; name: string; permissions: string[] }
export type RoleInput = Omit<RoleConfig, "id">;
export interface Permission { code: string; name: string }
export interface Teacher { id: number; displayName: string; username: string }
export interface TeachingAssignment {
  id: number;
  teacherUserId: number;
  classTermId: number;
  semesterSubjectId: number;
  active: boolean;
  teacherName: string;
  className: string;
  subjectName: string;
  schoolYearId: number;
  semesterId: number;
  term: number;
}

export const listAccounts = () => read<Account[]>("/v1/accounts");
export const createAccount = (body: AccountInput) => create<Account>("/v1/accounts", body);
export const updateAccount = (id: number, body: AccountInput) => update<Account>(`/v1/accounts/${id}`, body);
export const listRoles = () => read<RoleConfig[]>("/v1/roles");
export const listPermissions = () => read<Permission[]>("/v1/roles/permissions");
export const createRole = (body: RoleInput) => create<RoleConfig>("/v1/roles", body);
export const deleteRole = (code: string) => remove<void>("/v1/roles/" + encodeURIComponent(code));
export const updateRole = ({ code, name, permissions }: RoleInput) => update<RoleConfig>(`/v1/roles/${encodeURIComponent(code)}`, { name, permissions });
export const listAssignments = () => read<TeachingAssignment[]>("/v1/teaching");
export const listTeachers = () => read<Teacher[]>("/v1/teaching/teachers");
export interface TeacherProfile {
  teacher: Teacher;
  active: boolean;
  homerooms: { semesterId: number; term: number; year: string; className: string }[];
  assignments: TeachingAssignment[];
}
export const getTeacherProfile = (id: number) => read<TeacherProfile>(`/v1/teaching/teachers/${id}`);
export const addAssignment = (body: Pick<TeachingAssignment, "teacherUserId" | "classTermId" | "semesterSubjectId">) => create<TeachingAssignment>("/v1/teaching", body);
export const updateAssignment = (id: number, active: boolean) => update<TeachingAssignment>(`/v1/teaching/${id}`, { active });
