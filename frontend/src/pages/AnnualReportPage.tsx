import { Alert, Button, Col, Empty, Row, Segmented, Select, Space, Table, Typography, type TableColumnsType } from "antd";
import { useCallback, useState } from "react";
import { getAnnualReport, getDecisionReport, getResultPeriods, type AnnualReportRow, type DecisionPupil, type DecisionReport, type DecisionGroup, type DecisionTotals } from "../api/yearResults";
import AnnualDetails, { type AnnualList } from "./AnnualDetails";
import ReportExport, { type ReportSheet } from "../components/ReportExport";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

const percent = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const displayRate = (value: number | null) => value == null ? "–" : `${percent.format(value)}%`;
const displayAverage = (value: number | null) => value == null ? "–" : percent.format(value);
const keyForRoom = (room: { gradeId: number; className: string }) => `${room.gradeId}:${room.className}`;

export default function AnnualReportPage() {
  const [detail, setDetail] = useState<AnnualList>();
  const [group, setGroup] = useState<"classes" | "grades">("classes");
  const [year, setYear] = useState<number>();
  const [grade, setGrade] = useState<number>();
  const [room, setRoom] = useState<string>();
  const [subject, setSubject] = useState<string>();
  const periods = useRemote(getResultPeriods, "Không tải được danh sách năm học");
  const years = periods.value?.years ?? [];
  const yearId = year ?? years.find((item) => item.current)?.id ?? years[0]?.id;
  const loadYear = useCallback(() => getAnnualReport(yearId!), [yearId]);
  const base = useRemote(yearId == null ? null : loadYear, "Không tải được báo cáo năm học");
  const rooms = base.value?.classes ?? [];
  const selectedRoom = rooms.find((item) => keyForRoom(item) === room);
  const filterGrade = selectedRoom?.gradeId ?? grade;
  const filterClass = selectedRoom?.className;
  const filtered = filterGrade != null || filterClass != null || subject != null;
  const loadFiltered = useCallback(() => getAnnualReport(yearId!, {
    gradeId: filterGrade, className: filterClass, subjectId: subject,
  }), [yearId, filterGrade, filterClass, subject]);
  const filteredReport = useRemote(yearId != null && filtered ? loadFiltered : null, "Không tải được kết quả theo bộ lọc");
  const report = filtered ? filteredReport : base;
  const rows = report.value?.rows ?? [];
  const subjectName = base.value?.subjects.find((item) => item.subjectId === subject)?.subjectName;
  const grades = Array.from(new Map(rooms.map((item) => [item.gradeId, item.grade]))).sort((a, b) => a[1] - b[1]);
  const loadDecisions = useCallback(() => getDecisionReport(yearId!, filterGrade, filterClass), [yearId, filterGrade, filterClass]);
  const decisions = useRemote(yearId != null && subject == null ? loadDecisions : null, "Không tải được kết quả xét cuối năm");
  const grouping = filterClass ? "classes" : group;
  const scopeName = filterClass ?? (filterGrade == null ? "Toàn trường" : `Khối ${grades.find(([id]) => id === filterGrade)?.[1]}`);
  const yearName = report.value?.year ?? "";
  const caption = [yearName, scopeName, subjectName].filter(Boolean).join(" · ");
  const groups = decisions.value ? decisionRows(decisions.value, grouping, scopeName) : [];
  const levels = learning.filter(m => m.key !== "unrated" || decisions.value?.total.unrated);
  const count = (field: "total" | "complete" | "missing", row?: AnnualReportRow) => {
    const label = { total: "Sĩ số", complete: "Đủ dữ liệu", missing: "Thiếu dữ liệu" }[field];
    const title = [yearName, row?.className ?? scopeName, subjectName, label].filter(Boolean).join(" · ");
    return countLink((row ?? report.value)?.[field] ?? 0, title, () => setDetail({ title, confirmed: false,
      pupils: (report.value?.students ?? []).filter(p => (!row || (p.grade === row.grade && p.className === row.className))
        && (field === "total" || p.complete === (field === "complete"))) }));
  };

  function sheets(): ReportSheet[] {
    const scopes = rows.map(row => ({ name: row.className, grade: row.grade as number | null, data: row }));
    const headers = ["Lớp", "Khối", "Sĩ số", "Đủ dữ liệu", "Thiếu dữ liệu", "Tỷ lệ đủ dữ liệu"];
    if (subject) headers.push("Điểm TB môn cả năm");
    const result: ReportSheet[] = [{
      name: "Cả năm", headers,
      rows: [...scopes, { name: "Tổng cộng", grade: null, data: report.value! }].map(({ name, grade, data }) =>
        [name, grade, data.total, data.complete, data.missing,
          data.completionRate == null ? null : { value: data.completionRate / 100, format: "0.00%" },
          ...(subject ? [data.average] : [])]),
    }];
    if (groups.length) result.push(decisionSheet(groups, levels, "Mức học tập"), decisionSheet(groups, outcomes, "Xét cuối năm"));
    return result;
  }
  const columns: TableColumnsType<AnnualReportRow> = [
    { title: "Lớp", dataIndex: "className" },
    { title: "Khối", dataIndex: "grade", align: "right" },
    { title: "Sĩ số", align: "right", render: (_, row) => count("total", row) },
    { title: "Đủ dữ liệu", align: "right", render: (_, row) => count("complete", row) },
    { title: "Thiếu dữ liệu", align: "right", render: (_, row) => count("missing", row) },
    { title: "Tỷ lệ đủ dữ liệu", dataIndex: "completionRate", align: "right", render: displayRate },
  ];
  if (subject != null) columns.push({ title: "Điểm TB môn cả năm", dataIndex: "average", align: "right", render: displayAverage });

  return <PageCard title="Tổng kết năm học">
    <div className="print-hide" style={{ marginBottom: 14 }}>
      <Row gutter={[12, 12]}>
        <Col xs={24} sm={12} lg={6}>
          <label htmlFor="year-report-year">Năm học</label>
          <Select id="year-report-year" style={{ width: "100%" }} value={yearId} loading={periods.loading}
            placeholder="Chọn năm học" options={years.map((item) => ({ value: item.id, label: item.year }))}
            onChange={(id) => { setYear(id); setGrade(undefined); setRoom(undefined); setSubject(undefined); }} />
        </Col>
        <Col xs={24} sm={12} lg={6}>
          <label htmlFor="year-report-grade">Khối</label>
          <Select id="year-report-grade" style={{ width: "100%" }} value={grade} allowClear disabled={yearId == null}
            placeholder="Tất cả các khối" loading={base.loading}
            options={grades.map(([id, value]) => ({ value: id, label: `Khối ${value}` }))}
            onChange={(id) => { setGrade(id); setRoom(undefined); }} />
        </Col>
        <Col xs={24} sm={12} lg={6}>
          <label htmlFor="year-report-class">Lớp</label>
          <Select id="year-report-class" style={{ width: "100%" }} value={room} allowClear disabled={yearId == null}
            placeholder="Tất cả các lớp" loading={base.loading}
            options={rooms.filter((item) => grade == null || item.gradeId === grade)
              .map((item) => ({ value: keyForRoom(item), label: item.className }))} onChange={setRoom} />
        </Col>
        <Col xs={24} sm={12} lg={6}>
          <label htmlFor="year-report-subject">Môn có điểm số</label>
          <Select id="year-report-subject" style={{ width: "100%" }} value={subject} allowClear disabled={yearId == null}
            placeholder="Tất cả môn có điểm số" loading={base.loading}
            options={base.value?.subjects.map((item) => ({ value: item.subjectId, label: item.subjectName }))}
            onChange={setSubject} />
        </Col>
      </Row>
      {(periods.error || base.error || report.error) && <Alert type="error" showIcon title={periods.error || base.error || report.error} style={{ marginTop: 12 }} />}
      {rows.length > 0 && <Space wrap style={{ marginTop: 12 }}>
        <Button disabled={decisions.loading} onClick={() => window.print()}>In báo cáo</Button>
        <ReportExport caption={caption} filename={"Tong_ket_" + yearName} sheets={sheets} disabled={decisions.loading || !!decisions.error} />
        <Typography.Text type="secondary">Chọn số học sinh để xem danh sách và phiếu tổng kết.</Typography.Text>
      </Space>}
    </div>
    {detail && yearId != null && <AnnualDetails yearId={yearId} subject={subjectName} list={detail} close={() => setDetail(undefined)} />}
    {yearId == null && !periods.loading && !periods.error && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có năm học để tổng kết" />}
    {yearId != null && <div className="report-print">
      {report.value && <Typography.Paragraph>
        Năm học <strong>{report.value.year}</strong>
        {filterGrade != null && <> · Khối <strong>{grades.find(([id]) => id === filterGrade)?.[1]}</strong></>}
        {filterClass && <> · Lớp <strong>{filterClass}</strong></>}
        {subjectName && <> · Môn <strong>{subjectName}</strong></>}
      </Typography.Paragraph>}
      <Typography.Title level={4} style={{ marginTop: 0 }}>Dữ liệu điểm hai học kỳ</Typography.Title>
      <Table<AnnualReportRow> rowKey={keyForRoom} columns={columns} dataSource={rows} loading={report.loading}
        size="small" pagination={false} scroll={{ x: subject == null ? 560 : 680 }}
        locale={{ emptyText: "Chưa có dữ liệu tổng kết trong phạm vi đã chọn" }}
        summary={() => report.value && rows.length > 0 ? <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={2}><strong>Tổng cộng</strong></Table.Summary.Cell>
          <Table.Summary.Cell index={2} align="right">{count("total")}</Table.Summary.Cell>
          <Table.Summary.Cell index={3} align="right">{count("complete")}</Table.Summary.Cell>
          <Table.Summary.Cell index={4} align="right">{count("missing")}</Table.Summary.Cell>
          <Table.Summary.Cell index={5} align="right"><strong>{displayRate(report.value.completionRate)}</strong></Table.Summary.Cell>
          {subject != null && <Table.Summary.Cell index={6} align="right">{displayAverage(report.value.average)}</Table.Summary.Cell>}
        </Table.Summary.Row> : null} />
      {rows.length > 0 && <Typography.Paragraph type="secondary" style={{ marginTop: 12, marginBottom: 0 }}>
        Mỗi học sinh được tính một lần theo lớp ở học kỳ gần nhất có dữ liệu. Đủ dữ liệu khi có điểm đã chốt ở cả hai học kỳ cho {subject == null ? "tất cả môn có điểm số" : "môn đang chọn"}.
      </Typography.Paragraph>}
      {subject == null && <section style={{ marginTop: 24 }}>
        <Space wrap size={[16, 8]}>
          <strong>Kết quả xét cuối năm đã xác nhận</strong>
          {!filterClass && groups.length > 0 && <Segmented className="print-hide" value={group} onChange={setGroup}
            aria-label="Nhóm kết quả xét cuối năm" options={[{ label: "Theo lớp", value: "classes" }, { label: "Theo khối", value: "grades" }]} />}
        </Space>
        {decisions.error ? <Alert type="error" title={decisions.error} /> : decisions.loading ? <p>Đang tải kết quả…</p>
          : !decisions.value || !groups.length ? <p>Chưa có kết quả đã xác nhận trong phạm vi đã chọn.</p> : <>
          <p>Tỷ lệ tính trên số học sinh đã xác nhận kết quả. Mỗi học sinh được tính theo danh hiệu đã ghi.</p>
          <DecisionTable groups={groups} metrics={levels} title="Mức học tập" students={decisions.value.students} year={yearName} open={setDetail} />
          <DecisionTable groups={groups} metrics={outcomes} title="Danh hiệu và kết quả xét" students={decisions.value.students} year={yearName} open={setDetail} />
        </>}
      </section>}
    </div>}
  </PageCard>;
}

type Metric = {
  label: string;
  key: keyof DecisionTotals;
  matches: (student: DecisionPupil) => boolean;
};
const learning: Metric[] = [
  { key: "learningGood", label: "Tốt", matches: p => p.learning === "GOOD" },
  { key: "fair", label: "Khá", matches: p => p.learning === "FAIR" },
  { key: "pass", label: "Đạt", matches: p => p.learning === "PASS" },
  { key: "fail", label: "Chưa đạt", matches: p => p.learning === "FAIL" },
  { key: "unrated", label: "Chưa có mức", matches: p => !p.learning || !["GOOD", "FAIR", "PASS", "FAIL"].includes(p.learning) },
];
const outcomes: Metric[] = [
  { key: "excellent", label: "Xuất sắc", matches: p => p.award === "EXCELLENT" },
  { key: "good", label: "Giỏi", matches: p => p.award === "GOOD" },
  { key: "promoted", label: "Lên lớp", matches: p => p.result === "PROMOTED" },
  { key: "completed", label: "Hoàn thành chương trình", matches: p => p.result === "COMPLETED" },
  { key: "notPromoted", label: "Không đủ điều kiện", matches: p => p.result === "NOT_PROMOTED" },
];

function countLink(n: number, label: string, open: () => void) {
  return n ? <Button type="link" size="small" style={{ padding: 0, height: "auto" }}
    aria-label={`Xem ${n} học sinh · ${label}`} onClick={open}>{n}</Button> : 0;
}

type GroupRow = DecisionGroup & { name: string; sum?: boolean };

function decisionRows(data: DecisionReport, group: "classes" | "grades", scope: string): GroupRow[] {
  const rows: GroupRow[] = data[group].map(r => ({ ...r, name: r.className ?? `Khối ${r.grade}` }));
  if (data.total.confirmed && rows.length > 1) rows.push({ name: scope, sum: true, grade: 0, className: null, totals: data.total });
  return rows;
}

function decisionSheet(rows: GroupRow[], metrics: Metric[], name: string): ReportSheet {
  return {
    name,
    headers: ["Phạm vi", "Đã xác nhận", ...metrics.flatMap(m => [m.label, "Tỷ lệ " + m.label.toLowerCase()])],
    rows: rows.map(({ name, totals }) => [name, totals.confirmed, ...metrics.flatMap(m => [
      totals[m.key], { value: totals[m.key] / totals.confirmed, format: "0.00%" },
    ])]),
  };
}

function DecisionTable({ groups, metrics, title, students, year, open }: {
  groups: GroupRow[]; metrics: Metric[]; title: string; students: DecisionPupil[]; year: string; open: (list: AnnualList) => void;
}) {
  function count(row: GroupRow, metric?: Metric) {
    const n = row.totals[metric?.key ?? "confirmed"];
    const label = [year, row.name, metric?.label ?? "Đã xác nhận"].join(" · ");
    return <>{countLink(n, label, () => open({ title: label, confirmed: true,
      pupils: students.filter(s => (row.sum || (row.grade === s.grade && (!row.className || s.className === row.className)))
        && (!metric || metric.matches(s))) }))}
      {metric && <Typography.Text type="secondary"> ({displayRate(100 * n / row.totals.confirmed)})</Typography.Text>}</>;
  }
  const columns: TableColumnsType<GroupRow> = [
    { title: "Phạm vi", dataIndex: "name" },
    { title: "Đã xác nhận", align: "right", render: (_, row) => count(row) },
    ...metrics.map(metric => ({ title: metric.label, align: "right" as const, render: (_: unknown, row: GroupRow) => count(row, metric) })),
  ];
  return <section>
    <Typography.Title level={4} style={{ marginTop: 18 }}>{title}</Typography.Title>
    <Table rowKey={row => row.sum ? "total" : `${row.grade}:${row.name}`} size="small" columns={columns}
      rowClassName={row => row.sum ? "report-total" : ""} dataSource={groups} pagination={false} scroll={{ x: 820 }} />
  </section>;
}
