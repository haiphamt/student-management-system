import { Alert, Button, Col, DatePicker, Empty, Form, Input, InputNumber, Modal, Popconfirm, Row, Select, Space, Table, Tag, Typography, message } from "antd";
import { useSearchParams } from "react-router-dom";
import { isAxiosError } from "axios";
import { useCallback, useEffect, useState } from "react";
import dayjs, { type Dayjs } from "dayjs";
import { addColumn, getGradebook, getHistory, getWorkflow, lockColumn, saveEntries, semesterLabel, submitRequest, type GradebookStudent, type GradeColumn } from "../api/workflow";
import { problem } from "../api/requests";
import { exportGradeExcel } from "../api/gradeExcel";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import StatusNotice from "../components/StatusNotice";
import { useRemote } from "../components/useRemote";
import { displayStudentCode } from "../types";
import GradeRuleDialog from "./GradeRuleDialog";
import GradeExcelDialog from "./GradeExcelDialog";
import "./GradeBookPage.css";

const gradeFormat = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
type ColumnForm = { scoreTypeId: number; columnNo: number; assessedOn: Dayjs };
type RequestForm = { proposedScore: number; reason: string };
type GradeSelection = { semester?: number; classTerm?: number; subject?: number };
type DraftCell = { value: string; issue?: string };
type GradeIssue = { studentId: number; message: string };
type ParsedScore = { score: number | null; error?: undefined } | { score?: undefined; error: string };

function parseScore(value: string): ParsedScore {
  const text = value.trim();
  if (text.toUpperCase()==="V") return { score: 0 };
  if (!text) return { score: null };
  const match = /^-?(?:\d+(?:[.,](\d+))?|[.,](\d+))$/.exec(text);
  if (!match) return { error: "Nhập điểm bằng số." };
  const score = Number(text.replace(",", "."));
  if (score < 0 || score > 10) return { error: "Điểm phải từ 0 đến 10." };
  if ((match[1] ?? match[2] ?? "").length > 2) return { error: "Điểm có tối đa 2 chữ số thập phân." };
  return { score };
}

function validationIssues(error: unknown): GradeIssue[] {
  if (!isAxiosError<{ issues?: unknown }>(error) || error.response?.status !== 400) return [];
  const issues = error.response.data?.issues;
  if (!Array.isArray(issues)) return [];
  return issues.filter((issue): issue is GradeIssue =>
    Number.isInteger(issue?.studentId) && typeof issue?.message === "string" && issue.message.trim().length > 0);
}

const scoreInputId = (columnId: number, studentId: number) => `grade-score-${columnId}-${studentId}`;

export default function GradeBookPage() {
  const { actor } = useSession();
  const [query] = useSearchParams();
  const catalog = useRemote(getWorkflow, "Không tải được danh mục bảng điểm");
  const [manualSelection, setManualSelection] = useState<GradeSelection>();
  const [revision, setRevision] = useState(0);
  const [drafts, setDrafts] = useState<Record<number, Record<number, DraftCell>>>({});
  const [pagination, setPagination] = useState({ current: 1, pageSize: 15 });
  const [focusCell, setFocusCell] = useState<{ columnId: number; studentId: number }>();
  const [working, setWorking] = useState(false);
  const [newColumn, setNewColumn] = useState(false);
  const [rulesOpen,setRulesOpen] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [excelOpen, setExcelOpen] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [request, setRequest] = useState<{ column: GradeColumn; student: GradebookStudent; score: number | null }>();
  const [columnForm] = Form.useForm<ColumnForm>();
  const [requestForm] = Form.useForm<RequestForm>();
  const [notifications, holder] = message.useMessage();
  const teacher = actor?.role === "TEACHER";
  const assignments = catalog.value?.assignments ?? [];
  const linkedClass = catalog.value?.classes.find(row => row.id === Number(query.get("classTermId")));
  const linkedSubject = catalog.value?.subjects.find(row => row.id === Number(query.get("semesterSubjectId")));
  const linkedScope = linkedClass && linkedSubject && linkedClass.semesterId === linkedSubject.semesterId
    && (!teacher || assignments.some(item => item.classTermId === linkedClass.id && item.semesterSubjectId === linkedSubject.id))
    ? { semester: linkedClass.semesterId, classTerm: linkedClass.id, subject: linkedSubject.id } : undefined;
  const singleAssignment = teacher && assignments.length === 1 ? assignments[0] : undefined;
  const assignedClass = catalog.value?.classes.find((row) => row.id === singleAssignment?.classTermId);
  const assignedSubject = catalog.value?.subjects.find((row) => row.id === singleAssignment?.semesterSubjectId);
  const defaultSelection = assignedClass && assignedSubject && assignedClass.semesterId === assignedSubject.semesterId
    && catalog.value?.semesters.some((row) => row.id === assignedClass.semesterId)
    ? { semester: assignedClass.semesterId, classTerm: assignedClass.id, subject: assignedSubject.id }
    : {};
  const { semester, classTerm, subject } = manualSelection ?? linkedScope ?? defaultSelection;
  const load = useCallback(() => getGradebook({ classTermId: classTerm!, semesterSubjectId: subject! }), [classTerm, subject]);
  const loadChanges = useCallback(() => getHistory({ classTermId: classTerm!, semesterSubjectId: subject! }), [classTerm, subject]);
  const hasSelection = classTerm != null && subject != null;
  const book = useRemote(hasSelection ? load : null, "Không tải được bảng điểm", revision);
  const loadError = catalog.error || book.error;
  const history = useRemote(historyOpen && hasSelection ? loadChanges : null, "Không tải được lịch sử sửa điểm", revision);
  const write = can(actor, "GRADE_WRITE");
  const lock = can(actor, "GRADE_LOCK");
  const requestChange = can(actor, "GRADE_REQUEST");
  const gradeEntryDeadline = book.value?.gradeEntryDeadline;
  const deadlineReached = book.value?.deadlineReached;
  const entryClosed = book.value?.entryClosed;
  const deadlineRemaining = book.value?.gradeDeadlineRemainingMs;
  const openForEntry = book.value?.entryOpen ?? false;
  const excelScope = classTerm != null && subject != null ? { classTermId: classTerm, semesterSubjectId: subject } : undefined;
  const manualDrafts = Object.keys(drafts).length > 0;
  const canImportExcel = openForEntry && book.value?.columns.some((column) => !column.lockedAt);
  const classes = catalog.value?.classes.filter((row) => row.semesterId === semester && (!teacher || assignments.some((a) => a.classTermId === row.id))) ?? [];
  const subjects = catalog.value?.subjects.filter((row) => row.semesterId === semester && (!teacher || assignments.some((a) => a.classTermId === classTerm && a.semesterSubjectId === row.id))) ?? [];

  useEffect(() => {
    if (!gradeEntryDeadline || entryClosed || deadlineRemaining == null) return;
    const refresh = window.setTimeout(() => setRevision((old) => old + 1),
      Math.min(deadlineRemaining + 750, 2_147_483_647));
    return () => window.clearTimeout(refresh);
  }, [gradeEntryDeadline, entryClosed, deadlineRemaining, revision]);

  useEffect(() => {
    if (focusCell && !working) document.getElementById(scoreInputId(focusCell.columnId, focusCell.studentId))?.focus();
  }, [focusCell, working]);

  async function perform(action: () => Promise<unknown>, success: string, failure: string, cleanup?: () => void) {
    setFocusCell(undefined);
    setWorking(true);
    try {
      await action();
      cleanup?.();
      setRevision((old) => old + 1);
      notifications.success(success);
    } catch (error) {
      notifications.error(problem(error, failure));
    } finally {
      setWorking(false);
    }
  }

  function select(next: GradeSelection) {
    setManualSelection(next);
    setExcelOpen(false);
    setDrafts({});
    setPagination((old) => ({ ...old, current: 1 }));
    setFocusCell(undefined);
  }

  async function exportExcel() {
    if (!excelScope || exporting) return;
    setExporting(true);
    try {
      await exportGradeExcel(excelScope);
    } catch (error) {
      notifications.error(error instanceof Error ? error.message : "Không xuất được bảng điểm Excel.");
    } finally {
      setExporting(false);
    }
  }

  function showScoreErrors(columnId: number, studentIds: number[]) {
    const affected = new Set(studentIds);
    const students = book.value?.students ?? [];
    const first = students.findIndex(({ id }) => affected.has(id));
    const student = students[first];
    if (student) {
      setPagination((old) => ({ ...old, current: Math.floor(first / old.pageSize) + 1 }));
      setFocusCell({ columnId, studentId: student.id });
    }
    notifications.error("Kiểm tra các ô điểm được đánh dấu trong cột này.");
  }

  async function saveColumn(columnId: number) {
    const pending = drafts[columnId];
    if (!pending || working) return;
    const entries: { studentId: number; score: number | null; absentZero: boolean }[] = [];
    const invalid: number[] = [];
    for (const [id, { value }] of Object.entries(pending)) {
      const studentId = Number(id);
      const parsed = parseScore(value);
      if (parsed.error !== undefined) invalid.push(studentId);
      else entries.push({ studentId, score: parsed.score, absentZero: value.trim().toUpperCase()==="V" });
    }
    if (invalid.length) {
      showScoreErrors(columnId, invalid);
      return;
    }

    setFocusCell(undefined);
    setWorking(true);
    try {
      await saveEntries(columnId, entries);
      setDrafts((all) => {
        const next = { ...all };
        delete next[columnId];
        return next;
      });
      setRevision((old) => old + 1);
      notifications.success("Đã lưu điểm nháp");
    } catch (error) {
      const issues = validationIssues(error).filter(({ studentId }) => Object.hasOwn(pending, studentId));
      if (issues.length) {
        const byStudent = new Map(issues.map(({ studentId, message }) => [studentId, message]));
        setDrafts((all) => ({ ...all, [columnId]: Object.fromEntries(
          Object.entries(pending).map(([id, { value }]) => [id, { value, issue: byStudent.get(Number(id)) }]),
        ) }));
        showScoreErrors(columnId, issues.map(({ studentId }) => studentId));
      } else {
        notifications.error(problem(error, "Không lưu được điểm"));
      }
    } finally {
      setWorking(false);
    }
  }

  const noAssignments = teacher && catalog.value && assignments.length === 0;
  const filters = <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
    <Col xs={24} sm={12} lg={8}><label htmlFor="grade-semester">Học kỳ</label><Select id="grade-semester" style={{ width: "100%" }} placeholder="Chọn học kỳ" value={semester} loading={catalog.loading} disabled={working} onChange={(id) => select({ semester: id })} options={catalog.value?.semesters.map((s) => ({ value: s.id, label: semesterLabel(s) }))} /></Col>
    <Col xs={24} sm={12} lg={8}><label htmlFor="grade-class">Lớp</label><Select id="grade-class" style={{ width: "100%" }} placeholder="Chọn lớp" value={classTerm} disabled={working || semester == null} onChange={(id) => select({ semester, classTerm: id })} options={classes.map((c) => ({ value: c.id, label: c.name }))} /></Col>
    <Col xs={24} sm={12} lg={8}><label htmlFor="grade-subject">Môn học</label><Select id="grade-subject" style={{ width: "100%" }} placeholder="Chọn môn" value={subject} disabled={working || classTerm == null} onChange={(id) => select({ semester, classTerm, subject: id })} options={subjects.map((s) => ({ value: s.id, label: s.name }))} /></Col>
  </Row>;

  return <PageCard title="Bảng điểm môn học">
    {holder}
    {filters}
    {!!book.value?.missingRequired?.length && <Alert type="warning" showIcon style={{ marginBottom: 12 }}
      title="Cột bắt buộc chưa được tạo"
      description={book.value.missingRequired.map(slot => slot.name + " " + slot.number).join(", ")} />}
    {loadError && <div style={{ marginBottom: 12 }}>
      <StatusNotice banner kind="error" title={loadError} />
    </div>}
    {gradeEntryDeadline && <p>{deadlineReached ? "Đã hết hạn nhập điểm" : "Hạn nhập điểm"} · {dayjs(gradeEntryDeadline).format("DD/MM/YYYY HH:mm")} (giờ Việt Nam)</p>}
    {rulesOpen && book.value && excelScope && <GradeRuleDialog scope={excelScope} book={book.value}
      description={[subjects.find(m=>m.id===subject)?.name,classes.find(c=>c.id===classTerm)?.name,
        ...catalog.value!.semesters.filter(s=>s.id===semester).map(semesterLabel)].join(" · ")}
      types={catalog.value?.scoreTypes ?? []} onClose={() => setRulesOpen(false)} onSaved={() => {
        setRulesOpen(false); setRevision(n => n+1); notifications.success("Đã áp dụng cách tính điểm");
      }} />}
    {hasSelection && <Space wrap style={{ marginBottom: 12 }}>
      {write && <Button type="primary" disabled={!openForEntry || working} onClick={() => { columnForm.resetFields(); setNewColumn(true); }}>Thêm cột điểm</Button>}
      {teacher && write && openForEntry && <Button disabled={working || manualDrafts} onClick={() => setRulesOpen(true)}>Cách tính và chọn điểm cao nhất</Button>}
      <Button onClick={() => setHistoryOpen(true)}>Lịch sử sửa điểm</Button>
      {write && <Button disabled={!canImportExcel || manualDrafts || working} onClick={() => setExcelOpen(true)}>Nhập Excel</Button>}
      <Button disabled={!book.value || book.loading || working} loading={exporting} onClick={() => void exportExcel()}>Xuất Excel</Button>
    </Space>}
    {book.value && <>
      <p>Trung bình môn = tổng (điểm × hệ số) / tổng hệ số. Dấu – là thiếu điểm. Điểm 0 vẫn được tính.</p>
      {!!book.value.rules?.length && <p>{book.value.rules.map(rule => <Tag key={rule.scoreTypeId}>
        {rule.name} · hệ số {rule.weight} · {rule.bestCount ? `✓ lấy ${rule.bestCount} điểm cao nhất mỗi học sinh` : "tất cả các lần"}
      </Tag>)}</p>}
    </>}
    {write && openForEntry && <Typography.Paragraph type="secondary">
      Dán nhiều điểm cùng loại bằng dấu chấm phẩy, ví dụ 7,5; 8; 9. Ô trống là chưa nhập. Nhập 0 cho bài được 0 điểm hoặc V để xác nhận vắng tính 0.
    </Typography.Paragraph>}
    {manualDrafts && canImportExcel && <Typography.Paragraph type="secondary">Lưu các ô điểm đang nhập trước khi nhập Excel.</Typography.Paragraph>}
    {excelOpen && excelScope && <GradeExcelDialog scope={excelScope} onClose={() => setExcelOpen(false)} onSaved={(count) => {
      setExcelOpen(false);
      setRevision((current) => current + 1);
      notifications.success(`Đã lưu nháp ${count} ô điểm từ Excel`);
    }} />}
    {!hasSelection && !catalog.loading && !catalog.error && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE}
      description={noAssignments ? <>
        <strong>Bạn chưa được phân công giảng dạy</strong><br />
        <Typography.Text type="secondary">Liên hệ giáo vụ để kiểm tra phân công lớp và môn học.</Typography.Text>
      </> : "Chọn học kỳ, lớp và môn để xem bảng điểm"} />}
    {book.value && book.value.students.length > 0 && book.value.columns.length === 0 && <Typography.Paragraph type="secondary">
      Chưa có cột điểm.{write && openForEntry && " Chọn Thêm cột điểm để bắt đầu nhập điểm."}
    </Typography.Paragraph>}
    {hasSelection && !book.error && <Table<GradebookStudent> rowKey="id" size="small" scroll={{ x: "max-content" }} loading={book.loading} dataSource={book.value?.students ?? []}
      pagination={{ ...pagination, onChange: (current, pageSize) => { setPagination({ current, pageSize }); setFocusCell(undefined); } }}
      locale={book.value?.students.length === 0 ? { emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={<>
        <strong>Lớp chưa có học sinh</strong><br />
        <Typography.Text type="secondary">Giáo vụ cần lập danh sách lớp trước khi giáo viên có thể nhập điểm.</Typography.Text>
      </>} /> } : undefined}
      columns={[
        { title: "MSHS", key: "studentCode", width: 104, fixed: "left", render: (_, student) => displayStudentCode(student) },
        { title: "Họ và tên", dataIndex: "name", width: 170 },
        ...(book.value?.columns ?? []).map((column) => {
          const pending = drafts[column.id];
          const store = Object.fromEntries(column.entries.map((entry) => [entry.studentId, entry.score]));
          const absences = new Set(column.entries.filter(e=>e.absentZero).map(e=>e.studentId));
          const final = Boolean(column.lockedAt || entryClosed);
          const eligible = new Set(column.eligibleStudentIds);
          return {
            dataIndex: String(column.id), key: column.id, width: 190,
            title: <Space orientation="vertical" size={6}>
              <div className="sms-grade-column-title">
                <span>{column.typeName === "Thường xuyên" ? "TX" : column.typeName} {column.columnNo}</span>
                <small>{book.value?.rules.find(r=>r.scoreTypeId===column.scoreTypeId)?.groupAverage ? "TB nhóm " : ""}×{column.weight}</small>
              </div>
              {openForEntry && !final && <Space size={4}>
                {write && <Button size="small" type="primary" disabled={!pending || working} onClick={() => void saveColumn(column.id)}>Lưu nháp</Button>}
                {lock && !gradeEntryDeadline && <Popconfirm title="Công bố điểm cột này?" description="Điểm đã công bố được sửa qua yêu cầu xét duyệt." disabled={Boolean(pending) || working} onConfirm={() => perform(() => lockColumn(column.id), "Đã công bố điểm", "Không công bố được điểm")}><Button size="small" disabled={Boolean(pending) || working}>Công bố</Button></Popconfirm>}
              </Space>}
            </Space>,
            render: (_: unknown, student: GradebookStudent) => {
              const current: number | undefined = store[student.id];
              if (!final && write && openForEntry && eligible.has(student.id)) {
                const draft = pending?.[student.id];
                const issue = draft && (parseScore(draft.value).error ?? draft.issue);
                const id = scoreInputId(column.id, student.id);
                return <div style={{ width: 145, maxWidth: "100%" }}>
                  <Input placeholder="–" suffix={!pending && student.selected?.includes(column.id) ? "✓" : undefined} id={id} disabled={working} status={issue ? "error" : undefined}
                    aria-label={`Điểm ${student.name}, ${column.typeName} ${column.columnNo}`}
                    aria-invalid={issue ? true : undefined} aria-describedby={issue ? `${id}-error` : undefined}
                    onPaste={event=>{
                      const text=event.clipboardData.getData("text");
                      if (!text.includes(";")) return;
                      event.preventDefault();
                      const values=text.split(";").map(v=>v.trim());
                      const targets=book.value!.columns.filter(c=>c.scoreTypeId===column.scoreTypeId && c.columnNo>=column.columnNo).slice(0,values.length);
                      if (values.some(v=>!v || parseScore(v).error) || targets.length!==values.length ||
                        targets.some(c=>c.lockedAt || !c.eligibleStudentIds.includes(student.id))) {
                        notifications.error("Kiểm tra điểm và số cột liên tiếp có thể nhập của cùng loại.");
                        return;
                      }
                      setDrafts(old=>{
                        const next={...old};
                        targets.forEach((c,i)=>{next[c.id]={...old[c.id],[student.id]:{value:values[i]}};});
                        return next;
                      });
                    }}
                    value={draft?.value ?? (absences.has(student.id) ? "V" : String(current ?? ""))}
                    onChange={(event) => {
                      const value = event.currentTarget.value;
                      setDrafts((old) => ({ ...old, [column.id]: { ...old[column.id], [student.id]: { value } } }));
                    }} />
                  {issue && <Typography.Text id={`${id}-error`} type="danger" role="alert" style={{ display: "block", marginTop: 4 }}>{issue}</Typography.Text>}
                </div>;
              }
              const [whole, fraction] = current == null ? [] : gradeFormat.format(current).split(",");
              return <div className="sms-grade-cell">
                {absences.has(student.id) ? <span>Vắng (0)</span> : current == null ? <span className="sms-grade-missing">–</span>
                  : <span className="sms-grade-value">
                    <span aria-label={student.selected?.includes(column.id) ? "Được chọn" : undefined}>{student.selected?.includes(column.id) && "✓"}</span>
                    <span>{whole}</span><span>{fraction && `,${fraction}`}</span>
                  </span>}
                {final && requestChange && eligible.has(student.id) && <Button type="link" size="small" className="sms-grade-request" onClick={() => { setRequest({ column, student, score: current ?? null }); requestForm.resetFields(); }}>
                  {current == null ? "Đề nghị bổ sung" : "Đề nghị sửa"}
                </Button>}
              </div>;
            },
          };
        }),
        {
          title: "Điểm TB", fixed: "right", dataIndex: "subjectAverage", key: "subjectAverage", align: "right", width: 132,
          render: (_, student) => student.subjectAverage == null
            ? <Typography.Text type="secondary" title="Chưa đủ điểm">–</Typography.Text>
            : <Typography.Text strong>{gradeFormat.format(student.subjectAverage)}{!student.finalized && " (nháp)"}</Typography.Text>,
        },
      ]}
    />}
    <Modal className="sms-form-dialog" title="Thêm cột điểm" open={newColumn} onCancel={() => setNewColumn(false)} okText="Thêm" cancelText="Hủy" confirmLoading={working} onOk={() => columnForm.submit()}>
      <Form<ColumnForm> form={columnForm} layout="vertical" size="large" initialValues={{ columnNo: 1, assessedOn: dayjs() }} onFinish={(values) => void perform(() => addColumn({ classTermId: classTerm!, semesterSubjectId: subject!, ...values, assessedOn: values.assessedOn.format("YYYY-MM-DD") }), "Đã thêm cột điểm", "Không thêm được cột điểm", () => setNewColumn(false))}>
        <Form.Item name="scoreTypeId" label="Loại kiểm tra" rules={[{ required: true }]}><Select options={[...new Map([...(catalog.value?.scoreTypes ?? []), ...(book.value?.rules ?? []).map(r => ({ ...r,id:r.scoreTypeId }))].map(t => [t.id,t])).values()].map((t) => ({ value: t.id, label: `${t.name} · Hệ số ${t.weight}` }))} /></Form.Item>
        <Form.Item name="columnNo" label="Số thứ tự cột" extra="Đánh số từ 1 theo từng loại kiểm tra." rules={[{ required: true }]}><InputNumber min={1} max={30} precision={0} style={{ width: "100%" }} /></Form.Item>
        <Form.Item name="assessedOn" label="Ngày kiểm tra" rules={[{ required: true }]}><DatePicker format="DD/MM/YYYY" style={{ width: "100%" }} /></Form.Item>
      </Form>
    </Modal>
    <Modal className="sms-form-dialog" title="Đề nghị sửa điểm" open={Boolean(request)} onCancel={() => setRequest(undefined)} okText="Gửi đề nghị" cancelText="Hủy" confirmLoading={working} onOk={() => requestForm.submit()}>
      {request && <p>{request.student.name} · {request.column.typeName} {request.column.columnNo} · Điểm hiện tại: <strong>{request.score ?? "Chưa nhập"}</strong></p>}
      <Form<RequestForm> form={requestForm} layout="vertical" size="large" onFinish={(values) => {
        if (request) void perform(() => submitRequest({ scoreSheetId: request.column.id, studentId: request.student.id, ...values }), "Đã gửi đề nghị sửa điểm", "Không gửi được đề nghị", () => setRequest(undefined));
      }}>
        <Form.Item name="proposedScore" label="Điểm đề nghị" rules={[{ required: true }, { type: "number", min: 0, max: 10 }]}><InputNumber style={{ width: "100%" }} min={0} max={10} precision={2} /></Form.Item>
        <Form.Item name="reason" label="Lý do sửa điểm" rules={[{ required: true, whitespace: true }]}><Input.TextArea rows={3} maxLength={500} showCount /></Form.Item>
      </Form>
    </Modal>
    <Modal title="Lịch sử sửa điểm" open={historyOpen} width={760} onCancel={() => setHistoryOpen(false)} footer={<Button onClick={() => setHistoryOpen(false)}>Đóng</Button>}>
      {history.error && <Alert title={history.error} type="error" showIcon />}
      <Table rowKey={(row) => row.id ?? row.requestId} size="small" loading={history.loading} dataSource={history.value ?? []} pagination={{ pageSize: 8 }} scroll={{ x: "max-content" }} columns={[
        { title: "Đơn", dataIndex: "requestId" }, { title: "Học sinh", dataIndex: "studentName" },
        { title: "Điểm cũ", dataIndex: "oldScore", render: (value: number | null) => value ?? "Chưa nhập" }, { title: "Điểm mới", dataIndex: "newScore" },
        { title: "Người duyệt", dataIndex: "reviewedBy" }, { title: "Thời điểm", render: (_, row) => (row.changedAt ?? row.appliedAt) ? dayjs(row.changedAt ?? row.appliedAt).format("DD/MM/YYYY HH:mm") : "–" },
      ]} />
    </Modal>
  </PageCard>;
}
