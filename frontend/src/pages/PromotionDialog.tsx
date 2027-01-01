import { Alert, Button, Checkbox, Grid, Modal, Select, Spin, Table, Typography } from "antd";
import type { ColumnsType } from "antd/es/table";
import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import { create, problem, read } from "../api/requests";
import { useRemote } from "../components/useRemote";

interface Pupil {
  studentId: number;
  studentCode: string;
  name: string;
  active: boolean;
  assignedClassId: number | null;
  assignedClass: string | null;
}

interface Plan {
  schoolYear: string;
  sourceClass: string;
  suggestedClass: string | null;
  suggestedClassId: number | null;
  targetIssue: string | null;
  classes: { id: number; name: string }[];
  students: Pupil[];
}

interface Check {
  issues: { studentId: number; message: string }[];
  additions: number;
}

type DialogProps = { classId: number; onClose: () => void; onComplete: (total: number) => void };

export default function PromotionDialog({ classId, onClose, onComplete }: DialogProps) {
  const endpoint = `/v1/class/${classId}/promotion`;
  const load = useCallback(() => read<Plan>(endpoint), [endpoint]);
  const plan = useRemote(load, "Không tải được danh sách xếp lớp năm sau");
  if (plan.value) return <PromotionForm plan={plan.value} endpoint={endpoint} onClose={onClose} onComplete={onComplete} />;
  return <Modal open title="Xếp lớp năm sau" onCancel={onClose} footer={<Button onClick={onClose}>Đóng</Button>}>
    {plan.error ? <Alert type="error" title={plan.error} /> : <Spin />}
  </Modal>;
}

function PromotionForm({ plan, endpoint, onClose, onComplete }: Omit<DialogProps, "classId"> & { plan: Plan; endpoint: string }) {
  const [choices, setChoices] = useState<Record<number, number | null>>(() => Object.fromEntries(plan.students
    .filter((pupil) => pupil.active && pupil.assignedClassId == null)
    .map((pupil) => [pupil.studentId, plan.suggestedClassId ?? 0])));
  const [checked, setChecked] = useState<Check>();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string>();
  const wide = Grid.useBreakpoint().sm;
  const selected = plan.students.filter((pupil) => choices[pupil.studentId] != null);
  const rows = selected.map((pupil) => ({ studentId: pupil.studentId, classId: choices[pupil.studentId]! }));
  const reviewed = checked != null && checked.issues.length === 0;
  const options = plan.classes.map(({id, name}) => ({ value: id, label: name }));
  const invalid = new Map(checked?.issues.map((issue) => [issue.studentId, issue.message]));

  function choose(studentId: number, value: number | null) {
    setChoices((previous) => ({ ...previous, [studentId]: value }));
    setChecked(undefined);
    setError(undefined);
  }

  async function submit() {
    setSaving(true);
    setError(undefined);
    try {
      const result = await create<Check>(reviewed ? endpoint : `${endpoint}/preview`, { rows });
      if (reviewed && !result.issues.length) onComplete(result.additions);
      else setChecked(result);
    } catch (failure) {
      setError(problem(failure, "Không xử lý được danh sách. Vui lòng kiểm tra lại."));
      setChecked(undefined);
    } finally { setSaving(false); }
  }

  const columns: ColumnsType<Pupil> = [
    { title: "Chọn", width: 62, align: "center", render: (_, row) => <Checkbox aria-label={`Chọn ${row.name}`}
      checked={choices[row.studentId] != null} disabled={saving || !!plan.targetIssue || !row.active || row.assignedClassId != null}
      onChange={(event) => choose(row.studentId, event.target.checked ? plan.suggestedClassId ?? 0 : null)} /> },
    { title: "MSHS", dataIndex: "studentCode", width: 105, responsive: ["sm"] },
    { title: "Họ và tên", width: 150, render: (_, row) => <>{row.name}
      {!wide && <div><Typography.Text type="secondary">{row.studentCode}</Typography.Text></div>}</> },
    { title: "Lớp năm sau", render: (_, row) => {
      if (!row.active) return <Typography.Text type="secondary">Hồ sơ đã ngừng hoạt động</Typography.Text>;
      if (row.assignedClass) return <Typography.Text>Đã xếp vào {row.assignedClass}</Typography.Text>;
      if (choices[row.studentId] == null) return <Typography.Text type="secondary">Bỏ qua</Typography.Text>;
      return <Select aria-label={`Lớp năm sau của ${row.name}`} style={{ width: "100%", minWidth: 126 }}
        value={choices[row.studentId] || undefined} options={options} placeholder="Chọn lớp"
        disabled={saving || !!plan.targetIssue} status={invalid.has(row.studentId) ? "error" : undefined}
        onChange={(value) => choose(row.studentId, value)} />;
    } },
    ...(invalid.size ? [{ title: "Cần xử lý", width: 215, render: (_: unknown, row: Pupil) => invalid.get(row.studentId) ?? "–" }] : []),
  ];

  return <Modal open width={840} title={`Xếp lớp năm sau · ${plan.sourceClass}`} onCancel={onClose} mask={{ closable: !saving }}
    closable={!saving} keyboard={!saving} cancelText="Đóng" cancelButtonProps={{ disabled: saving }}
    okText={reviewed ? "Xác nhận xếp lớp" : "Kiểm tra danh sách"} confirmLoading={saving}
    okButtonProps={{ disabled: !!plan.targetIssue || !rows.length || rows.some((row) => !row.classId) }} onOk={() => void submit()}>
    <p>Học kỳ I · {plan.schoolYear}{plan.suggestedClassId && ` · Lớp gợi ý ${plan.suggestedClass}`}</p>
    <p>Chỉ xếp học sinh đã được xét lên lớp. Bạn có thể chọn lớp khác cùng khối cho từng em trước khi xác nhận.</p>
    {plan.targetIssue && <Alert type="warning" title={plan.targetIssue} action={<Link to="/school-years">Quản lý năm học</Link>} style={{ marginBottom: 12 }} />}
    {!plan.targetIssue && plan.suggestedClass && !plan.suggestedClassId && <Alert type="warning" style={{ marginBottom: 12 }}
      title={`Chưa có lớp ${plan.suggestedClass}. Tạo lớp tại Quản lý năm học hoặc chọn lớp khác cùng khối.`}
      action={<Link to="/school-years">Quản lý năm học</Link>} />}
    {error && <Alert type="error" title={error} style={{ marginBottom: 12 }} />}
    {invalid.size > 0 && <Alert type="error" title="Kiểm tra các dòng có lỗi trước khi xác nhận." style={{ marginBottom: 12 }} />}
    {reviewed && <Alert type="info" title={`${checked.additions} học sinh sẵn sàng được xếp lớp.`} style={{ marginBottom: 12 }} />}
    <Table rowKey="studentId" size="small" columns={columns} dataSource={plan.students}
      scroll={{ x: "max-content", y: 355 }} pagination={false} locale={{ emptyText: "Chưa có học sinh đủ điều kiện lên lớp" }} />
  </Modal>;
}
