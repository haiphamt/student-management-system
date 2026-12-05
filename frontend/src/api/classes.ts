import client from "./client";
import type { ClassTerm, ResponseWrapper } from "../types";
import { create, downloadWorkbook } from "./requests";

// term is passed to the backend as an integer (1 or 2).
export async function getClassTerm(
  classId: number,
  term: number
): Promise<ClassTerm> {
  const { data } = await client.get<ResponseWrapper<ClassTerm>>(
    `/v1/class/${classId}/terms/${term}`
  );
  return data.data;
}

export async function addStudentToClass(
  classId: number,
  term: number,
  studentId: number
): Promise<ClassTerm> {
  const { data } = await client.post<ResponseWrapper<ClassTerm>>(
    `/v1/class/${classId}/terms/${term}/students/${studentId}`
  );
  return data.data;
}

export async function removeClassDetail(
  classDetailId: number
): Promise<ClassTerm> {
  const { data } = await client.delete<ResponseWrapper<ClassTerm>>(
    `/v1/class/classDetails/${classDetailId}`
  );
  return data.data;
}

export interface CopyRoster {
  sourceClassId: number;
  sourceTerm: number;
  targetClassId: number;
  targetTerm: number;
  isOverride: boolean;
}

export async function cloneClassTerm(payload: CopyRoster): Promise<ClassTerm> {
  const { data } = await client.post<ResponseWrapper<ClassTerm>>(
    "/v1/class/clone",
    payload
  );
  return data.data;
}

export interface RosterPreview {
  rows: { row: number; studentId: number | null; studentCode?: string | null; name: string | null; error: string | null }[];
  studentIds: number[];
  valid: boolean;
}

export const previewRosterCopy = (body: CopyRoster) => create<RosterPreview>("/v1/class/clone/preview", body);

export function previewRosterImport(classId: number, term: number, file: File) {
  const form = new FormData();
  form.append("file", file);
  return create<RosterPreview>(`/v1/class/${classId}/terms/${term}/import/preview`, form);
}

export const confirmRosterImport = (classId: number, term: number, studentIds: number[]) => create<ClassTerm>(`/v1/class/${classId}/terms/${term}/import/confirm`, { studentIds });

export interface MultiRosterPreview {
  rows: { row: number; studentCode: string; name: string | null; className: string; error: string | null }[];
  valid: boolean;
}

export async function downloadMultiRosterTemplate() {
  const { data } = await client.get<Blob>("/v1/class/roster-import/template", { responseType: "blob" });
  downloadWorkbook(data, "Mau_xep_nhieu_lop.xlsx");
}

export function importMultiRoster(semesterId: number, file: File, action: "preview" | "confirm") {
  const form = new FormData();
  form.append("file", file);
  return create<MultiRosterPreview>(`/v1/class/roster-import/${action}?semesterId=${semesterId}`, form);
}
