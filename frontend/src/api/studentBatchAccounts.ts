import axios from "axios";
import client from "./client";
import { create, problem, read } from "./requests";

const root = "/v1/accounts/student-batch";

export type StudentAccountStatus = "READY" | "PENDING" | "ACTIVE" | "LOCKED" | "INACTIVE";

export interface StudentBatchRow {
  studentId: number;
  classTermId: number;
  code: string;
  name: string;
  dob: string | null;
  className: string;
  username: string | null;
  status: StudentAccountStatus;
  excelRow?: number | null;
}

export interface StudentBatchIssue { row: number | null; message: string }
interface StudentBatchPreview { rows: StudentBatchRow[]; issues: StudentBatchIssue[] }
interface StudentBatchOptions {
  years: { id: number; year: string; current: boolean }[];
  semesters: { id: number; schoolYearId: number; term: number; status: string }[];
  classes: { id: number; semesterId: number; grade: number; name: string }[];
}

export interface StudentBatchResult { file: Blob; created: number; activated: number; skipped: number }

export const getStudentBatchOptions = () => read<StudentBatchOptions>(`${root}/options`);

export const previewStudentBatch = (semesterId: number, grade?: number, classTermId?: number) =>
  read<StudentBatchPreview>(`${root}/preview`, { semesterId, grade, classTermId });

export function previewStudentBatchExcel(semesterId: number, file: File) {
  const form = new FormData();
  form.append("file", file);
  return create<StudentBatchPreview>(`${root}/excel?semesterId=${semesterId}`, form);
}

function downloadWorkbook(file: Blob, filename: string) {
  const url = URL.createObjectURL(file);
  const link = document.createElement("a");
  link.href = url;
  link.download = filename;
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}

async function workbookError(error: unknown, fallback: string) {
  if (axios.isAxiosError(error) && error.response?.data instanceof Blob) {
    try {
      const body = JSON.parse(await error.response.data.text()) as { message?: string; detail?: string } | null;
      return new Error(body?.message || body?.detail || fallback);
    } catch {
      return new Error(fallback);
    }
  }
  return new Error(problem(error, fallback));
}

export async function downloadStudentBatchTemplate() {
  try {
    const { data } = await client.get<Blob>(`${root}/template`, { responseType: "blob" });
    downloadWorkbook(data, "Mau_cap_tai_khoan_hoc_sinh.xlsx");
  } catch (error) {
    throw await workbookError(error, "Không tải được mẫu Excel cấp tài khoản.");
  }
}

export async function issueStudentBatch(semesterId: number, students: Pick<StudentBatchRow, "studentId" | "classTermId">[]) {
  try {
    const { data, headers } = await client.post<Blob>(`${root}/issue`, { semesterId, students }, { responseType: "blob" });
    return {
      file: data,
      created: Number(headers["x-created"] ?? 0),
      activated: Number(headers["x-activated"] ?? 0),
      skipped: Number(headers["x-skipped"] ?? 0),
    } satisfies StudentBatchResult;
  } catch (error) {
    throw await workbookError(error, "Không xác nhận được kết quả cấp tài khoản. Hãy kiểm tra danh sách tài khoản trước khi thử lại.");
  }
}

export function downloadStudentBatchResult(file: Blob) {
  downloadWorkbook(file, "Tai_khoan_hoc_sinh_vua_cap.xlsx");
}
