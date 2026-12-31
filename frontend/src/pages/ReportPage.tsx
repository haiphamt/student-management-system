import { Alert, Button, Col, Descriptions, Empty, Modal, Popconfirm, Row, Select, Space, Table, message } from "antd";
import type { ColumnsType } from "antd/es/table";
import { useCallback, useState } from "react";
import dayjs from "dayjs";
import { getPublication, getReport, getSubjectReports, getWorkflow, publishReport, semesterLabel, type ReportRow } from "../api/workflow";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import ReportDetailsModal, { type ReportFilter } from "./ReportDetailsModal";
import ReportExport, { type ReportSheet } from "../components/ReportExport";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

function totalRow(rows: ReportRow[], className: string): ReportRow {
  const sum = (key: "total" | "passed" | "missing" | "exempt") => rows.reduce((n, row) => n + (row[key] ?? 0), 0);
  const total = sum("total"), passed = sum("passed"), exempt = sum("exempt");
  const eligible = total - exempt;
  return { classTermId: 0, className, total, passed, exempt, missing: sum("missing"),
    rate: eligible ? Math.round(passed * 10000 / eligible) / 100 : null };
}

function sheet(name: string, first: string, rows: ReportRow[]): ReportSheet {
  const withExempt = rows.some(row => row.exempt);
  return { name, headers: [first, "Sĩ số", "Số đạt", "Chưa đạt", "Tỷ lệ đạt", "Học sinh thiếu điểm", ...(withExempt ? ["Miễn"] : [])],
    widths: [36, 12, 12, 14, 14, 24, 12],
    rows: rows.map(row => [row.className, row.total, row.passed, row.total - row.passed - (row.exempt ?? 0),
      row.rate == null ? null : { value: row.rate / 100, format: "0.00%" }, row.missing, ...(withExempt ? [row.exempt ?? 0] : [])]) };
}

function reportColumns<T extends ReportRow>(rows: T[], open?: (row: T, filter: ReportFilter) => void): ColumnsType<T> {
  const count = (field: ReportFilter, label: string) => (_: unknown, row: T) => {
    const value = field === "failed" ? row.total - row.passed - (row.exempt ?? 0) : row[field] ?? 0;
    return open && value > 0
      ? <Button type="link" size="small" style={{ padding: 0, height: "auto", fontVariantNumeric: "tabular-nums" }}
          aria-label={`Xem ${value} học sinh${label} ${row.classTermId ? "lớp " : ""}${row.className}`} onClick={() => open(row, field)}>{value}</Button>
      : value;
  };
  return [
    { title: "Lớp", dataIndex: "className" },
    { title: "Sĩ số", dataIndex: "total", render: count("total", ""), align: "right" },
    { title: "Số đạt", dataIndex: "passed", render: count("passed", " đạt"), align: "right" },
    { title: "Chưa đạt", key: "failed", render: count("failed", " chưa đạt"), align: "right" },
    { title: "Tỷ lệ đạt", render: (_, row) => row.rate != null ? `${Number(row.rate).toFixed(2).replace(".", ",")}%` : "–", align: "right" },
    { title: "Miễn", hidden: !rows.some(r => r.exempt), render: count("exempt", " miễn"), align: "right" },
    { title: "Học sinh thiếu điểm", dataIndex: "missing", render: count("missing", " thiếu điểm"), align: "right" },
  ];
}

export default function ReportPage({ bySubject }: { bySubject: boolean }) {
  const { actor } = useSession();
  const [detail, setDetail] = useState<{ row: ReportRow; filter: ReportFilter; subjectId?: number }>();
  const [selectedSemester, setSemester] = useState<number>();
  const [subject, setSubject] = useState<number>();
  const [grade, setGrade] = useState<number>();
  const [classTerm, setClassTerm] = useState<number>();
  const [selectedPublication, setSelectedPublication] = useState<number>();
  const [revision, setRevision] = useState(0);
  const [saving, setSaving] = useState(false);
  const [messages, holder] = message.useMessage();
  const context = useRemote(getWorkflow, "Không tải được danh mục báo cáo");
  const semester = selectedSemester ?? context.value?.semesters.find(s => s.status === "OPEN")?.id
    ?? context.value?.semesters.find(s => s.status === "CLOSED")?.id;
  const overview = bySubject && semester != null && subject == null;
  const loadSubjects = useCallback(() => getSubjectReports(semester!, classTerm), [semester, classTerm]);
  const all = useRemote(overview ? loadSubjects : null, "Không tải được thống kê các môn", revision);
  const complete = semester != null && (!bySubject || subject != null);
  const selection = useCallback(() => ({ semesterId: semester!, semesterSubjectId: bySubject ? subject : undefined, classTermId: classTerm }), [semester, bySubject, subject, classTerm]);
  const load = useCallback(() => getReport(selection()), [selection]);
  const loadArchive = useCallback(() => getPublication(selectedPublication!), [selectedPublication]);
  const report = useRemote(complete ? load : null, "Không tải được báo cáo", revision);
  const archive = useRemote(selectedPublication != null ? loadArchive : null, "Không tải được bản phát hành");
  const title = bySubject ? "Báo cáo tổng kết môn" : "Báo cáo tổng kết học kỳ";
  const semesterText = context.value?.semesters.find((s) => s.id === semester);
  const subjectText = bySubject ? context.value?.subjects.find((s) => s.id === subject)?.name : undefined;
  const classText = context.value?.classes.find((c) => c.id === classTerm)?.name;
  const classes = context.value?.classes.filter(c => c.semesterId === semester) ?? [];
  const grades = [...new Set(classes.map(c => c.grade))].sort((a, b) => a - b);
  const visibleClasses = classes.filter(c => grade == null || c.grade === grade);
  const gradeOnly = grade != null && classTerm == null;
  const inScope = (r: ReportRow) => !gradeOnly || visibleClasses.some(c => c.id === r.classTermId);
  const rows = (report.value?.rows ?? []).filter(inScope);
  const groups = (all.value?.subjects ?? []).map(item => ({ ...item, rows: item.rows.filter(inScope) }));
  const totals = groups.map(g => ({ ...totalRow(g.rows, g.name), subjectId: g.subjectId }));
  const overviewColumns: ColumnsType<(typeof totals)[number]> = [
    { title: "Môn học", render: (_, row) => <Button type="link" style={{ padding: 0 }}
        onClick={() => setSubject(row.subjectId)}>{row.className}</Button> },
    ...reportColumns(totals, (row, filter) => setDetail({
      row: { ...row, classTermId: classTerm ?? 0, className: classText ?? scopeName }, filter, subjectId: row.subjectId,
    })).slice(1),
  ];
  const scopeName = gradeOnly ? `Khối ${grade}` : "Toàn trường";
  const pending = semesterText?.status === "OPEN";
  const meta = [semesterText && semesterLabel(semesterText), subjectText, classText ?? scopeName,
    pending && "Tạm tính"].filter(Boolean).join(" · ");
  const rankingClass = bySubject || classTerm == null ? undefined : rows.find(row => row.classTermId === classTerm && row.total > 0);
  const summary = totalRow(rows, scopeName);
  const withTotal = classTerm == null && rows.length > 0;
  const displayed = withTotal ? [...rows, summary] : rows;

  async function publish() {
    if (gradeOnly || !report.value?.ready) return;
    setSaving(true);
    try {
      await publishReport(selection());
      setRevision((old) => old + 1);
      messages.success("Đã lưu bản phát hành báo cáo");
    } catch (error) {
      messages.error(problem(error, "Không phát hành được báo cáo"));
    } finally {
      setSaving(false);
    }
  }

  return <PageCard title={title}>
    {holder}
    <div className="print-hide">
      <Row gutter={[12, 12]} style={{ marginBottom: 12 }}>
        <Col xs={24} sm={12} lg={bySubject ? 6 : 8}><label htmlFor="report-semester">Học kỳ</label><Select id="report-semester" style={{ width: "100%" }} value={semester} placeholder="Chọn học kỳ" loading={context.loading} options={context.value?.semesters.map((s) => ({ value: s.id, label: semesterLabel(s) }))} onChange={(id) => { setSemester(id); setSubject(undefined); setGrade(undefined); setClassTerm(undefined); }} /></Col>
        {bySubject && <Col xs={24} sm={12} lg={bySubject ? 6 : 8}><label htmlFor="report-subject">Môn học</label><Select id="report-subject" style={{ width: "100%" }} allowClear value={subject} placeholder="Tất cả môn học" disabled={semester == null} options={context.value?.subjects.filter((s) => s.semesterId === semester).map((s) => ({ value: s.id, label: s.name }))} onChange={setSubject} /></Col>}
        <Col xs={24} sm={12} lg={bySubject ? 6 : 8}>
          <label htmlFor="report-grade">Khối</label>
          <Select id="report-grade" style={{ width: "100%" }} value={grade} placeholder="Tất cả các khối"
            allowClear disabled={semester == null} options={grades.map(value => ({ value, label: `Khối ${value}` }))}
            onChange={value => { setGrade(value); setClassTerm(undefined); }} />
        </Col>
        <Col xs={24} sm={12} lg={bySubject ? 6 : 8}><label htmlFor="report-class">Lớp</label><Select id="report-class" style={{ width: "100%" }} value={classTerm} placeholder="Tất cả các lớp" allowClear disabled={semester == null} options={visibleClasses.map((c) => ({ value: c.id, label: c.name }))} onChange={setClassTerm} /></Col>
      </Row>
      {(context.error || report.error || all.error) && <Alert title={context.error || report.error || all.error} type="error" showIcon style={{ marginBottom: 12 }} />}
      {report.value && !gradeOnly && !report.value.ready && can(actor, "REPORT_PUBLISH") && <Alert title="Chưa đủ điều kiện phát hành báo cáo" description="Cần có học sinh, môn áp dụng và kết thúc nhập điểm trong phạm vi báo cáo." type="warning" showIcon style={{ marginBottom: 12 }} />}
      {report.value && <Space wrap style={{ marginBottom: 14 }}>
        {!gradeOnly && can(actor, "REPORT_PUBLISH") && <Popconfirm title="Lưu bản báo cáo chính thức?" description={(report.value.rows ?? []).some((row) => row.missing > 0) ? "Bản tổng kết tính 0 ở các cột hoặc môn còn thiếu điểm." : undefined} disabled={!report.value.ready} onConfirm={publish}><Button type="primary" disabled={!report.value.ready} loading={saving}>Phát hành báo cáo</Button></Popconfirm>}
        {rankingClass && <Button onClick={() => setDetail({ row: rankingClass, filter: "total" })}>Xếp hạng lớp</Button>}
        <Button onClick={() => window.print()}>In báo cáo</Button>
        <ReportExport filename={bySubject ? "Tong_ket_mon" : "Tong_ket_hoc_ky"} caption={meta} disabled={!rows.length}
          sheets={() => [sheet(bySubject ? "BM5.1" : "BM5.2", "Lớp", displayed)]} />
        {gradeOnly && can(actor, "REPORT_PUBLISH") && <span>Để phát hành, chọn một lớp hoặc bỏ lọc khối.</span>}
      </Space>}
    </div>
    {detail && semesterText && <ReportDetailsModal {...detail} scope={{ ...selection(), semesterSubjectId: detail.subjectId ?? subject }} yearId={semesterText.schoolYearId} grade={grade}
      caption={[semesterText && semesterLabel(semesterText), groups.find(g => g.subjectId === detail.subjectId)?.name ?? subjectText, pending && "Tạm tính"].filter(Boolean).join(" · ")}
      onClose={() => setDetail(undefined)} onRefresh={() => { setDetail(undefined); setRevision(old => old + 1); }} />}
    {rows.some(row => row.total > 0) && <p className="print-hide">Chọn sĩ số, số đạt, chưa đạt hoặc thiếu điểm để xem danh sách.</p>}
    {overview && all.value && <Space className="print-hide" style={{ marginBottom: 14 }}>
      <Button onClick={() => window.print()}>In báo cáo</Button>
      <ReportExport filename="Thong_ke_cac_mon" caption={meta} disabled={!groups.length}
        sheets={() => [sheet("Thống kê môn học", "Môn học", totals),
          ...groups.map((g, i) => sheet(`${i+1}. ${g.name}`.replace(/[\\/?*:[\]]/g, " ").slice(0, 31), "Lớp · " + g.name,
            classTerm == null ? [...g.rows, totalRow(g.rows, scopeName)] : g.rows))]} />
    </Space>}
    {(overview ? totals : rows).some(r => r.exempt) && <p>Tỷ lệ đạt tính trên sĩ số sau khi trừ học sinh được miễn.</p>}
    {overview ? <div className="report-print">
      {all.value && <p><strong>{meta}</strong> · Ngày dữ liệu: {dayjs(all.value.asOf).format("DD/MM/YYYY")}</p>}
      <Table<(typeof totals)[number]> rowKey="subjectId" columns={overviewColumns} loading={all.loading} dataSource={totals}
        pagination={false} size="small" scroll={{ x: "max-content" }} locale={{ emptyText: "Chưa có môn học" }} />
    </div> : complete ? <div className="report-print">
      {report.value && <p><strong>{meta}</strong> · Ngày dữ liệu: {dayjs(report.value.asOf).format("DD/MM/YYYY")}</p>}
      <Table<ReportRow> rowKey="classTermId" loading={report.loading} dataSource={displayed} rowClassName={row => row === summary ? "report-total" : ""} columns={reportColumns(displayed, (row, filter) => setDetail({ row, filter }))} size="small" scroll={{ x: "max-content" }} pagination={false} />
      {rows.some((row) => row.missing > 0) && <p>Điểm còn thiếu được tính là 0. Học sinh thiếu điểm vẫn được tính vào nhóm đạt hoặc chưa đạt.</p>}
    </div> : <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description={bySubject ? "Chọn học kỳ và môn để xem báo cáo" : "Chọn học kỳ để xem báo cáo"} />}
    {!gradeOnly && (report.value?.publications.length ?? 0) > 0 && <div className="print-hide" style={{ marginTop: 16 }}>
      <h3>Bản phát hành</h3>
      <Table rowKey="id" size="small" pagination={{ pageSize: 6 }} dataSource={report.value?.publications ?? []} scroll={{ x: "max-content" }} columns={[
        { title: "Mã bản", dataIndex: "id" },
        { title: "Phát hành lúc", render: (_, row) => dayjs(row.publishedAt).format("DD/MM/YYYY HH:mm") },
        { title: "Bản trước", render: (_, row) => row.previousPublicationId ?? "–" },
        { title: "Đơn sửa điểm", render: (_, row) => row.changes.length },
        { title: "Chi tiết", render: (_, row) => <Button type="link" onClick={() => setSelectedPublication(row.id)}>Xem bản lưu</Button> },
      ]} />
    </div>}
    <Modal title={selectedPublication != null ? `Bản phát hành #${selectedPublication}` : "Bản phát hành"} open={selectedPublication != null} width={830} onCancel={() => setSelectedPublication(undefined)} footer={<Button onClick={() => setSelectedPublication(undefined)}>Đóng</Button>}>
      {archive.error && <Alert title={archive.error} type="error" showIcon />}
      {archive.value && <Descriptions size="small" column={1} items={[{ key: "time", label: "Phát hành lúc", children: dayjs(archive.value.publishedAt).format("DD/MM/YYYY HH:mm") }, { key: "previous", label: "Bản trước", children: archive.value.previousPublicationId ?? "–" }]} />}
      <Table<ReportRow> rowKey="classTermId" loading={archive.loading} dataSource={archive.value?.rows ?? []} columns={reportColumns(archive.value?.rows ?? [])} size="small" scroll={{ x: "max-content" }} pagination={false} />
      {(archive.value?.changes.length ?? 0) > 0 && <><h3>Điều chỉnh điểm trong bản này</h3><Table rowKey="requestId" size="small" dataSource={archive.value?.changes ?? []} pagination={false} scroll={{ x: "max-content" }} columns={[
        { title: "Đơn sửa điểm", dataIndex: "requestId" }, { title: "Điểm trước", render: (_, row) => row.oldScore ?? "Chưa nhập" }, { title: "Điểm sau", dataIndex: "newScore" },
      ]} /></>}
    </Modal>
  </PageCard>;
}
