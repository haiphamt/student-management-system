import { Alert, Button, Col, Empty, Form, Modal, Popconfirm, Select, Space, Table, Tooltip, message } from "antd";
import type { ColumnsType } from "antd/es/table";
import { useCallback, useState } from "react";
import dayjs from "dayjs";
import { useSearchParams } from "react-router-dom";
import { addStudentToClass, cloneClassTerm, confirmRosterImport, getClassTerm, previewRosterCopy, previewRosterImport, removeClassDetail, type CopyRoster, type RosterPreview } from "../api/classes";
import { getSemesters, getSemesterClasses } from "../api/schoolYears";
import { getStudents } from "../api/students";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import SchoolClassFilters from "../components/SchoolClassFilters";
import { useRemote } from "../components/useRemote";
import { useSchoolClasses } from "../components/useSchoolClasses";
import { displayStudentCode, GENDER_LABEL, type ClassDetail } from "../types";
import PromotionDialog from "./PromotionDialog";
import MultiRosterImportDialog from "./MultiRosterImportDialog";
import UnassignedStudentsDialog from "./UnassignedStudentsDialog";

type CopyTarget = { yearId: number; classId: number; term: number };
type PreviewDialog = { kind: "excel"; result: RosterPreview; classId: number; term: number } | { kind: "copy"; result: RosterPreview; body: CopyRoster };

function queryId(query: URLSearchParams, key: string) {
  const value = Number(query.get(key));
  return Number.isSafeInteger(value) && value > 0 ? value : undefined;
}

export default function ClassListPage() {
  const { actor } = useSession();
  const write = can(actor, "ROSTER_WRITE");
  const studentView = can(actor, "STUDENT_VIEW");
  const [query, setQuery] = useSearchParams();
  const catalog = useSchoolClasses(queryId(query, "yearId"), queryId(query, "semesterId"));
  const year = catalog.year?.id;
  const semesterId = catalog.semester?.id;
  const term = catalog.semester?.term;
  const selectedId = queryId(query, "classTermId");
  const classId = catalog.classes.value?.find((room) => room.id === selectedId)?.id;
  const [revision, setRevision] = useState(0);
  const [keyword, setKeyword] = useState("");
  const [busy, setBusy] = useState(false);
  const [importOpen, setImportOpen] = useState(false);
  const [promotionOpen,setPromotionOpen] = useState(false);
  const [unassignedOpen, setUnassignedOpen] = useState(() => query.get("unassigned") === "true");
  const [multiImportOpen, setMultiImportOpen] = useState(false);
  const [file, setFile] = useState<File>();
  const [copyOpen, setCopyOpen] = useState(false);
  const [copyForm] = Form.useForm<CopyTarget>();
  const targetYear = Form.useWatch("yearId", copyForm);
  const targetTerm = Form.useWatch("term", copyForm);
  const [preview, setPreview] = useState<PreviewDialog>();
  const [messages, holder] = message.useMessage();
  const loadTargetSemesters = useCallback(() => getSemesters(targetYear!), [targetYear]);
  const targetSemesters = useRemote(copyOpen && targetYear != null ? loadTargetSemesters : null, "Không tải được học kỳ đích");
  const targetSemester = targetSemesters.value?.find((item) => item.term === targetTerm)?.id;
  const loadTarget = useCallback(() => getSemesterClasses(targetSemester!), [targetSemester]);
  const loadRoster = useCallback(() => getClassTerm(classId!, term!), [classId, term]);
  const loadStudents = useCallback(() => getStudents({ page: 0, size: 30, keyword, semesterId, unassigned: true, status: "ACTIVE" }), [keyword, semesterId]);
  const target = useRemote(targetSemester != null ? loadTarget : null, "Không tải được lớp đích");
  const ready = classId != null && term != null;
  const roster = useRemote(ready ? loadRoster : null, "Không tải được danh sách lớp", revision);
  const editable = catalog.semester != null && catalog.semester.status !== "CLOSED" && !dayjs(catalog.semester.endDate).isBefore(dayjs(), "day");
  const students = useRemote(semesterId != null && write && studentView ? loadStudents : null, "Không tải được học sinh chưa xếp lớp", revision);
  const yearOptions = catalog.years.value?.map((r) => ({ value: r.id, label: r.year }));
  const classOptions = catalog.classes.value?.map((r) => ({ value: r.id, label: r.name }));
  const targets = target.value?.filter(r => r.grade?.grade === roster.value?.aclass.grade?.grade).map((r) => ({ value: r.id, label: r.name }));
  const rosterError = catalog.years.error ?? catalog.semesters.error ?? catalog.classes.error ?? roster.error ?? students.error;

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
    { title: "MSHS", key: "studentCode", width: 110, render: (_, item) => displayStudentCode(item.student) },
    { title: "Họ và tên", dataIndex: ["student", "name"] },
    { title: "Ngày sinh", render: (_, item) => item.student.dob ? dayjs(item.student.dob).format("DD/MM/YYYY") : "–" },
    { title: "Giới tính", render: (_, item) => GENDER_LABEL[item.student.gender] },
    { title: "Email", dataIndex: ["student", "email"] },
    { title: "Địa chỉ", dataIndex: ["student", "address"] },
    ...(write ? [{ title: "Hành động", render: (_: unknown, item: ClassDetail) => {
      const reason = item.removalBlocked || (!editable ? "Học kỳ đã kết thúc" : !item.isAvailable ? "Phân lớp đã kết thúc" : "");
      if (reason) return <Tooltip title={reason}><span><Button type="link" size="small" disabled>Gỡ khỏi lớp</Button></span></Tooltip>;
      return <Popconfirm title="Gỡ học sinh khỏi lớp?" description="Hồ sơ sẽ trở về danh sách chưa xếp lớp của học kỳ này."
        okText="Gỡ khỏi lớp" cancelText="Hủy" disabled={busy}
        onConfirm={() => perform(() => removeClassDetail(item.id), () => reload("Đã gỡ khỏi lớp"), "Không thể gỡ học sinh")}>
        <Button danger type="link" size="small" disabled={busy}>Gỡ khỏi lớp</Button>
      </Popconfirm>;
    } }] : []),
  ];

  const full = roster.value && catalog.semester && roster.value.aclass.total >= catalog.semester.maxClassSize;
  return <PageCard title="Lập danh sách lớp">
    {holder}
    <div className="print-hide">
      <SchoolClassFilters prefix="roster" catalog={catalog}
        onYear={(id) => setQuery({ yearId: String(id) })}
        onSemester={(id) => setQuery({ yearId: String(year), semesterId: String(id) })}>
        <Col xs={24} sm={12} lg={8}>
          <label htmlFor="roster-class">Lớp</label>
          <Select<number> id="roster-class" value={classId} style={{ width: "100%" }} placeholder="Chọn lớp"
            disabled={semesterId == null} loading={catalog.classes.loading} options={classOptions}
            onChange={(id) => setQuery({ yearId: String(year), semesterId: String(semesterId), classTermId: String(id) })} />
        </Col>
      </SchoolClassFilters>
      {full && write && <Alert type="warning" showIcon style={{ marginBottom: 12 }}
        title={"Lớp đã đủ " + roster.value?.aclass.total + "/" + catalog.semester?.maxClassSize + " học sinh. Hãy chọn lớp khác hoặc điều chỉnh sĩ số học kỳ."} />}
      {rosterError && <Alert type="error" showIcon title={rosterError} style={{ marginBottom: 12 }} />}
      {(ready || (write && semesterId != null)) && <Space wrap style={{ marginBottom: 12 }}>
        {ready && write && studentView && <Select<number> showSearch filterOption={false} value={undefined} aria-label="Thêm học sinh vào lớp" status={full ? "error" : undefined} disabled={busy || full || !editable} loading={students.loading} style={{ width: 230 }} placeholder="Tìm học sinh chưa xếp lớp" onSearch={setKeyword} options={(students.value?.content ?? []).map((s) => ({ value: s.id, label: `${displayStudentCode(s)} · ${s.name}` }))} onChange={(id) => { if (classId != null && term != null) void perform(() => addStudentToClass(classId, term, id), () => reload("Đã thêm học sinh"), "Không thêm được học sinh"); }} />}
        {write && studentView && semesterId != null && <Button onClick={() => {
          setUnassignedOpen(true);
          if (query.has("unassigned")) setQuery((previous) => { const next = new URLSearchParams(previous); next.delete("unassigned"); return next; }, { replace: true });
        }}>Học sinh chưa xếp lớp{!keyword && students.value ? " (" + students.value.totalItems + ")" : ""}</Button>}
        {ready && write && <Button type="primary" disabled={busy} onClick={() => { setFile(undefined); setImportOpen(true); }}>Nhập Excel</Button>}
        {write && semesterId != null && <Button type={ready ? "default" : "primary"}
          disabled={busy || catalog.semester?.status === "CLOSED" || !catalog.classes.value?.length}
          onClick={() => setMultiImportOpen(true)}>Xếp nhiều lớp từ Excel</Button>}
        {ready && write && term === 1 && <Button disabled={busy} onClick={() => { copyForm.resetFields(); if (term === 1) copyForm.setFieldsValue({ yearId: year, term: 2 }); setCopyOpen(true); }}>Sao chép sang HK2</Button>}
        {ready && write && term === 2 && (roster.value?.aclass.grade?.grade ?? 12) < 12 &&
          <Button onClick={() => setPromotionOpen(true)}>Xếp lớp năm sau</Button>}
        {promotionOpen && classId != null && <PromotionDialog classId={classId} onClose={() => setPromotionOpen(false)}
          onComplete={total => { setPromotionOpen(false); reload(`Đã xếp lớp năm sau cho ${total} học sinh`); }} />}
        {ready && <Button disabled={!roster.value} onClick={() => window.print()}>In danh sách</Button>}
      </Space>}
    </div>
    {ready ? <div className="report-print">
      {roster.value && <p><strong>{catalog.year?.year} · {roster.value.aclass.name} · Học kỳ {term}</strong> · Sĩ số: {roster.value.aclass.total}</p>}
      <Table rowKey="id" size="small" columns={columns} dataSource={roster.value?.classDetail ?? []} loading={roster.loading} scroll={{ x: "max-content" }} pagination={false} />
    </div> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chọn năm học, học kỳ và lớp để xem danh sách" />}
    {unassignedOpen && write && studentView && semesterId != null && term != null && catalog.semester && <UnassignedStudentsDialog
      key={semesterId} semesterId={semesterId} term={term} period={catalog.year?.year ?? ""} editable={editable}
      maxClassSize={catalog.semester.maxClassSize} initialClassId={classId}
      onClose={() => {
        setUnassignedOpen(false);
        if (query.has("unassigned")) setQuery((previous) => { const next = new URLSearchParams(previous); next.delete("unassigned"); return next; }, { replace: true });
      }}
      onAssigned={(target, count) => {
        setUnassignedOpen(false);
        setQuery({ yearId: String(year), semesterId: String(semesterId), classTermId: String(target) });
        reload(`Đã xếp lớp cho ${count} học sinh`);
      }} />}
    {multiImportOpen && semesterId != null && <MultiRosterImportDialog semesterId={semesterId}
      period={`${catalog.year?.year} · Học kỳ ${term}`} onClose={() => setMultiImportOpen(false)}
      onComplete={(count) => { setMultiImportOpen(false); reload(`Đã xếp lớp cho ${count} học sinh`); }} />}
    <Modal title="Nhập danh sách lớp từ Excel" open={importOpen} okText="Kiểm tra tệp" cancelText="Hủy" onCancel={() => setImportOpen(false)} onOk={() => void scanExcel()} okButtonProps={{ disabled: file == null }} confirmLoading={busy} destroyOnHidden>
      <p>Dùng trang tính đầu tiên với cột <strong>MSHS</strong>. Mỗi dòng ghi mã của học sinh đã tiếp nhận, ví dụ <strong>HS000001</strong>. Hỗ trợ .xlsx và .xls, tối đa 500 dòng và 2 MB.</p>
      <label htmlFor="roster-file">Tệp Excel</label>
      <input id="roster-file" type="file" accept=".xlsx,.xls" style={{ display: "block", marginTop: 6, maxWidth: "100%" }} onChange={(event) => {
        const selected = event.target.files?.[0];
        if (selected && selected.size > 2 * 1024 * 1024) { messages.warning("Tệp vượt quá 2 MB"); event.target.value = ""; setFile(undefined); return; }
        setFile(selected);
      }} />
    </Modal>
    <Modal className="sms-form-dialog" title="Sao chép lớp sang học kỳ khác" open={copyOpen} okText="Xem trước" cancelText="Hủy" onCancel={() => setCopyOpen(false)} onOk={() => copyForm.submit()} confirmLoading={busy} forceRender>
      {(targetSemesters.error || target.error) && <Alert type="error" showIcon title={targetSemesters.error || target.error} />}
      <p>Để chuyển từ học kỳ 1 sang học kỳ 2, chọn lớp cùng khối. Để lên khối mới, vào Báo cáo → Kết quả xét cuối năm → Kết quả xét lên lớp.</p>
      <Form<CopyTarget> form={copyForm} layout="vertical" size="large" onFinish={scanCopy}>
        <Form.Item name="yearId" label="Năm học đích" rules={[{ required: true }]}><Select disabled options={yearOptions} onChange={() => copyForm.setFieldsValue({ classId: undefined, term: undefined })} /></Form.Item>
        <Form.Item name="term" label="Học kỳ đích" rules={[{ required: true }]}>
          <Select disabled={targetYear == null} loading={targetSemesters.loading} onChange={() => copyForm.setFieldValue("classId", undefined)}
            options={targetSemesters.value?.filter((item) => item.term === 2)
              .map((item) => ({ value: item.term, label: `Học kỳ ${item.term}` }))} />
        </Form.Item>
        <Form.Item name="classId" label="Lớp đích" rules={[{ required: true }]}><Select disabled={targetTerm == null} loading={target.loading} options={targets} /></Form.Item>
        <p>Học sinh đang có trong lớp đích được giữ lại.</p>
      </Form>
    </Modal>
    <Modal title="Xem trước danh sách lớp" open={Boolean(preview)} width={740} okText="Xác nhận lưu" cancelText="Đóng" onCancel={() => setPreview(undefined)} onOk={() => void applyPreview()} confirmLoading={busy} okButtonProps={{ disabled: !preview?.result.valid || preview.result.studentIds.length === 0 }}>
      {preview?.result.valid === false && <Alert title="Cần sửa các dòng báo lỗi trước khi lưu" type="warning" showIcon style={{ marginBottom: 12 }} />}
      <Table rowKey="row" size="small" dataSource={preview?.result.rows ?? []} pagination={{ pageSize: 8 }} scroll={{ x: "max-content" }} columns={[
        { title: "Dòng", dataIndex: "row" },
        { title: "MSHS", key: "studentCode", render: (_, row) => row.studentId == null ? "–" : displayStudentCode({ id: row.studentId, studentCode: row.studentCode }) },
        { title: "Họ và tên", dataIndex: "name" },
        { title: "Kết quả", render: (_, row) => row.error ?? "Hợp lệ" },
      ]} />
    </Modal>
  </PageCard>;
}
