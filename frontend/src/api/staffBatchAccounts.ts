import client from "./client";
import { create, downloadWorkbook } from "./requests";
import { issueAccounts, workbookError } from "./studentBatchAccounts";

const root = "/v1/accounts/staff-batch";

export interface StaffEntry {
  row: number;
  name: string;
  username: string;
}

export interface StaffCandidate extends StaffEntry {
  status: "READY" | "PENDING" | "ACTIVE" | "LOCKED" | "DUPLICATE" | "MISMATCH" | "INVALID" | "OTHER_ROLE";
  pendingId: number | null;
}

export function previewStaff(role: string, source: File | StaffEntry[]) {
  const query = new URLSearchParams({ role });
  if (Array.isArray(source)) return create<StaffCandidate[]>(`${root}/preview?${query}`, source);
  const form = new FormData();
  form.append("file", source);
  return create<StaffCandidate[]>(`${root}/excel?${query}`, form);
}

export async function downloadStaffTemplate() {
  try {
    const { data } = await client.get<Blob>(`${root}/template`, { responseType: "blob" });
    downloadWorkbook(data, "Mau_tai_khoan_nhan_su.xlsx");
  } catch (error) {
    throw await workbookError(error, "Không tải được mẫu Excel.");
  }
}

export const issueStaff = (role: string, rows: StaffCandidate[]) => issueAccounts(root, { role, rows });
