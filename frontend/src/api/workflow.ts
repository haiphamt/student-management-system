import { create, read, update } from "./requests";
import type { Student } from "../types";

export interface SemesterOption {
  id: number;
  schoolYearId: number;
  year: string;
  term: number;
  status: "PLANNED" | "OPEN" | "CLOSED";
}

export interface ClassOption { grade: number; id: number; semesterId: number; name: string }
export interface SubjectOption { id: number; semesterId: number; name: string }
export interface ScoreTypeOption { id: number; name: string; weight: number }
export interface AssignmentOption { classTermId: number; semesterSubjectId: number }
export interface WorkflowContext {
  semesters: SemesterOption[];
  classes: ClassOption[];
  subjects: SubjectOption[];
  scoreTypes: ScoreTypeOption[];
  assignments: AssignmentOption[];
  permissions: string[];
}

export interface Entry { absentZero?: boolean; studentId: number; score: number; revision: number }
export interface GradeColumn {
  id: number;
  scoreTypeId: number;
  typeName: string;
  weight: number;
  columnNo: number;
  assessedOn: string;
  lockedAt: string | null;
  eligibleStudentIds: number[];
  entries: Entry[];
}
export interface GradebookStudent extends Pick<Student, "id" | "name" | "sourceCode" | "studentCode"> { subjectAverage: number | null; selected: number[]; finalized: boolean }
export interface GradeRule { scoreTypeId: number; name: string; weight: number; groupAverage?: boolean; bestCount: number | null }
export interface Standing { average: number; rank: number; total: number }
export interface Gradebook {
  starts: string;
  ends: string;
  previous: (GradeRule & { attempts: number; year: string; term: number })[];
  rules: GradeRule[];
  requirements: (Omit<GradeRule,"bestCount"> & { count: number })[];
  students: GradebookStudent[];
  columns: GradeColumn[];
  missingRequired?: { subjectId: number; scoreTypeId: number; number: number; name: string; weight: number }[];
  gradeEntryDeadline: string | null;
  deadlineReached: boolean;
  entryClosed: boolean;
  entryOpen: boolean;
  gradeDeadlineRemainingMs: number;
}
export interface GradeScope { classTermId: number; semesterSubjectId: number }
export interface GradeChangeRequest {
  id: number;
  scoreSheetId: number;
  studentId: number;
  studentName: string;
  subjectName: string;
  className: string;
  requestedBy: string;
  reviewedBy: string | null;
  currentScore: number | null;
  proposedScore: number;
  status: "PENDING" | "APPROVED" | "REJECTED";
  reason: string;
  reviewNote: string | null;
  requestedAt: string;
  reviewedAt: string | null;
}
export interface ChangeHistory {
  id: number;
  requestId: number;
  studentName?: string;
  oldScore: number | null;
  newScore: number;
  changedAt?: string;
  appliedAt?: string;
  reviewedBy?: string;
}
export interface ReportScope { semesterId: number; semesterSubjectId?: number; classTermId?: number }
export interface ReportStudent {
  studentId: number;
  className: string;
  studentCode: string;
  name: string;
  score: number | null;
  exemptSubjects?: string[];
  passed: boolean;
  missing: boolean;
  missingColumns: string[];
}
export interface ReportDetails { threshold: number; students: ReportStudent[] }
export interface ReportRow { classTermId: number; className: string; total: number; passed: number; rate: number | null; missing: number; exempt?: number }
export interface Publication { id: number; publishedAt: string; previousPublicationId: number | null; changes: ChangeHistory[] }
export interface Report extends ReportScope { ready: boolean; asOf: string; rows: ReportRow[]; publications: Publication[] }
export interface PersonalGrade { absentZero?: boolean; weight: number; groupAverage: boolean; bestCount?: number; sheetId: number; classTermId: number; subjectId: number; year: string; term: number; subjectName: string; scoreType: string; columnNo: number; score: number | null }

const root = "/v1/workflow";

export const getWorkflow = () => read<WorkflowContext>(`${root}/context`);
export const getGradebook = (scope: GradeScope) => read<Gradebook>(`${root}/gradebook`, scope);
export type RuleInput = GradeScope & { scoreTypeId?: number; name?: string; attempts: number; weight: number; bestCount?: number; assessedOn: string; groupAverage: boolean };
export const saveGradeRules = (body: RuleInput[]) => update(`${root}/gradebook/rules`, body);
export const addColumn = (body: GradeScope & { scoreTypeId: number; columnNo: number; assessedOn: string }) => create(`${root}/columns`, body);
export const saveEntries = (id: number, entries: { studentId: number; score: number | null; absentZero?: boolean }[]) => update(`${root}/columns/${id}/entries`, { entries });
export const lockColumn = (id: number) => create(`${root}/columns/${id}/lock`);
export const submitRequest = (body: { scoreSheetId: number; studentId: number; proposedScore: number; reason: string }) => create(`${root}/requests`, body);
export const getRequests = () => read<GradeChangeRequest[]>(`${root}/requests`);
export const reviewRequest = (id: number, body: { approve: boolean; reviewNote?: string }) => create(`${root}/requests/${id}/review`, body);
export const getHistory = (scope: GradeScope) => read<ChangeHistory[]>(`${root}/gradebook/history`, scope);
export const getReport = (scope: ReportScope) => read<Report>(`${root}/reports`, scope);
export interface SubjectReport { subjectId: number; name: string; rows: ReportRow[] }
export const getSubjectReports = (semesterId: number, classTermId?: number) =>
  read<{ asOf: string; subjects: SubjectReport[] }>(`${root}/reports/subjects`, { semesterId, classTermId });
export const getReportDetails = (scope: ReportScope & { grade?: number }) =>
  read<ReportDetails>(`${root}/reports/details`, scope);
export const publishReport = (scope: ReportScope) => create(`${root}/reports/publish`, scope);
export const getPublication = (id: number) => read<Report & Publication>(`${root}/reports/publications/${id}`);
export interface PersonalSubject {
  selected: number[];
  id: number; name: string; qualitative: boolean; teachers: string[];
  average?: number; outcome?: "PASS" | "FAIL" | "EXEMPT";
}
export interface PersonalClass {
  yearId: number; semesterId: number;
  standing?: Standing;
  absences: { dayOfAbsence: string; status: "EXCUSED" | "UNEXCUSED" }[];
  decision?: { outcome: "PROMOTED" | "COMPLETED" | "NOT_PROMOTED"; conduct: "GOOD" | "FAIR" | "PASS" | "FAIL";
    learning: "GOOD" | "FAIR" | "PASS" | "FAIL"; award?: "EXCELLENT" | "GOOD"; nextClass?: string };
  attendance?: { recorded: number; excused: number; unexcused: number };
  conduct?: { level: "GOOD" | "FAIR" | "PASS" | "FAIL"; comment?: string };
  classTermId: number;
  year: string; term: number; className: string; grade: number; size: number; homeroomTeacher: string | null;
  subjects: PersonalSubject[];
}
export const getPersonalGrades = () => read<{ student: Student; classes: PersonalClass[]; grades: PersonalGrade[] }>(`${root}/me/grades`);

export const getStudentHistory = (id: number) => read<Awaited<ReturnType<typeof getPersonalGrades>>>(`${root}/students/${id}/history`);

export const semesterLabel = (semester: SemesterOption) => `${semester.year} · Học kỳ ${semester.term}`;
