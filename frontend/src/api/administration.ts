import { create, read, update } from "./requests";
import type { Role } from "../auth/access";

export interface Account {
  id: number;
  username: string;
  displayName: string;
  role: Role;
  studentId: number | null;
  active: boolean;
}

export type AccountInput = Omit<Account, "id"> & { password?: string };
export interface RoleConfig { id: number; code: Role; name: string; permissions: string[] }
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
}

export const listAccounts = () => read<Account[]>("/v1/accounts");
export const createAccount = (body: AccountInput) => create<Account>("/v1/accounts", body);
export const updateAccount = (id: number, body: AccountInput) => update<Account>(`/v1/accounts/${id}`, body);
export const listRoles = () => read<RoleConfig[]>("/v1/roles");
export const listPermissions = () => read<Permission[]>("/v1/roles/permissions");
export const saveRole = (role: Role, permissions: string[]) => update<RoleConfig>(`/v1/roles/${role}/permissions`, { permissions });
export const listAssignments = () => read<TeachingAssignment[]>("/v1/teaching");
export const listTeachers = () => read<Teacher[]>("/v1/teaching/teachers");
export const addAssignment = (body: Pick<TeachingAssignment, "teacherUserId" | "classTermId" | "semesterSubjectId">) => create<TeachingAssignment>("/v1/teaching", body);
export const updateAssignment = (id: number, active: boolean) => update<TeachingAssignment>(`/v1/teaching/${id}`, { active });
