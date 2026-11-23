import { Alert, Button, Col, Empty, Form, Modal, Popconfirm, Row, Select, Space, Table, message } from "antd";
import type { ColumnsType } from "antd/es/table";
import { useCallback, useMemo, useState } from "react";
import dayjs from "dayjs";
import { addStudentToClass, cloneClassTerm, confirmRosterImport, getClassTerm, previewRosterCopy, previewRosterImport, removeClassDetail, type CopyRoster, type RosterPreview } from "../api/classes";
import { getSchoolYear, getSchoolYears } from "../api/schoolYears";
import { getStudents } from "../api/students";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";
import { GENDER_LABEL, type ClassDetail } from "../types";

type CopyTarget = { yearId: number; classId: number; term: number };
type PreviewDialog = { kind: "excel"; result: RosterPreview; classId: number; term: number } | { kind: "copy"; result: RosterPreview; body: CopyRoster };
const terms = [1, 2].map((value) => ({ value, label: `Học kỳ ${value}` }));

export default function ClassListPage() {
  const { actor } = useSession();
  const write = can(actor, "ROSTER_WRITE");
  const studentView = can(actor, "STUDENT_VIEW");
  const [year, setYear] = useState<number>();
  const [classId, setClassId] = useState<number>();
  const [term, setTerm] = useState<number>();
  const [revision, setRevision] = useState(0);
  const [keyword, setKeyword] = useState("");
  const [busy, setBusy] = useState(false);
  const [importOpen, setImportOpen] = useState(false);
  const [file, setFile] = useState<File>();
  const [copyOpen, setCopyOpen] = useState(false);
  const [copyForm] = Form.useForm<CopyTarget>();
  const targetYear = Form.useWatch("yearId", copyForm);
  const targetTerm = Form.useWatch("term", copyForm);
  const [preview, setPreview] = useState<PreviewDialog>();
  const [messages, holder] = message.useMessage();
  const yearList = useRemote(getSchoolYears, "Không tải được năm học");
  const loadYear = useCallback(() => getSchoolYear(year!), [year]);
  const loadTarget = useCallback(() => getSchoolYear(targetYear!), [targetYear]);
  const loadRoster = useCallback(() => getClassTerm(classId!, term!), [classId, term]);
  const loadStudents = useCallback(() => getStudents({ page: 0, size: 30, keyword }), [keyword]);
  const detail = useRemote(year != null ? loadYear : null, "Không tải được lớp");
  const target = useRemote(copyOpen && targetYear != null ? loadTarget : null, "Không tải được lớp đích");
  const ready = classId != null && term != null;
  const roster = useRemote(ready ? loadRoster : null, "Không tải được danh sách lớp", revision);
  const students = useRemote(ready && write && studentView ? loadStudents : null, "Không tải được học sinh");
  const registered = useMemo(() => new Set((roster.value?.classDetail ?? []).map((r) => r.student.id)), [roster.value]);
  const yearOptions = yearList.value?.map((r) => ({ value: r.id, label: r.year }));
  const classOptions = detail.value?.grades.flatMap((r) => r.classes).map((r) => ({ value: r.id, label: r.name }));
  const targets = target.value?.grades.flatMap((r) => r.classes).map((r) => ({ value: r.id, label: r.name }));

  async function perform(action: () => Promise<unknown>, onDone: () => void, failure: string) {
    setBusy(true);
    try {
      await action();
      onDone();
    } catch (error) {
      messages.error(problem(error, failure));
    } finally {
      setBusy(false);
    }
  }

  function reload(text: string) {
    setRevision((old) => old + 1);
    messages.success(text);
  }

  async function scanExcel() {
    if (!file || classId == null || term == null) return;
    await perform(async () => {
      const result = await previewRosterImport(classId, term, file);
      setPreview({ kind: "excel", result, classId, term });
    }, () => setImportOpen(false), "Không đọc được tệp Excel");
  }

  async function scanCopy(values: CopyTarget) {
    if (classId == null || term == null) return;
    if (values.yearId === year && values.term === term) {
      messages.warning("Chọn lớp ở học kỳ khác");
      return;
    }
    const body = { sourceClassId: classId, sourceTerm: term, targetClassId: values.classId, targetTerm: values.term, isOverride: false };
    await perform(async () => {
      const result = await previewRosterCopy(body);
      setPreview({ kind: "copy", result, body });
    }, () => setCopyOpen(false), "Không kiểm tra được lớp sao chép");
  }

  async function applyPreview() {
    if (!preview?.result.valid) return;
    await perform(() => preview.kind === "excel"
      ? confirmRosterImport(preview.classId, preview.term, preview.result.studentIds)
      : cloneClassTerm(preview.body), () => { setPreview(undefined); reload("Đã lưu danh sách lớp"); }, "Không lưu được danh sách lớp");
  }

  const columns: ColumnsType<ClassDetail> = [
    { title: "MSHS", dataIndex: ["student", "id"], width: 80 },
    { title: "Họ và tên", dataIndex: ["student", "name"] },
    { title: "Ngày sinh", render: (_, item) => item.student.dob ? dayjs(item.student.dob).format("DD/MM/YYYY") : "–" },
    { title: "Giới tính", render: (_, item) => GENDER_LABEL[item.student.gender] },
    { title: "Email", dataIndex: ["student", "email"] },
    { title: "Địa chỉ", dataIndex: ["student", "address"] },
    ...(write ? [{ title: "Hành động", render: (_: unknown, item: ClassDetail) => <Popconfirm title="Xóa học sinh khỏi danh sách lớp?" onConfirm={() => perform(() => removeClassDetail(item.id), () => reload("Đã xóa khỏi danh sách"), "Không xóa được học sinh khỏi lớp")}><Button danger type="link" size="small" disabled={busy}>Xóa</Button></Popconfirm> }] : []),
  ];

  return <PageCard title="Lập danh sách lớp">
    {holder}
    <div className="print-hide">
      <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
        <Col xs={24} sm={8}><label htmlFor="roster-year">Năm học</label><Select id="roster-year" value={year} style={{ width: "100%" }} placeholder="Chọn năm học" loading={yearList.loading} options={yearOptions} onChange={(value) => { setYear(value); setClassId(undefined); setTerm(undefined); }} /></Col>
        <Col xs={24} sm={8}><label htmlFor="roster-class">Lớp</label><Select id="roster-class" value={classId} style={{ width: "100%" }} placeholder="Chọn lớp" disabled={year == null} loading={detail.loading} options={classOptions} onChange={setClassId} /></Col>
        <Col xs={24} sm={8}><label htmlFor="roster-term">Học kỳ</label><Select id="roster-term" value={term} style={{ width: "100%" }} placeholder="Chọn học kỳ" disabled={classId == null} options={terms} onChange={setTerm} /></Col>
      </Row>
      {(yearList.error || detail.error || roster.error || students.error) && <Alert type="error" showIcon title={yearList.error || detail.error || roster.error || students.error} style={{ marginBottom: 12 }} />}
      {ready && <Space wrap style={{ marginBottom: 12 }}>
        {write && studentView && <Select<number> showSearch filterOption={false} value={undefined} aria-label="Thêm học sinh vào lớp" disabled={busy} loading={students.loading} style={{ width: 230 }} placeholder="Tìm và thêm học sinh" onSearch={setKeyword} options={(students.value?.content ?? []).filter((s) => !registered.has(s.id)).map((s) => ({ value: s.id, label: `${s.id} · ${s.name}` }))} onChange={(id) => { if (classId != null && term != null) void perform(() => addStudentToClass(classId, term, id), () => reload("Đã thêm học sinh"), "Không thêm được học sinh"); }} />}
        {write && <Button type="primary" disabled={busy} onClick={() => { setFile(undefined); setImportOpen(true); }}>Nhập Excel</Button>}
        {write && <Button disabled={busy} onClick={() => { copyForm.resetFields(); setCopyOpen(true); }}>Sao chép lớp</Button>}
        <Button disabled={!roster.value} onClick={() => window.print()}>In danh sách</Button>
      </Space>}
    </div>
    {ready ? <div className="report-print">
      {roster.value && <p><strong>{yearOptions?.find((item) => item.value === year)?.label} · {roster.value.aclass.name} · Học kỳ {term}</strong> · Sĩ số: {roster.value.classDetail.length}</p>}
      <Table rowKey="id" size="small" columns={columns} dataSource={roster.value?.classDetail ?? []} loading={roster.loading} scroll={{ x: "max-content" }} pagination={false} />
    </div> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chọn năm học, lớp và học kỳ để xem danh sách" />}
    <Modal title="Nhập danh sách lớp từ Excel" open={importOpen} okText="Kiểm tra tệp" cancelText="Hủy" onCancel={() => setImportOpen(false)} onOk={() => void scanExcel()} okButtonProps={{ disabled: file == null }} confirmLoading={busy} destroyOnHidden>
      <p>Dùng trang tính đầu tiên. Dòng tiêu đề có một cột <strong>MSHS</strong>, mỗi dòng dữ liệu ghi một mã học sinh. Hỗ trợ .xlsx và .xls, tối đa 500 dòng và 2 MB.</p>
      <label htmlFor="roster-file">Tệp Excel</label>
      <input id="roster-file" type="file" accept=".xlsx,.xls" style={{ display: "block", marginTop: 6, maxWidth: "100%" }} onChange={(event) => {
        const selected = event.target.files?.[0];
        if (selected && selected.size > 2 * 1024 * 1024) { messages.warning("Tệp vượt quá 2 MB"); event.target.value = ""; setFile(undefined); return; }
        setFile(selected);
      }} />
    </Modal>
    <Modal title="Sao chép lớp sang học kỳ khác" open={copyOpen} okText="Xem trước" cancelText="Hủy" onCancel={() => setCopyOpen(false)} onOk={() => copyForm.submit()} confirmLoading={busy} forceRender>
      {target.error && <Alert type="error" showIcon title={target.error} />}
      <Form<CopyTarget> form={copyForm} layout="vertical" onFinish={scanCopy}>
        <Form.Item name="yearId" label="Năm học đích" rules={[{ required: true }]}><Select options={yearOptions} onChange={() => copyForm.setFieldsValue({ classId: undefined, term: undefined })} /></Form.Item>
        <Form.Item name="term" label="Học kỳ đích" rules={[{ required: true }]}><Select disabled={targetYear == null} options={terms.filter((item) => targetYear !== year || item.value !== term)} /></Form.Item>
        <Form.Item name="classId" label="Lớp đích" rules={[{ required: true }]}><Select disabled={targetTerm == null} loading={target.loading} options={targets} /></Form.Item>
        <p>Học sinh đang có trong lớp đích được giữ lại.</p>
      </Form>
    </Modal>
    <Modal title="Xem trước danh sách lớp" open={Boolean(preview)} width={740} okText="Xác nhận lưu" cancelText="Đóng" onCancel={() => setPreview(undefined)} onOk={() => void applyPreview()} confirmLoading={busy} okButtonProps={{ disabled: !preview?.result.valid || preview.result.studentIds.length === 0 }}>
      {preview?.result.valid === false && <Alert title="Cần sửa các dòng báo lỗi trước khi lưu" type="warning" showIcon style={{ marginBottom: 12 }} />}
      <Table rowKey="row" size="small" dataSource={preview?.result.rows ?? []} pagination={{ pageSize: 8 }} scroll={{ x: "max-content" }} columns={[
        { title: "Dòng", dataIndex: "row" }, { title: "MSHS", dataIndex: "studentId" }, { title: "Họ và tên", dataIndex: "name" },
        { title: "Kết quả", render: (_, row) => row.error ?? "Hợp lệ" },
      ]} />
    </Modal>
  </PageCard>;
}
