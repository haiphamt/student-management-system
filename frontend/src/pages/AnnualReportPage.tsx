import { Alert, Button, Col, Empty, Row, Select, Table, Typography, type TableColumnsType } from "antd";
import { useCallback, useState } from "react";
import { getAnnualReport, getResultPeriods, type AnnualReportRow } from "../api/yearResults";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

const percent = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const displayRate = (value: number | null) => value == null ? "–" : `${percent.format(value)}%`;
const displayAverage = (value: number | null) => value == null ? "–" : percent.format(value);
const keyForRoom = (room: { gradeId: number; className: string }) => `${room.gradeId}:${room.className}`;

export default function AnnualReportPage() {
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
  const columns: TableColumnsType<AnnualReportRow> = [
    { title: "Lớp", dataIndex: "className" },
    { title: "Khối", dataIndex: "grade", align: "right" },
    { title: "Sĩ số", dataIndex: "total", align: "right" },
    { title: "Đủ dữ liệu", dataIndex: "complete", align: "right" },
    { title: "Thiếu dữ liệu", dataIndex: "missing", align: "right" },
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
          <label htmlFor="year-report-subject">Môn học</label>
          <Select id="year-report-subject" style={{ width: "100%" }} value={subject} allowClear disabled={yearId == null}
            placeholder="Tất cả môn học" loading={base.loading}
            options={base.value?.subjects.map((item) => ({ value: item.subjectId, label: item.subjectName }))}
            onChange={setSubject} />
        </Col>
      </Row>
      {(periods.error || base.error || report.error) && <Alert type="error" showIcon title={periods.error || base.error || report.error} style={{ marginTop: 12 }} />}
      {rows.length > 0 && <Button style={{ marginTop: 12 }} onClick={() => window.print()}>In báo cáo</Button>}
    </div>
    {yearId == null && !periods.loading && !periods.error && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Chưa có năm học để tổng kết" />}
    {yearId != null && <div className="report-print">
      {report.value && <Typography.Paragraph>
        Năm học <strong>{report.value.year}</strong>
        {filterGrade != null && <> · Khối <strong>{grades.find(([id]) => id === filterGrade)?.[1]}</strong></>}
        {filterClass && <> · Lớp <strong>{filterClass}</strong></>}
        {subjectName && <> · Môn <strong>{subjectName}</strong></>}
      </Typography.Paragraph>}
      <Table<AnnualReportRow> rowKey={keyForRoom} columns={columns} dataSource={rows} loading={report.loading}
        size="small" pagination={false} scroll={{ x: subject == null ? 560 : 680 }}
        locale={{ emptyText: "Chưa có dữ liệu tổng kết trong phạm vi đã chọn" }}
        summary={() => report.value && rows.length > 0 ? <Table.Summary.Row>
          <Table.Summary.Cell index={0} colSpan={2}><strong>Tổng cộng</strong></Table.Summary.Cell>
          <Table.Summary.Cell index={2} align="right">{report.value.total}</Table.Summary.Cell>
          <Table.Summary.Cell index={3} align="right">{report.value.complete}</Table.Summary.Cell>
          <Table.Summary.Cell index={4} align="right">{report.value.missing}</Table.Summary.Cell>
          <Table.Summary.Cell index={5} align="right"><strong>{displayRate(report.value.completionRate)}</strong></Table.Summary.Cell>
          {subject != null && <Table.Summary.Cell index={6} align="right">{displayAverage(report.value.average)}</Table.Summary.Cell>}
        </Table.Summary.Row> : null} />
      {rows.length > 0 && <Typography.Paragraph type="secondary" style={{ marginTop: 12, marginBottom: 0 }}>
        Mỗi học sinh được tính một lần theo lớp ở học kỳ gần nhất có dữ liệu. Đủ dữ liệu khi có kết quả đã chốt ở cả hai học kỳ cho {subject == null ? "tất cả môn áp dụng" : "môn đang chọn"}.
      </Typography.Paragraph>}
    </div>}
  </PageCard>;
}
