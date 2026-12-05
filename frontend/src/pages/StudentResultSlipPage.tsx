import { Alert, Button, Col, Descriptions, Empty, Row, Select, Space, Spin, Table, Typography, type TableColumnsType } from "antd";
import { useCallback, useDeferredValue, useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { findResultStudents, getResultPeriods, getResultSlip, type ResultSlip } from "../api/yearResults";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

type SubjectResult = ResultSlip["subjects"][number];
type StudentOption = { value: number; label: React.ReactNode };

const grade = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const outcomeLabels: Record<string, string> = { PASS: "Đạt", FAIL: "Chưa đạt", EXEMPT: "Miễn" };
const renderScore = (value: number | null, outcome: string | null) =>
  (outcome && outcomeLabels[outcome]) || (value == null ? "–" : grade.format(value));

export default function StudentResultSlipPage({ self = false }: { self?: boolean }) {
  const [year, setYear] = useState<number>();
  const [semester, setSemester] = useState<number | "year">("year");
  const [student, setStudent] = useState<StudentOption>();
  const [keyword, setKeyword] = useState("");
  const query = useDeferredValue(keyword.trim());
  const periods = useRemote(getResultPeriods, "Không tải được danh sách năm học");
  const years = periods.value?.years ?? [];
  const yearId = year ?? years.find((item) => item.current)?.id ?? years[0]?.id;
  const semesters = periods.value?.semesters.filter((item) => item.schoolYearId === yearId) ?? [];
  const studentId = self ? undefined : student?.value;
  const semesterId = semester === "year" ? undefined : semester;
  const loadStudents = useCallback(() => findResultStudents(yearId!, query), [yearId, query]);
  const students = useRemote(!self && yearId != null ? loadStudents : null, "Không tìm được học sinh");
  const loadSlip = useCallback(() => getResultSlip(yearId!, semesterId, studentId), [yearId, semesterId, studentId]);
  const slip = useRemote(yearId != null && (self || studentId != null) ? loadSlip : null, "Không tải được phiếu kết quả học tập");
  const value = slip.value;
  const title = value && `Phiếu kết quả học tập - ${value.studentCode} - ${value.year}`;
  useEffect(() => {
    if (!title) return;
    const prior = document.title;
    document.title = title;
    return () => { document.title = prior; };
  }, [title]);

  const annual = semesterId == null;
  const selectedTerm = value?.terms.find((term) => term.semesterId === semesterId)?.term
    ?? semesters.find((term) => term.id === semesterId)?.term;
  const columns: TableColumnsType<SubjectResult> = [{ title: "Môn học", dataIndex: "subjectName" }];
  if (annual) {
    columns.push(
      { title: "Học kỳ 1", align: "right", render: (_, row) => renderScore(row.semester1, row.semester1Outcome) },
      { title: "Học kỳ 2", align: "right", render: (_, row) => renderScore(row.semester2, row.semester2Outcome) },
      { title: "Cả năm", align: "right", render: (_, row) => renderScore(row.annualAverage, row.annualOutcome) },
    );
  } else {
    columns.push({ title: "Kết quả", align: "right", render: (_, row) => selectedTerm === 2
      ? renderScore(row.semester2, row.semester2Outcome) : renderScore(row.semester1, row.semester1Outcome) });
  }

  return <PageCard title="Phiếu kết quả học tập">
    <div className="print-hide" style={{ marginBottom: 14 }}>
      <Row gutter={[12, 12]}>
        <Col xs={24} sm={12} lg={self ? 12 : 6}>
          <label htmlFor="result-slip-year">Năm học</label>
          <Select id="result-slip-year" style={{ width: "100%" }} value={yearId} loading={periods.loading}
            placeholder="Chọn năm học" options={years.map((item) => ({ value: item.id, label: item.year }))}
            onChange={(id) => { setYear(id); setSemester("year"); setStudent(undefined); setKeyword(""); }} />
        </Col>
        <Col xs={24} sm={12} lg={self ? 12 : 6}>
          <label htmlFor="result-slip-period">Kỳ báo cáo</label>
          <Select id="result-slip-period" style={{ width: "100%" }} value={semester} disabled={yearId == null}
            options={[{ value: "year", label: "Cả năm" }, ...semesters.map((item) => ({ value: item.id, label: `Học kỳ ${item.term}` }))]}
            onChange={setSemester} />
        </Col>
        {!self && <Col xs={24} lg={12}>
          <label htmlFor="result-slip-student">Học sinh</label>
          <Select<StudentOption> id="result-slip-student" style={{ width: "100%" }} value={student} allowClear labelInValue
            showSearch={{ filterOption: false, onSearch: setKeyword }} loading={students.loading} disabled={yearId == null}
            notFoundContent={students.loading ? "Đang tìm học sinh…" : "Không tìm thấy học sinh"}
            placeholder="Nhập mã học sinh hoặc họ tên"
            options={students.value?.content.map((item) => ({ value: item.id, label: `${item.studentCode} · ${item.name}${item.className ? ` · ${item.className}` : ""}` }))}
            onChange={(item) => { setStudent(item); setKeyword(""); }} />
        </Col>}
      </Row>
      {(periods.error || students.error || slip.error) && <Alert type="error" showIcon title={periods.error || students.error || slip.error} style={{ marginTop: 12 }} />}
      {(self || value) && <Space wrap style={{ marginTop: 12 }}>
        {value && value.subjects.length > 0 && <Button type="primary" onClick={() => window.print()}>In phiếu / Lưu PDF</Button>}
        {self && <Link to="/me">Về hồ sơ và điểm của tôi</Link>}
      </Space>}
    </div>
    {slip.loading && <Spin tip="Đang tải phiếu kết quả học tập" />}
    {!value && !slip.loading && !slip.error && !periods.loading && !periods.error && <Empty image={Empty.PRESENTED_IMAGE_SIMPLE}
      description={yearId == null ? "Chưa có năm học để xem kết quả" : "Chọn học sinh để xem phiếu"} />}
    {value && <div className="report-print">
      <Descriptions bordered size="small" column={{ xs: 1, sm: 2 }} items={[
        { key: "name", label: "Họ và tên", children: value.studentName },
        { key: "code", label: "MSHS", children: value.studentCode },
        { key: "year", label: "Năm học", children: value.year },
        { key: "term", label: "Kỳ báo cáo", children: annual ? "Cả năm" : `Học kỳ ${selectedTerm ?? ""}` },
        { key: "class", label: "Lớp", span: "filled", children: value.terms.length > 0 ? annual
          ? value.terms.map((term) => `Học kỳ ${term.term}: ${term.className}`).join(" · ")
          : value.terms[0].className : "–" },
      ]} />
      <Table<SubjectResult> style={{ marginTop: 16 }} size="small" rowKey="subjectId" columns={columns} pagination={false}
        dataSource={value.subjects} locale={{ emptyText: "Chưa có dữ liệu môn học trong kỳ đã chọn" }} />
      {value.subjects.length > 0 && <Typography.Paragraph type="secondary" style={{ marginTop: 12, marginBottom: 0 }}>
        Dấu – thể hiện kết quả chưa đủ dữ liệu đã chốt.
      </Typography.Paragraph>}
    </div>}
  </PageCard>;
}
