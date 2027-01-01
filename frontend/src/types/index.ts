// Shared types mirroring the backend DTOs (see com.example.smsbe.dto / .response).

export type Gender = "F" | "M";
export type Status = "ACTIVE" | "INACTIVE";
export type Term = "_1" | "_2";

export interface ResponseWrapper<T> {
  statusCode: number;
  message: string;
  data: T;
}

export interface PageWrapper<T> {
  totalItems: number;
  totalPages: number;
  page: number;
  size: number;
  content: T[];
}

export interface Student {
  id: number;
  sourceCode?: string | null;
  studentCode?: string | null;
  name: string;
  gender: Gender;
  dob: string; // ISO date
  admittedOn: string;
  email: string;
  address: string;
  status: Status;
}

export interface Grade {
  id: number;
  grade: number;
}

export interface ClassInfo {
  id: number;
  grade?: Grade;
  name: string;
  total: number;
}

export interface GradeDetail extends Grade {
  classes: ClassInfo[];
}

export interface SchoolYear {
  id: number;
  year: string;
  // Backend serializes the boolean getter isCurrent() as JSON key "current".
  current: boolean;
}

export interface SchoolYearDetail extends SchoolYear {
  grades: GradeDetail[];
  semesters: Semester[];
}

export interface Semester {
  id: number;
  schoolYearId: number;
  term: number;
  startDate: string;
  endDate: string;
  status: "PLANNED" | "OPEN" | "CLOSED";
  minAge: number;
  maxAge: number;
  maxClassSize: number;
  subjectPassScore: number;
  termPassScore: number;
  scoreScale: number;
  subjectFormula: "WEIGHTED_PER_SCORE" | "WEIGHTED_PER_TYPE";
  gradeEntryDeadline: string | null;
}

export interface ClassDetail {
  id: number;
  student: Student;
  isAvailable: boolean;
  removalBlocked?: string | null;
}

export interface ClassTerm {
  id: number;
  // Backend getter is getAClass(); Jackson serializes the property as "aclass".
  aclass: ClassInfo;
  classDetail: ClassDetail[];
  term: Term;
}

export interface Subject {
  id: string;
  subject: string;
  efficient: number;
  qualitative: boolean;
}

export interface ScoreType {
  id: number;
  type: string;
  weight: number;
  referenced: boolean;
}

export interface Score {
  id: number;
  score: number;
}

export interface Transcript {
  classDetail: ClassDetail;
  scores: Record<number, Score[]>; // keyed by scoreType id
  avgScore: number | null;
}

export interface TranscriptSummary {
  classTerm: ClassTerm;
  total: number;
  passed: number;
  rate: number;
}

// Display helpers for the Vietnamese UI.
export function displayStudentCode({ id, studentCode }: Pick<Student, "id" | "studentCode">): string {
  return studentCode ?? `HS${String(id).padStart(6, "0")}`;
}

export const GENDER_LABEL: Record<Gender, string> = { F: "Nữ", M: "Nam" };
export const STATUS_LABEL: Record<Status, string> = {
  ACTIVE: "Đang hoạt động",
  INACTIVE: "Đã nghỉ",
};
