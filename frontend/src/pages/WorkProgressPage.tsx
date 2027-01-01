import { Alert, Progress, Select, Space, Table, Tag } from "antd";
import { useCallback, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { read } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import SchoolClassFilters from "../components/SchoolClassFilters";
import { useRemote } from "../components/useRemote";
import { useSchoolClasses } from "../components/useSchoolClasses";

const status = {
  EMPTY: "Lớp chưa có học sinh",
  MISSING_COLUMNS: "Thiếu cột bắt buộc",
  NOT_STARTED: "Chưa nhập",
  INCOMPLETE: "Chưa đủ điểm hoặc nhận xét",
  COMPLETE: "Đã đủ",
} as const;
type Status = keyof typeof status;
type Board = {
  classId: number; className: string; grade: number; subjectId: number; subjectName: string;
  qualitative: boolean; teachers: string[]; total: number; complete: number; status: Status; missingColumns: string[];
};
type Overview = { unassigned: number; withoutHomeroom: number; boards: Board[] };

export default function WorkProgressPage() {
  const { actor } = useSession();
  const [query, setQuery] = useSearchParams();
  const catalog = useSchoolClasses(Number(query.get("yearId")) || undefined, Number(query.get("semesterId")) || undefined);
  const yearId = catalog.year?.id;
  const semesterId = catalog.semester?.id;
  const [grade, setGrade] = useState<number>();
  const [subject, setSubject] = useState<number>();
  const [room, setRoom] = useState<number>();
  const [filter, setFilter] = useState<Status | "NO_TEACHER" | "PENDING">();
  const load = useCallback(() => read<Overview>("/v1/workflow/progress", { semesterId }), [semesterId]);
  const overview = useRemote(semesterId == null ? null : load, "Không tải được tiến độ học kỳ");
  const boards = overview.value?.boards ?? [];
  const withoutTeacher = boards.filter(board => !board.teachers.length).length;
  const pending = boards.filter(board => board.status !== "COMPLETE" && board.status !== "EMPTY").length;
  const scoped = boards.filter(board => (!grade || grade === board.grade) && (!room || room === board.classId)
    && (!subject || subject === board.subjectId));
  const rows = scoped.filter(board => !filter
    || (filter === "NO_TEACHER" ? !board.teachers.length
      : filter === "PENDING" ? board.status !== "COMPLETE" && board.status !== "EMPTY"
        : board.status === filter));
  const completed = scoped.filter(board => board.status === "COMPLETE").length;
  const eligible = scoped.filter(board => board.status !== "EMPTY").length;
  const unassigned = overview.value?.unassigned ?? 0;
  const withoutHomeroom = overview.value?.withoutHomeroom ?? 0;
  const rosterLabel = <><strong>{unassigned}</strong> học sinh chưa xếp lớp</>;
  const homeroomLabel = <><strong>{withoutHomeroom}</strong> lớp chưa có chủ nhiệm</>;
  const period = { yearId: String(yearId), semesterId: String(semesterId) };
  function reset() { setGrade(undefined); setSubject(undefined); setRoom(undefined); setFilter(undefined); }

  return <PageCard title="Công việc cần xử lý">
    <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      <SchoolClassFilters prefix="progress" catalog={catalog}
        onYear={id => { reset(); setQuery({ yearId: String(id) }); }}
        onSemester={id => { reset(); setQuery({ yearId: String(yearId), semesterId: String(id) }); }} />
      {(catalog.years.error || overview.error) && <Alert showIcon type="error" title={catalog.years.error || overview.error} />}
      {overview.value && <>
        <ul className="sms-work-links" aria-label="Công việc trong học kỳ">
          <li data-pending={unassigned > 0}>
            {can(actor, "ROSTER_WRITE") && can(actor, "STUDENT_VIEW")
              ? <Link to={{ pathname: "/class-list", search: new URLSearchParams({ ...period, unassigned: "true" }).toString() }}>{rosterLabel}</Link>
              : rosterLabel}
          </li>
          <li data-pending={withoutHomeroom > 0}>
            {can(actor, "HOMEROOM_VIEW")
              ? <Link to={{ pathname: "/homeroom", search: new URLSearchParams({ yearId: String(yearId), term: String(catalog.semester?.term) }).toString() }}>{homeroomLabel}</Link>
              : homeroomLabel}
          </li>
          <li data-pending={withoutTeacher > 0}>
            <button type="button" onClick={() => { reset(); setFilter("NO_TEACHER"); }}>
              <strong>{withoutTeacher}</strong> lượt phân công còn thiếu
            </button>
          </li>
          <li data-pending={pending > 0}>
            <button type="button" onClick={() => { reset(); setFilter("PENDING"); }}>
              <strong>{pending}</strong> bảng điểm chưa đủ
            </button>
          </li>
        </ul>
        <div className="sms-work-completion">
          <span><strong>{completed}/{eligible}</strong> bảng điểm đủ dữ liệu{grade || room || subject ? " trong phạm vi đã lọc" : ""}</span>
          <Progress size="small" percent={eligible ? Math.round(completed * 100 / eligible) : 0} />
        </div>
      </>}
      <Space wrap>
        <Select<number> aria-label="Khối" placeholder="Tất cả khối" allowClear value={grade} onChange={value => { setGrade(value); setRoom(undefined); }}
          style={{ minWidth: 135 }} options={[...new Set(boards.map(board => board.grade))].map(value => ({ value, label: "Khối " + value }))} />
        <Select<number> aria-label="Lớp" placeholder="Tất cả lớp" allowClear value={room} onChange={setRoom} style={{ minWidth: 135 }}
          options={[...new Map(boards.filter(board => grade == null || board.grade === grade).map(board => [board.classId, board.className]))]
            .map(([value, label]) => ({ value, label }))} />
        <Select<number> aria-label="Môn học" placeholder="Tất cả môn" allowClear value={subject} onChange={setSubject} style={{ minWidth: 180 }}
          options={[...new Map(boards.map(board => [board.subjectId, board.subjectName]))].map(([value, label]) => ({ value, label }))} />
        <Select<Status | "NO_TEACHER" | "PENDING"> aria-label="Trạng thái" placeholder="Tất cả trạng thái" allowClear value={filter} onChange={setFilter}
          style={{ minWidth: 200 }} options={[
            ...Object.entries(status).map(([value, label]) => ({ value: value as Status, label })),
            { value: "NO_TEACHER", label: "Chưa phân công" },
            { value: "PENDING", label: "Tất cả bảng chưa đủ" },
          ]} />
      </Space>
      <Table<Board> rowKey={row => row.classId + ":" + row.subjectId} size="small" scroll={{ x: "max-content" }}
        loading={overview.loading} dataSource={rows} pagination={{ pageSize: 14 }} columns={[
          { title: "Lớp", dataIndex: "className" },
          { title: "Môn", dataIndex: "subjectName" },
          { title: "Giáo viên", render: (_, row) => row.teachers.length ? row.teachers.join(", ") : "Chưa phân công" },
          { title: "Học sinh đủ dữ liệu", render: (_, row) => row.complete + "/" + row.total },
          { title: "Trạng thái", render: (_, row) => <Tag color={row.status === "COMPLETE" ? "green" : row.status === "EMPTY" ? "default" : "orange"}>{status[row.status]}</Tag> },
          { title: "Cột chưa tạo", render: (_, row) => row.missingColumns.join(", ") || "—" },
          { title: "Thao tác", render: (_, row) => !row.qualitative && can(actor, "GRADE_VIEW") ? <Link to={{
            pathname: "/transcript", search: new URLSearchParams({ semesterId: String(semesterId),
              classTermId: String(row.classId), semesterSubjectId: String(row.subjectId) }).toString(),
          }}>Mở bảng điểm</Link> : null },
        ]} />
    </Space>
  </PageCard>;
}
