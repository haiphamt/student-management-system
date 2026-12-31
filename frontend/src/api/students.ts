import client from "./client";
import { downloadWorkbook, read } from "./requests";
import type {
  PageWrapper,
  ResponseWrapper,
  Student,
} from "../types";

export interface StudentPayload {
  name: string;
  gender: Student["gender"];
  dob: string;
  email: string;
  address: string;
  status: Student["status"];
  admittedOn?: string;
}

export interface StudentResult extends Pick<Student, "id" | "sourceCode" | "studentCode"> {
  name: string;
  className: string | null;
  semester1: number | null;
  semester2: number | null;
}

export type StudentSort = "recent" | "name";

export function searchStudentResults(params: { schoolYearId: number; page: number; size: number; keyword: string }) {
  return read<{ content: StudentResult[]; totalItems: number }>("/v1/workflow/students/search", params);
}

export interface StudentFilters {
  keyword?: string;
  classTermId?: number;
  semesterId?: number;
  gender?: Student["gender"];
  birthYear?: number;
  sortBy?: StudentSort;
  status?: Student["status"];
  unassigned?: boolean;
}

export async function getStudents(params: StudentFilters & { page?: number; size?: number }): Promise<PageWrapper<Student>> {
  const { data } = await client.get<ResponseWrapper<PageWrapper<Student>>>(
    "/v1/student",
    { params }
  );
  return data.data;
}

export async function exportStudents(params: StudentFilters) {
  const { data } = await client.get<Blob>("/v1/student/export", { params, responseType: "blob" });
  downloadWorkbook(data, "Danh_sach_hoc_sinh.xlsx");
}

export async function getStudentById(id: number): Promise<Student> {
  const { data } = await client.get<ResponseWrapper<Student>>(
    `/v1/student/${id}`
  );
  return data.data;
}

export async function addStudent(payload: StudentPayload, confirmDuplicate = false): Promise<Student> {
  const { data } = await client.post<ResponseWrapper<Student>>(
    "/v1/student",
    payload, { params: confirmDuplicate ? { confirmDuplicate } : undefined }
  );
  return data.data;
}

export async function updateStudent(
  id: number,
  payload: StudentPayload, confirmDuplicate = false
): Promise<Student> {
  const { data } = await client.put<ResponseWrapper<Student>>(
    `/v1/student/${id}`,
    payload, { params: confirmDuplicate ? { confirmDuplicate } : undefined }
  );
  return data.data;
}

export async function deleteStudent(id: number): Promise<void> {
  await client.delete(`/v1/student/${id}`);
}
