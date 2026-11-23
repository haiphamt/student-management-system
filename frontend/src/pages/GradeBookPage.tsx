import { Alert, Button, Col, DatePicker, Empty, Form, Input, InputNumber, Modal, Popconfirm, Row, Select, Space, Table, Tag, Typography, message } from "antd";
import { useCallback, useState } from "react";
import dayjs, { type Dayjs } from "dayjs";
import { addColumn, getGradebook, getHistory, getWorkflow, lockColumn, saveEntries, semesterLabel, submitRequest, type GradebookStudent, type GradeColumn } from "../api/workflow";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

const gradeFormat = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
type ColumnForm = { scoreTypeId: number; columnNo: number; assessedOn: Dayjs };
type RequestForm = { proposedScore: number; reason: string };

export default function GradeBookPage() {
  const { actor } = useSession();
  const catalog = useRemote(getWorkflow, "Không tải được danh mục bảng điểm");
  const [semester, setSemester] = useState<number>();
  const [classTerm, setClassTerm] = useState<number>();
  const [subject, setSubject] = useState<number>();
  const [revision, setRevision] = useState(0);
  const [drafts, setDrafts] = useState<Record<number, Record<number, number | null>>>({});
  const [working, setWorking] = useState(false);
  const [newColumn, setNewColumn] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false);
  const [request, setRequest] = useState<{ column: GradeColumn; student: GradebookStudent; score: number }>();
  const [columnForm] = Form.useForm<ColumnForm>();
  const [requestForm] = Form.useForm<RequestForm>();
  const [notifications, holder] = message.useMessage();
  const load = useCallback(() => getGradebook({ classTermId: classTerm!, semesterSubjectId: subject! }), [classTerm, subject]);
  const loadChanges = useCallback(() => getHistory({ classTermId: classTerm!, semesterSubjectId: subject! }), [classTerm, subject]);
  const hasSelection = classTerm != null && subject != null;
  const book = useRemote(hasSelection ? load : null, "Không tải được bảng điểm", revision);
  const history = useRemote(historyOpen && hasSelection ? loadChanges : null, "Không tải được lịch sử sửa điểm", revision);
  const write = can(actor, "GRADE_WRITE");
  const lock = can(actor, "GRADE_LOCK");
  const requestChange = can(actor, "GRADE_REQUEST");
  const semesterOpen = catalog.value?.semesters.find((option) => option.id === semester)?.status === "OPEN";
  const selectedAssignments = catalog.value?.assignments ?? [];
  const teacher = actor?.role === "TEACHER";
  const classes = catalog.value?.classes.filter((row) => row.semesterId === semester && (!teacher || selectedAssignments.some((a) => a.classTermId === row.id))) ?? [];
  const subjects = catalog.value?.subjects.filter((row) => row.semesterId === semester && (!teacher || selectedAssignments.some((a) => a.classTermId === classTerm && a.semesterSubjectId === row.id))) ?? [];

  async function perform(action: () => Promise<unknown>, success: string, failure: string, cleanup?: () => void) {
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

  const filters = <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
    <Col xs={24} sm={8}><label htmlFor="grade-semester">Học kỳ</label><Select id="grade-semester" style={{ width: "100%" }} placeholder="Chọn học kỳ" value={semester} loading={catalog.loading} onChange={(id) => { setSemester(id); setClassTerm(undefined); setSubject(undefined); setDrafts({}); }} options={catalog.value?.semesters.map((s) => ({ value: s.id, label: semesterLabel(s) }))} /></Col>
    <Col xs={24} sm={8}><label htmlFor="grade-class">Lớp</label><Select id="grade-class" style={{ width: "100%" }} placeholder="Chọn lớp" value={classTerm} disabled={semester == null} onChange={(id) => { setClassTerm(id); setSubject(undefined); setDrafts({}); }} options={classes.map((c) => ({ value: c.id, label: c.name }))} /></Col>
    <Col xs={24} sm={8}><label htmlFor="grade-subject">Môn học</label><Select id="grade-subject" style={{ width: "100%" }} placeholder="Chọn môn" value={subject} disabled={classTerm == null} onChange={(id) => { setSubject(id); setDrafts({}); }} options={subjects.map((s) => ({ value: s.id, label: s.name }))} /></Col>
  </Row>;

  return <PageCard title="Bảng điểm môn học">
    {holder}
    {filters}
    {(catalog.error || book.error) && <Alert title={catalog.error || book.error} type="error" showIcon style={{ marginBottom: 12 }} />}
    {hasSelection && <Space wrap style={{ marginBottom: 12 }}>
      {write && <Button type="primary" disabled={!semesterOpen || working} onClick={() => { columnForm.resetFields(); setNewColumn(true); }}>Thêm cột điểm</Button>}
      <Button onClick={() => setHistoryOpen(true)}>Lịch sử sửa điểm</Button>
    </Space>}
    {!hasSelection && !catalog.error && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chọn học kỳ, lớp và môn để xem bảng điểm" />}
    {hasSelection && <Table<GradebookStudent> rowKey="id" size="small" scroll={{ x: "max-content" }} loading={book.loading} dataSource={book.value?.students ?? []} pagination={{ pageSize: 15 }}
      columns={[
        { title: "MSHS", key: "studentCode", width: 110, render: (_, student) => student.sourceCode ?? student.id },
        { title: "Họ và tên", dataIndex: "name", width: 170 },
        ...(book.value?.columns ?? []).map((column) => {
          const pending = drafts[column.id];
          const store = Object.fromEntries(column.entries.map((entry) => [entry.studentId, entry.score]));
          return {
            dataIndex: String(column.id), key: column.id, width: 190,
            title: <Space orientation="vertical" size={4}>
              <span>{column.typeName} {column.columnNo} · HS {column.weight}</span>
              <span>{dayjs(column.assessedOn).format("DD/MM/YYYY")}</span>
              <Tag color={column.lockedAt ? "green" : "default"}>{column.lockedAt ? "Đã chốt" : "Nháp"}</Tag>
              {semesterOpen && !column.lockedAt && <Space size={4}>
                {write && <Button size="small" type="primary" disabled={!pending || working} onClick={() => {
                  if (!pending) return;
                  void perform(() => saveEntries(column.id, Object.entries(pending).map(([id, score]) => ({ studentId: Number(id), score }))), "Đã lưu điểm nháp", "Không lưu được điểm", () => setDrafts((all) => {
                    const next = { ...all };
                    delete next[column.id];
                    return next;
                  }));
                }}>Lưu nháp</Button>}
                {lock && <Popconfirm title="Chốt điểm cột này?" description="Điểm đã chốt được sửa qua yêu cầu xét duyệt." disabled={Boolean(pending) || working} onConfirm={() => perform(() => lockColumn(column.id), "Đã chốt điểm", "Không chốt được điểm")}><Button size="small" disabled={Boolean(pending) || working}>Chốt</Button></Popconfirm>}
              </Space>}
            </Space>,
            render: (_: unknown, student: GradebookStudent) => {
              const current: number | undefined = store[student.id];
              if (!column.lockedAt && write && semesterOpen) {
                const value = pending && Object.hasOwn(pending, student.id) ? pending[student.id] : (current ?? null);
                return <InputNumber min={0} max={10} step={0.25} precision={2} disabled={working} aria-label={`Điểm ${student.name}, ${column.typeName} ${column.columnNo}`} value={value} onChange={(score) => setDrafts((old) => ({ ...old, [column.id]: { ...old[column.id], [student.id]: score } }))} />;
              }
              return <Space wrap>
                <span>{current ?? "–"}</span>
                {column.lockedAt && requestChange && current != null && <Button type="link" size="small" onClick={() => { setRequest({ column, student, score: current }); requestForm.resetFields(); }}>Đề nghị sửa</Button>}
              </Space>;
            },
          };
        }),
        {
          title: "Điểm TB", dataIndex: "subjectAverage", key: "subjectAverage", align: "right", width: 132,
          render: (_, student) => student.subjectAverage == null
            ? <Typography.Text type="secondary">Chưa đủ điểm</Typography.Text>
            : <Typography.Text strong>{gradeFormat.format(student.subjectAverage)}</Typography.Text>,
        },
      ]}
    />}
    <Modal title="Thêm cột điểm" open={newColumn} onCancel={() => setNewColumn(false)} okText="Thêm" cancelText="Hủy" confirmLoading={working} onOk={() => columnForm.submit()}>
      <Form<ColumnForm> form={columnForm} layout="vertical" initialValues={{ columnNo: 1, assessedOn: dayjs() }} onFinish={(values) => void perform(() => addColumn({ classTermId: classTerm!, semesterSubjectId: subject!, ...values, assessedOn: values.assessedOn.format("YYYY-MM-DD") }), "Đã thêm cột điểm", "Không thêm được cột điểm", () => setNewColumn(false))}>
        <Form.Item name="scoreTypeId" label="Loại kiểm tra" rules={[{ required: true }]}><Select options={catalog.value?.scoreTypes.map((t) => ({ value: t.id, label: `${t.name} · Hệ số ${t.weight}` }))} /></Form.Item>
        <Form.Item name="columnNo" label="Số thứ tự cột" rules={[{ required: true }]}><InputNumber min={1} precision={0} style={{ width: "100%" }} /></Form.Item>
        <Form.Item name="assessedOn" label="Ngày kiểm tra" rules={[{ required: true }]}><DatePicker format="DD/MM/YYYY" style={{ width: "100%" }} /></Form.Item>
      </Form>
    </Modal>
    <Modal title="Đề nghị sửa điểm" open={Boolean(request)} onCancel={() => setRequest(undefined)} okText="Gửi đề nghị" cancelText="Hủy" confirmLoading={working} onOk={() => requestForm.submit()}>
      {request && <p>{request.student.name} · {request.column.typeName} {request.column.columnNo} · Điểm hiện tại: <strong>{request.score}</strong></p>}
      <Form<RequestForm> form={requestForm} layout="vertical" onFinish={(values) => {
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
        { title: "Điểm cũ", dataIndex: "oldScore" }, { title: "Điểm mới", dataIndex: "newScore" },
        { title: "Người duyệt", dataIndex: "reviewedBy" }, { title: "Thời điểm", render: (_, row) => (row.changedAt ?? row.appliedAt) ? dayjs(row.changedAt ?? row.appliedAt).format("DD/MM/YYYY HH:mm") : "–" },
      ]} />
    </Modal>
  </PageCard>;
}
