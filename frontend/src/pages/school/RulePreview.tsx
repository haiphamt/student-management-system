import { Alert, Button, Space, Table, Typography } from "antd";
import { useState } from "react";
import { create, problem } from "../../api/requests";
import type { Semester } from "../../types";

type Rules = Pick<Semester, "minAge" | "maxAge" | "maxClassSize" | "scoreScale" | "subjectPassScore" | "termPassScore">;
interface Impact {
  total: number;
  results: { label: string; before: number; after: number; changed: number }[];
  overCapacity: string[];
  outsideAge: number;
}

export default function RulePreview({ semester, rules }: { semester: Semester; rules: Rules }) {
  const [impact, setImpact] = useState<Impact>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const valid = Object.values(rules).every(Number.isFinite) && rules.minAge <= rules.maxAge;
  async function load() {
    setBusy(true);
    setError(undefined);
    setImpact(undefined);
    try {
      setImpact(await create<Impact>("/v1/workflow/reports/rule-preview", { semesterId: semester.id, ...rules }));
    } catch (cause) {
      setError(problem(cause, "Không xem trước được ảnh hưởng của quy định."));
    } finally {
      setBusy(false);
    }
  }
  return <Space orientation="vertical" style={{ width: "100%" }}>
    <Button block onClick={load} loading={busy} disabled={!valid}>Xem trước ảnh hưởng</Button>
    {error && <Alert showIcon type="error" title={error} />}
    {impact && <>
      <Typography.Text strong>Điểm đạt môn {semester.subjectPassScore} → {rules.subjectPassScore} · Học kỳ {semester.termPassScore} → {rules.termPassScore}</Typography.Text>
      <div>Tính trên {impact.total} học sinh theo BM5, giữ nguyên lịch và danh sách hiện tại. Chưa tính trung bình khi còn thiếu điểm. Bản đã phát hành được giữ nguyên.</div>
      {!!impact.overCapacity.length && <Alert showIcon type="error" title={"Chưa thể lưu sĩ số tối đa " + rules.maxClassSize}
        description={"Các lớp vượt giới hạn và sĩ số hiện có gồm " + impact.overCapacity.join(", ")} />}
      {impact.outsideAge > 0 && <Alert showIcon type="warning"
        title={impact.outsideAge + " hồ sơ tiếp nhận trong kỳ nằm ngoài khoảng tuổi đề xuất."}
        description="Các hồ sơ đã tiếp nhận vẫn được giữ nguyên." />}
      <Table size="small" pagination={false} dataSource={impact.results.map((row, key) => ({ ...row, key }))}
        scroll={{ x: 400 }} columns={[
          { title: "Phạm vi", dataIndex: "label" },
          { title: "Đạt hiện tại", dataIndex: "before", align: "right" },
          { title: "Đạt dự kiến", dataIndex: "after", align: "right" },
          { title: "Đổi kết quả", dataIndex: "changed", align: "right" },
        ]} />
    </>}
  </Space>;
}
