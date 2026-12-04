import axios from "axios";
import client from "./client";
import { create, downloadWorkbook, problem } from "./requests";
import type { GradeScope } from "./workflow";

const endpoint = "/v1/workflow/gradebook/excel";

export interface GradeExcelChange {
  row: number;
  studentCode: string;
  studentName: string;
  column: string;
  oldScore: number | null;
  newScore: number;
}

export interface GradeExcelResult {
  canImport: boolean;
  previewKey: string | null;
  changes: GradeExcelChange[];
  issues: { row: number | null; column: string | null; message: string }[];
  updatedCount: number;
}

export function importGradeExcel(scope: GradeScope, file: File, previewKey?: string) {
  const form = new FormData();
  form.append("file", file);
  if (previewKey) form.append("previewKey", previewKey);
  const action = previewKey ? "commit" : "preview";
  const query = new URLSearchParams({ classTermId: String(scope.classTermId), semesterSubjectId: String(scope.semesterSubjectId) });
  return create<GradeExcelResult>(`${endpoint}/${action}?${query}`, form);
}

export async function exportGradeExcel(scope: GradeScope) {
  const fallback = "Không xuất được bảng điểm Excel.";
  try {
    const { data } = await client.get<Blob>(endpoint, { params: scope, responseType: "blob" });
    downloadWorkbook(data, "Bang_diem_mon_hoc.xlsx");
  } catch (error) {
    if (axios.isAxiosError(error) && error.response?.data instanceof Blob) {
      const details = await error.response.data.text().then((value) => JSON.parse(value) as { detail?: string; message?: string }).catch(() => null);
      throw new Error(details?.detail || details?.message || fallback, { cause: error });
    }
    throw new Error(problem(error, fallback), { cause: error });
  }
}
