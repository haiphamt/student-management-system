import { CheckCircleOutlined } from "@ant-design/icons";
import { Alert, Button, Checkbox, Col, DatePicker, Empty, Form, Input, InputNumber, Modal, Row, Select, Space, Table, Tabs, Tag, message } from "antd";
import type { ColumnsType } from "antd/es/table";
import dayjs from "dayjs";
import { useCallback, useState } from "react";
import { useOutletContext, useSearchParams } from "react-router-dom";
import { create, problem, read, update } from "../api/requests";
import { getHomeroomCatalog, type Classroom, type HomeroomCatalog, type HomeroomCatalogState } from "../api/homeroom";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import StatusNotice from "../components/StatusNotice";
import { useRemote } from "../components/useRemote";
import PromotionDialog from "./PromotionDialog";
import AnnualDecisionDialog, { type AnnualSubject, type IndividualReview } from "./AnnualDecisionDialog";
import HomeroomGrades from "./HomeroomGrades";
import { awards, levels, results, schoolDateTime } from "./school/annualDecisionLabels";

interface Pupil { id: number; code: string; name: string; value: string | null; comment: string | null }
interface Entry { studentId: number; value?: string; comment?: string }
interface Decision {
  id: number; code: string; name: string; excused: number | null; unexcused: number | null;
  conduct: string | null; learning: string | null; award: string | null; result: string; missing: string[];
  needsConduct: boolean; retakes: { id: string; name: string; numerical: boolean }[];
}
interface Assessment {
  rows: Decision[]; closed: boolean; confirmed: boolean; confirmedAt: string | null;
  revisions: Record<number, number>; subjects: AnnualSubject[];
  exemptions: Record<number, string[]>; individual: Record<number, IndividualReview>;
}
interface AcademicRow {
  id: number; code: string; name: string; learning: keyof typeof levels | null;
  award: keyof typeof awards | null; missing: string[];
}
interface Recheck { conduct?: string; scores?: Record<string, number>; outcomes?: Record<string, string> }

const path = "/v1/homeroom";
const schoolDate = new Intl.DateTimeFormat("sv-SE", { timeZone: "Asia/Ho_Chi_Minh" });
const labels: Record<string, string> = {
  PRESENT: "Có mặt", EXCUSED: "Nghỉ có phép", UNEXCUSED: "Nghỉ không phép",
  ...levels, EXEMPT: "Miễn", ...results,
  REVIEW: "Cần đánh giá lại", PENDING: "Thiếu dữ liệu",
};
const perPupil = [
  { title: "MSHS", dataIndex: "code", width: 110 }, { title: "Họ và tên", dataIndex: "name", width: 200 },
];
const modes = {
  attendance: { label: "Điểm danh", options: ["PRESENT", "EXCUSED", "UNEXCUSED"] },
  conduct: { label: "Rèn luyện", options: ["GOOD", "FAIR", "PASS", "FAIL"] },
  subjects: { label: "Môn đánh giá bằng nhận xét", options: ["PASS", "FAIL", "EXEMPT"] },
} as const;
type Mode = keyof typeof modes;

export default function HomeroomPage({ annual = false, subjectsOnly = false }: { annual?: boolean; subjectsOnly?: boolean }) {
  const { actor } = useSession();
  const [query] = useSearchParams();
  const [selection, select] = useState<{ yearId?: number; term?: number; classId?: number }>(() => ({
    yearId: Number(query.get("yearId")) || undefined,
    term: Number(query.get("term")) || undefined,
  }));
  const [revision, refresh] = useState(0);
  const teacher = actor?.role === "TEACHER";
  const teacherCatalog = useOutletContext<HomeroomCatalogState>();
  const staffCatalog = useRemote(teacher ? null : getHomeroomCatalog, "Không tải được danh mục lớp", revision);
  const catalog = teacher ? teacherCatalog : staffCatalog;
  const staff = actor?.role === "ACADEMIC_STAFF";
  const confirm = can(actor, "YEAR_ASSESS_CONFIRM");
  const title = subjectsOnly ? "Đánh giá môn bằng nhận xét" : annual
    ? (staff ? "Kết quả xét cuối năm" : "Đánh giá và xét cuối năm")
    : (staff ? "Phân công chủ nhiệm" : teacher ? "Công tác chủ nhiệm" : "Theo dõi chủ nhiệm");
  const rooms = catalog.value?.classes.filter((room) => {
    if (subjectsOnly) return catalog.value?.qualitativeClassIds?.includes(room.id);
    if (teacher && !room.homeroom) return false;
    return !annual || (room.term === 2 && room.homeroom);
  }) ?? [];
  const today = schoolDate.format(new Date());
  const current = annual ? rooms.find((item) => item.endDate < today)
    : rooms.find((item) => item.startDate <= today && today <= item.endDate);
  const years = new Map(rooms.map((item) => [item.yearId, item.year]));
  const yearId = selection.yearId ?? current?.yearId ?? rooms[0]?.yearId;
  const yearRooms = rooms.filter((item) => item.yearId === yearId);
  const terms = [...new Set(yearRooms.map((item) => item.term))].sort((a, b) => a - b);
  const term = selection.term ?? (current?.yearId === yearId ? current?.term : undefined)
    ?? (terms.length === 1 ? terms[0] : undefined);
  const classes = yearRooms.filter((item) => item.term === term);
  const room = classes.find((item) => item.id === selection.classId)
    ?? (annual || teacher ? classes[0] : undefined);
  return <PageCard title={title}>
    {catalog.error && <Alert type="error" title={catalog.error} />}
    <Row gutter={[16, 12]} style={{ marginBottom: 16 }}>
      <Col xs={24} sm={annual ? 12 : 8}>
        <label htmlFor="homeroom-year">Năm học</label>
        <Select<number> id="homeroom-year" style={{ width: "100%" }} placeholder="Chọn năm học"
          loading={catalog.loading} disabled={!years.size} value={yearId}
          onChange={(yearId) => select({ yearId })}
          options={[...years].map(([value, label]) => ({ value, label }))} />
      </Col>
      {!annual && <Col xs={24} sm={8}>
        <label htmlFor="homeroom-semester">Học kỳ</label>
        <Select<number> id="homeroom-semester" style={{ width: "100%" }} placeholder="Chọn học kỳ"
          disabled={!terms.length} value={term}
          onChange={(term) => select({ yearId, term })}
          options={terms.map((value) => ({ value, label: `Học kỳ ${value}` }))} />
      </Col>}
      <Col xs={24} sm={annual ? 12 : 8}>
        <label htmlFor="homeroom-class">{annual ? "Lớp học kỳ 2" : "Lớp"}</label>
        <Select<number> id="homeroom-class" style={{ width: "100%" }} placeholder="Chọn lớp"
          disabled={!classes.length} value={room?.id} showSearch optionFilterProp="label"
          onChange={(classId) => select({ yearId, term, classId })}
          options={classes.map((item) => ({ value: item.id, label: item.name }))} />
      </Col>
    </Row>
    {!room && !catalog.loading && !catalog.error && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE}
      description={!rooms.length ? (teacher && annual ? "Bạn chưa được phân công chủ nhiệm lớp học kỳ 2." : "Chưa có lớp trong phạm vi phụ trách")
        : term == null ? "Chọn học kỳ và lớp" : staff && !annual ? "Chọn lớp để xem phân công chủ nhiệm" : "Chọn lớp để xem danh sách học sinh"} />}
    {room && (subjectsOnly ? <Register key={room.id} room={room} mode="subjects" canEdit={can(actor, "GRADE_WRITE")} assignedOnly />
      : annual ? <Tabs key={room.id} destroyOnHidden items={[
      { key: "learning", label: "Theo kết quả học tập", children: <AnnualLearning roomId={room.id} /> },
      { key: "decision", label: confirm ? "Xét lên lớp và xác nhận" : "Kết quả xét lên lớp",
        children: <AnnualReview room={room} confirm={confirm} promote={can(actor, "ROSTER_WRITE")} /> },
    ]} />
      : <RoomDesk key={room.id} room={room} teachers={catalog.value?.teachers ?? []} teacher={teacher}
        manage={staff && can(actor, "TEACHING_WRITE")} assignmentOnly={staff} gradeWrite={can(actor, "GRADE_WRITE")}
        onChange={() => refresh((previous) => previous + 1)} />)}
  </PageCard>;
}

function AnnualLearning({ roomId }: { roomId: number }) {
  const load = useCallback(() => read<{ rows: AcademicRow[]; closed: boolean; confirmed: boolean }>(`${path}/${roomId}/year-assessment/learning`), [roomId]);
  const review = useRemote(load, "Không tải được kết quả học tập cả năm");
  const rows = review.value?.rows ?? [];
  const columns: ColumnsType<AcademicRow> = [...perPupil,
    { title: "Kết quả học tập", dataIndex: "learning", render: (level: AcademicRow["learning"]) => level ? levels[level] : "Chờ kết quả" },
    { title: "Xếp loại học tập (quy đổi)", render: (_, row: AcademicRow) =>
      row.award === "EXCELLENT" ? "Xuất sắc" : row.learning
        ? ({ GOOD: "Giỏi", FAIR: "Khá", PASS: "Trung bình", FAIL: "Yếu" } as const)[row.learning]
        : "Chờ kết quả" },
    { title: review.value?.confirmed ? "Danh hiệu" : "Danh hiệu dự kiến theo học tập", dataIndex: "award", render: (award: AcademicRow["award"], row) =>
      award ? awards[award] : row.learning ? "Không có danh hiệu" : "Chờ kết quả" },
    { title: "Môn cần bổ sung", render: (_, row) => row.missing.join(", ") || "–" },
  ];
  return <>
    {review.error && <Alert type="error" title={review.error} style={{ marginBottom: 12 }} />}
    {review.value && !review.value.closed && <p>Kết quả dự kiến. Năm học chưa kết thúc.</p>}
    {rows.length > 0 && <Space wrap size={16} style={{ marginBottom: 12 }}>
      <span>Đủ kết quả <strong>{rows.filter((row) => row.learning != null).length}/{rows.length}</strong></span>
      {Object.entries(levels).map(([key, label]) =>
        <span key={key}>{label} <strong>{rows.filter((row) => row.learning === key).length}</strong></span>)}
      <span>{review.value?.confirmed ? "Danh hiệu" : "Dự kiến theo học tập"} <strong>
        {rows.filter((row) => row.award === "EXCELLENT").length} Xuất sắc, {rows.filter((row) => row.award === "GOOD").length} Giỏi
      </strong></span>
    </Space>}
    <Table rowKey="id" size="small" columns={columns} loading={review.loading} dataSource={rows} scroll={{ x: 650 }}
      locale={{ emptyText: "Chưa có học sinh để tổng hợp" }} />
  </>;
}

function RoomDesk({ room, teachers, teacher, manage, assignmentOnly, gradeWrite, onChange }: {
  room: Classroom; teachers: HomeroomCatalog["teachers"]; teacher: boolean; manage: boolean;
  assignmentOnly: boolean; gradeWrite: boolean; onChange: () => void;
}) {
  const [assigned, setAssigned] = useState<number | null>(room.teacherId);
  const [saving, setSaving] = useState(false);
  const [messages, holder] = message.useMessage();
  async function assign() {
    setSaving(true);
    try {
      await update(`${path}/${room.id}/teacher`, { teacherId: assigned });
      messages.success("Đã lưu phân công chủ nhiệm");
      onChange();
    } catch (error) { messages.error(problem(error, "Không lưu được phân công")); }
    finally { setSaving(false); }
  }
  return <>
    {holder}
    {manage ? <Row gutter={[8, 8]} align="bottom" style={{ marginBottom: 8 }}>
      <Col xs={24} sm={15} lg={10}><label htmlFor="homeroom-teacher">Giáo viên chủ nhiệm</label>
        <Select id="homeroom-teacher" style={{ width: "100%" }} showSearch optionFilterProp="label" allowClear
          placeholder="Chưa phân công" value={assigned ?? undefined} onChange={(value) => setAssigned(value ?? null)}
          options={teachers.map((item) => ({ value: item.id, label: item.name }))} /></Col>
      <Col><Button onClick={() => void assign()} loading={saving} disabled={assigned === room.teacherId}>Lưu phân công</Button></Col>
    </Row> : <p>Giáo viên chủ nhiệm: {room.teacherName ?? "Chưa phân công"}</p>}
    {!assignmentOnly && <Tabs destroyOnHidden items={[
      ...(teacher && room.homeroom ? [{ key: "grades", label: "Bảng điểm lớp", children: <HomeroomGrades classId={room.id} /> }] : []),
      ...((room.homeroom ? ["attendance", "conduct", "subjects"] : ["subjects"]) as Mode[]).map((mode) => ({
        key: mode, label: modes[mode].label,
        children: <Register room={room} mode={mode}
          canEdit={teacher && (mode === "subjects" ? gradeWrite : room.homeroom)} />,
      })),
    ]} />}
  </>;
}

function Register({ room, mode, canEdit, assignedOnly = false }: { room: Classroom; mode: Mode; canEdit: boolean; assignedOnly?: boolean }) {
  const today = dayjs(schoolDate.format(new Date()));
  const [day, setDay] = useState(today.isAfter(dayjs(room.endDate), "day") ? dayjs(room.endDate) : today);
  const [selected, setSubject] = useState<number>();
  const [saved, refresh] = useState(0);
  const endpoint = `${path}/${room.id}/${mode}`;
  const subjectLoad = useCallback(() => read<{ id: number; name: string; writable: boolean }[]>(endpoint, { assignedOnly }), [endpoint, assignedOnly]);
  const subjects = useRemote(mode === "subjects" ? subjectLoad : null, "Không tải được danh mục môn");
  const chosen = subjects.value?.find((item) => item.id === selected) ?? subjects.value?.[0];
  const subject = chosen?.id;
  const date = day.format("YYYY-MM-DD");
  const upcoming = mode === "attendance" && today.isBefore(room.startDate, "day");
  const ready = !upcoming && (mode !== "subjects" || subject != null);
  const fullPath = mode === "subjects" ? `${endpoint}/${subject}` : endpoint;
  const load = useCallback(() => read<Pupil[]>(fullPath, mode === "attendance" ? { date } : undefined), [fullPath, mode, date]);
  const roster = useRemote(ready ? load : null, "Không tải được danh sách học sinh", saved);
  if (upcoming) return <Alert type="info" showIcon
    title={`Học kỳ ${room.term} bắt đầu ngày ${dayjs(room.startDate).format("DD/MM/YYYY")}. Có thể điểm danh từ ngày này.`} />;
  return <>
    {mode === "attendance" && <Space wrap style={{ marginBottom: 12 }}><label htmlFor="homeroom-date">Ngày điểm danh</label>
      <DatePicker id="homeroom-date" value={day} allowClear={false} format="DD/MM/YYYY" onChange={(value) => setDay(value ?? today)}
        disabledDate={(value) => value.isBefore(dayjs(room.startDate), "day") || value.isAfter(dayjs(room.endDate), "day") || value.isAfter(today, "day")} />
    </Space>}
    {mode === "subjects" && <Space wrap style={{ marginBottom: 12 }}><label htmlFor="homeroom-subject">Môn học</label>
      <Select id="homeroom-subject" style={{ minWidth: 230 }} placeholder="Chọn môn" value={subject} onChange={setSubject}
        loading={subjects.loading} options={subjects.value?.map((item) => ({ value: item.id, label: item.name }))} />
    </Space>}
    {mode === "subjects" && chosen && !chosen.writable && <p>Chỉ giáo viên được phân công dạy môn này mới có thể sửa kết quả.</p>}
    {mode === "subjects" && subjects.value?.length === 0 && <Empty description="Không có môn nhận xét trong phạm vi phụ trách" />}
    {(subjects.error || roster.error) && <Alert type="error" title={subjects.error ?? roster.error} />}
    {ready && <RegisterTable key={`${date}/${subject}/${saved}`} roster={roster.value ?? []} loading={roster.loading} mode={mode}
      canEdit={canEdit && (mode !== "subjects" || !!chosen?.writable)} save={async (rows) => {
        await update(mode === "attendance" ? `${fullPath}?date=${date}` : fullPath, { rows });
        refresh((previous) => previous + 1);
      }} />}
  </>;
}

function RegisterTable({ roster, loading, mode, canEdit, save }: {
  roster: Pupil[]; loading: boolean; mode: Mode; canEdit: boolean; save: (rows: Entry[]) => Promise<void>;
}) {
  const [draft, setDraft] = useState<Record<number, Entry>>({});
  const [saving, setSaving] = useState(false);
  const [messages, holder] = message.useMessage();
  const state = (pupil: Pupil) => draft[pupil.id] ?? { studentId: pupil.id, value: pupil.value ?? undefined, comment: pupil.comment ?? undefined };
  const change = (pupil: Pupil, patch: Partial<Entry>) => setDraft((previous) => ({ ...previous, [pupil.id]: { ...state(pupil), ...patch } }));
  const entries = mode === "attendance" ? roster.map(state) : Object.values(draft);
  const columns: ColumnsType<Pupil> = [...perPupil, { title: "Kết quả", render: (_, pupil) => canEdit
    ? <Select aria-label={`${modes[mode].label} ${pupil.name}`} value={state(pupil).value} placeholder="Chọn kết quả"
      style={{ minWidth: 155 }} disabled={saving} onChange={(value) => change(pupil, { value })}
      options={modes[mode].options.map((value) => ({ value, label: labels[value] }))} /> : labels[pupil.value ?? ""] ?? "–" },
  ...(mode === "conduct" ? [{ title: "Nhận xét", render: (_: unknown, pupil: Pupil) => canEdit
    ? <Input aria-label={`Nhận xét ${pupil.name}`} maxLength={1000} value={state(pupil).comment ?? ""} disabled={saving}
      onChange={(event) => change(pupil, { comment: event.target.value })} /> : pupil.comment ?? "–" }] : [])];
  async function submit() {
    setSaving(true);
    try { await save(entries); messages.success("Đã lưu kết quả"); }
    catch (error) { messages.error(problem(error, "Không lưu được kết quả")); }
    finally { setSaving(false); }
  }
  return <>
    {holder}
    {canEdit && <Space wrap style={{ marginBottom: 12 }}>
      <Button type="primary" loading={saving} disabled={!Object.keys(draft).length || entries.some((row) => !row.value)} onClick={() => void submit()}>Lưu {modes[mode].label.toLowerCase()}</Button>
      {mode === "attendance" && <Button disabled={!roster.length || saving} onClick={() => setDraft(Object.fromEntries(roster.map((row) =>
        [row.id, { studentId: row.id, value: state(row).value ?? "PRESENT" }])))}>Đánh dấu có mặt cho ô trống</Button>}
    </Space>}
    <Table rowKey="id" size="small" scroll={{ x: "max-content" }} columns={columns} loading={loading} dataSource={roster} />
  </>;
}

function AnnualReview({ room, confirm, promote }: { room: Classroom; confirm: boolean; promote: boolean }) {
  const [revision, refresh] = useState(0);
  const [checked, setChecked] = useState(false);
  const [working, setWorking] = useState(false);
  const [recheck, setRecheck] = useState<Decision>();
  const [edited, setEdited] = useState<Decision>();
  const [promotionOpen, setPromotionOpen] = useState(false);
  const [messages, holder] = message.useMessage();
  const endpoint = `${path}/${room.id}/year-assessment`;
  const load = useCallback(() => read<Assessment>(endpoint), [endpoint]);
  const review = useRemote(load, "Không tải được kết quả cuối năm", revision);
  const result = review.value;
  const columns: ColumnsType<Decision> = [...perPupil,
    { title: "Nghỉ có phép", dataIndex: "excused", align: "right", render: (value) => value ?? "–" },
    { title: "Nghỉ không phép", dataIndex: "unexcused", align: "right", render: (value) => value ?? "–" },
    { title: "Rèn luyện", dataIndex: "conduct", render: (value) => labels[value] ?? "–" },
    { title: "Học tập", dataIndex: "learning", render: (value) => labels[value] ?? "–" },
    { title: "Kết quả xét", dataIndex: "result", render: (value) => <Tag color={value === "REVIEW" || value === "NOT_PROMOTED" ? "red" : "default"}>{labels[value]}</Tag> },
    { title: "Danh hiệu", dataIndex: "award", render: (value: keyof typeof awards | null, row) =>
      value ? awards[value] : row.learning ? "Không có danh hiệu" : "Chờ kết quả" },
    { title: "Đối chiếu", width: 220, render: (_, row) => row.missing.join(", ") ||
      (result?.exemptions[row.id]?.length ? `Miễn theo kế hoạch cá nhân: ${result.subjects
        .filter((item) => result.exemptions[row.id].includes(item.subjectId)).map((item) => item.subjectName).join(", ")}` : "–") },
  ];
  if (confirm && result?.closed) columns.push({ title: "Thao tác", render: (_, row) => result.confirmed
    ? <Button type="link" size="small" onClick={() => setEdited(row)}>{result.revisions[row.id] > 0 ? "Điều chỉnh và lịch sử" : "Điều chỉnh"}</Button>
    : <Space size={2} direction="vertical">
      {row.result === "REVIEW" && <Button type="link" size="small" onClick={() => setRecheck(row)}>Ghi đánh giá lại</Button>}
      <Button type="link" size="small" onClick={() => setEdited(row)}>Xét theo kế hoạch cá nhân</Button>
    </Space> });
  async function submit() {
    setWorking(true);
    try {
      await create(endpoint, { attendanceChecked: checked });
      refresh((previous) => previous + 1);
      messages.success("Đã xác nhận kết quả cuối năm");
    } catch (error) { messages.error(problem(error, "Không xác nhận được kết quả")); }
    finally { setWorking(false); }
  }
  return <>
    {holder}
    {review.error && <Alert type="error" title={review.error} />}
    {result?.confirmed && <Space wrap size="middle" style={{ marginBottom: 10 }}>
      <Space size={6}>
        <CheckCircleOutlined style={{ color: "#389e0d" }} />
        <span>Đã xác nhận kết quả cuối năm{result.confirmedAt && <> · <time dateTime={result.confirmedAt}>{schoolDateTime.format(new Date(result.confirmedAt))}</time></>}</span>
      </Space>
      {promote && result.rows.some((row) => row.result === "PROMOTED") &&
        <Button type="primary" onClick={() => setPromotionOpen(true)}>Xếp lớp năm sau</Button>}
    </Space>}
    {result && !result.confirmed && <div style={{ marginBottom: 12 }}>
      <StatusNotice banner kind="info" title="Kết quả xét dự kiến">
        {confirm ? "Đối chiếu chuyên cần và dữ liệu đánh giá của lớp trước khi xác nhận." : "Chưa được Ban giám hiệu xác nhận."}
      </StatusNotice>
    </div>}
    {confirm && result && !result.confirmed && <Space wrap style={{ marginBottom: 12 }}>
      <Checkbox checked={checked} onChange={(event) => setChecked(event.target.checked)}>Đã đối chiếu chuyên cần cả năm</Checkbox>
      <Button type="primary" loading={working} disabled={!checked || !result.closed || !result.rows.length
        || result.rows.some((row) => row.missing.length || row.result === "REVIEW")} onClick={() => void submit()}>Xác nhận kết quả</Button>
      {!result.closed && <span>Chỉ xác nhận sau khi đóng hai học kỳ.</span>}
    </Space>}
    <Table rowKey="id" size="small" columns={columns} loading={review.loading} dataSource={result?.rows ?? []} scroll={{ x: "max-content" }}
      locale={{ emptyText: review.loading ? "Đang tải…" : review.error ? "Chưa tải được kết quả"
        : `Lớp ${room.name} chưa có danh sách học sinh học kỳ 2 để xét lên lớp.` }} />
    {edited && result && <AnnualDecisionDialog
      {...(result.confirmed ? { mode: "correction", revision: result.revisions[edited.id] }
        : { mode: "individual", subjects: result.subjects, marked: result.exemptions[edited.id] ?? [], plan: result.individual[edited.id] })}
      endpoint={`${endpoint}/${edited.id}`} pupil={edited} onClose={() => setEdited(undefined)}
      onSave={(text) => { setEdited(undefined); refresh((previous) => previous + 1); messages.success(text); }} />}
    {promotionOpen && <PromotionDialog classId={room.id} onClose={() => setPromotionOpen(false)} onComplete={(total) => {
      setPromotionOpen(false);
      messages.success(total ? `Đã xếp lớp năm sau cho ${total} học sinh` : "Các học sinh đã có lớp trong năm học kế tiếp");
    }} />}
    {recheck && <RecheckDialog pupil={recheck} onClose={() => setRecheck(undefined)} save={async (values) => {
      const permitted = values.conduct !== "FAIL";
      await update(`${endpoint}/${recheck.id}/recheck`, {
        conduct: values.conduct ?? null, scores: permitted ? values.scores ?? {} : {}, outcomes: permitted ? values.outcomes ?? {} : {},
      });
      setRecheck(undefined);
      refresh((previous) => previous + 1);
      messages.success("Đã ghi kết quả đánh giá lại");
    }} />}
  </>;
}

function RecheckDialog({ pupil, onClose, save }: { pupil: Decision; onClose: () => void; save: (values: Recheck) => Promise<void> }) {
  const [form] = Form.useForm<Recheck>();
  const conduct = Form.useWatch("conduct", form);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string>();
  async function submit(values: Recheck) {
    setSaving(true);
    setError(undefined);
    try { await save(values); }
    catch (failure) { setError(problem(failure, "Không lưu được kết quả đánh giá lại")); }
    finally { setSaving(false); }
  }
  return <Modal open title={`Đánh giá lại · ${pupil.name}`} confirmLoading={saving} onCancel={onClose}
    cancelText="Hủy" okText="Lưu kết quả" onOk={() => form.submit()}>
    {error && <Alert type="error" title={error} />}
    <Form form={form} layout="vertical" onFinish={(values) => void submit(values)}>
      {pupil.needsConduct && <Form.Item name="conduct" label="Kết quả rèn luyện trong hè" rules={[{ required: true, message: "Chọn mức rèn luyện" }]}>
        <Select options={modes.conduct.options.map((value) => ({ value, label: labels[value] }))} />
      </Form.Item>}
      {(!pupil.needsConduct || (conduct && conduct !== "FAIL")) && pupil.retakes.map((subject) => <Form.Item key={subject.id}
        label={subject.name} name={[subject.numerical ? "scores" : "outcomes", subject.id]}
        rules={[{ required: true, message: "Nhập kết quả đánh giá lại" }]}>
        {subject.numerical ? <InputNumber min={0} max={10} step={0.1} precision={1} style={{ width: "100%" }} />
          : <Select options={["PASS", "FAIL"].map((value) => ({ value, label: labels[value] }))} />}
      </Form.Item>)}
    </Form>
  </Modal>;
}
