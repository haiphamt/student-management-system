import client from "./client";
import { create } from "./requests";

export interface ImportIssue {
  sheet: string;
  row: number | null;
  cell: string | null;
  message: string;
}

export interface ImportResult {
  canImport: boolean;
  committed: boolean;
  counts: Record<string, number>;
  issues: ImportIssue[];
}

export function importWorkbook(action: "preview" | "commit", file: File, studentsOnly = false) {
  const form = new FormData();
  form.append("file", file);
  const endpoint = studentsOnly ? "/v1/student/import" : "/v1/import-data";
  return create<ImportResult>(`${endpoint}/${action}`, form);
}

export async function downloadStudentTemplate() {
  const { data } = await client.get<Blob>("/v1/student/import/template", { responseType: "blob" });
  const url = URL.createObjectURL(data);
  const link = document.createElement("a");
  link.href = url;
  link.download = "Mau_nhap_ho_so_hoc_sinh.xlsx";
  document.body.append(link);
  link.click();
  link.remove();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
