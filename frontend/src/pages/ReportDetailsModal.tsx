import { Alert, Button, Empty, Input, Modal, Select, Space, Table, Typography } from "antd";
import { useCallback, useState } from "react";
import { getReportDetails, type ReportRow, type ReportScope, type ReportStudent } from "../api/workflow";
import ReportExport from "../components/ReportExport";
import SlipLink from "../components/SlipLink";
import { useRemote } from "../components/useRemote";

export type ReportFilter = "total" | "passed" | "failed" | "missing" | "exempt";
const outcome = (s: ReportStudent) => s.missing ? "Thiếu điểm" : s.score == null ? "Miễn" : s.passed ? "Đạt" : "Chưa đạt";
const scoreFormat = new Intl.NumberFormat("vi-VN", { maximumFractionDigits: 2 });
const unranked = "Chưa xếp hạng";

interface Props {
  row: ReportRow;
  filter: ReportFilter;
  scope: ReportScope;
  yearId: number;
  grade?: number;
  caption: string;
  onClose: () => void;
  onRefresh: () => void;
}

export default function ReportDetailsModal({ row, filter, scope, yearId, grade, caption, onClose, onRefresh }: Props) {
  const [group, setGroup] = useState(filter);
  const [search, setSearch] = useState("");
  const [page, setPage] = useState(1);
  const { semesterId, semesterSubjectId } = scope;
  const load = useCallback(() => getReportDetails({ semesterId, semesterSubjectId, classTermId: row.classTermId || undefined, grade }),
    [semesterId, semesterSubjectId, row.classTermId, grade]);
  const { value, loading, error } = useRemote(load, "Không tải được chi tiết lớp.");
  const students = value?.students ?? [];
  const passed = students.filter(s => s.passed).length;
  const missing = students.filter(s => s.missing).length;
  const exempt = students.filter(s => s.score == null && !s.missing).length;
  const showWaived = students.some(s => s.exemptSubjects?.length);
  const changed = value && (exempt !== (row.exempt ?? 0) || students.length !== row.total || passed !== row.passed || missing !== row.missing);
  const showRank = semesterSubjectId == null && row.classTermId > 0;
  const ranks = new Map<number, number>();
  let ordered = students;
  if (showRank) {
    const eligible = students.filter((s): s is ReportStudent & { score: number } => s.score != null && !s.missing)
      .sort((a, b) => b.score - a.score || a.studentCode.localeCompare(b.studentCode));
    let rank = 0;
    eligible.forEach((student, index) => {
      if (student.score !== eligible[index - 1]?.score) rank = index + 1;
      ranks.set(student.studentId, rank);
    });
    ordered = [...eligible, ...students.filter(s => !ranks.has(s.studentId))];
  }
  const rankLabel = (s: ReportStudent) => ranks.get(s.studentId) ?? unranked;
  const keyword = search.trim().toLocaleLowerCase("vi");
  const filtered = ordered.filter(s => {
    if (group === "passed" && !s.passed) return false;
    if (group === "exempt" && (s.score != null || s.missing)) return false;
    if (group === "failed" && (s.passed || s.score == null)) return false;
    if (group === "missing" && !s.missing) return false;
    return (s.studentCode + " " + s.name).toLocaleLowerCase("vi").includes(keyword);
  });

  const scopeLabel = (row.classTermId ? "lớp " : "") + row.className;
  const groupLabel = { total: "Tất cả", passed: "Đạt", failed: "Chưa đạt", missing: "Thiếu điểm", exempt: "Miễn" }[group];
  return <Modal open title={`Chi tiết ${scopeLabel}`} width={showRank ? 1140 : 1040} onCancel={onClose}
    footer={<Button onClick={onClose}>Đóng</Button>}>
    <Typography.Paragraph type="secondary">{caption}
      {value && ` · Ngưỡng đạt ${scoreFormat.format(value.threshold)}`}
    </Typography.Paragraph>
    {error && <Alert type="error" title={error} action={<Button onClick={onRefresh}>Tải lại báo cáo</Button>} />}
    {changed && <Alert type="warning" title="Số liệu đã thay đổi từ khi mở báo cáo."
      action={<Button onClick={onRefresh}>Tải lại báo cáo</Button>} />}
    {!error && !changed && <>
      {showRank && <Typography.Paragraph type="secondary">
        Xếp hạng trong lớp theo điểm trung bình học kỳ. Bằng điểm thì đồng hạng. Học sinh thiếu điểm chưa được xếp hạng.
      </Typography.Paragraph>}
      <Space wrap style={{ marginBottom: 12 }}>
        <Select<ReportFilter> aria-label="Nhóm học sinh" style={{ width: 190 }} value={group} disabled={loading}
          onChange={next => { setGroup(next); setPage(1); }} options={[
            { value: "total", label: `Tất cả (${students.length})` },
            { value: "passed", label: `Đạt (${passed})` },
            { value: "failed", label: `Chưa đạt (${students.length - passed - exempt - missing})` },
            ...(exempt ? [{ value: "exempt" as const, label: `Miễn (${exempt})` }] : []),
            { value: "missing", label: `Thiếu điểm (${missing})` },
          ]} />
        <Input allowClear aria-label="Tìm học sinh trong lớp" placeholder="MSHS hoặc họ tên" value={search}
          onChange={event => { setSearch(event.target.value); setPage(1); }} />
        <ReportExport filename={showRank ? "Xep_hang_lop" : "Chi_tiet_tong_ket"} caption={`${caption} · ${scopeLabel} · ${groupLabel}`} disabled={!filtered.length}
          sheets={() => [{ name: "Học sinh", headers: [...(showRank ? ["Hạng trong lớp"] : []), "MSHS", "Họ và tên", "Lớp", "Điểm TB", "Kết quả", "Môn và cột còn thiếu", ...(showWaived ? ["Môn miễn"] : [])],
            widths: [...(showRank ? [18] : []), 15, 32, 12, 14, 16, 65], rows: filtered.map(s => [
              ...(showRank ? [rankLabel(s)] : []), s.studentCode, s.name, s.className, s.score,
              outcome(s), s.missingColumns.join(", "), ...(showWaived ? [s.exemptSubjects?.join(", ") ?? ""] : [])]) }]} />
      </Space>
      <Table<ReportStudent> rowKey="studentCode" size="small" loading={loading} dataSource={filtered}
        scroll={{ x: showRank ? 1050 : 910, y: "45vh" }} pagination={{ current: page, onChange: setPage, pageSize: 10, showSizeChanger: false,
          showTotal: count => `${count} học sinh` }}
        locale={{ emptyText: <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="Không có học sinh phù hợp" /> }}
        columns={[
          { title: "Hạng trong lớp", hidden: !showRank, width: 130, align: "center", render: (_, s) => rankLabel(s) },
          { title: "MSHS", dataIndex: "studentCode", width: 110 },
          { title: "Họ và tên", dataIndex: "name", width: 190 },
          { title: "Lớp", dataIndex: "className", width: 80 },
          { title: semesterSubjectId == null ? "TB học kỳ" : "TB môn", align: "right", width: 100,
            render: (_, s) => s.score == null ? "—" : scoreFormat.format(s.score) },
          { title: "Kết quả", width: 100, render: (_, s) => outcome(s) },
          { title: "Môn miễn", hidden: !showWaived, render: (_, s) => s.exemptSubjects?.join(", ") || "—" },
          { title: "Môn và cột còn thiếu", render: (_, s) => s.missingColumns.length
            ? s.missingColumns.map((gap, i) => <div key={i}>{gap}</div>) : "—" },
          { title: "Tổng kết", width: 104, render: (_, s) =>
            <SlipLink yearId={yearId} semesterId={semesterId} studentId={s.studentId} /> },
        ]} />
      {missing > 0 && <Typography.Text type="secondary">
        Học sinh thiếu điểm chưa được tính trung bình và chưa tính vào tỷ lệ đạt.
      </Typography.Text>}
    </>}
  </Modal>;
}
