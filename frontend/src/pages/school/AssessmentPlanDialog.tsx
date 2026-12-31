import { Alert, Form, InputNumber, Modal } from "antd";
import { useCallback, useState } from "react";
import { problem, read, update } from "../../api/requests";
import type { SemesterSubject } from "../../api/schoolYears";
import { useRemote } from "../../components/useRemote";

type ScoreType = { id: number; name: string; weight: number };
type Requirement = { scoreTypeId: number; name: string; weight: number; count: number };
type Plan = { types: ScoreType[]; requirements: Requirement[] };
type FormValues = { counts: Record<number, number | null> };

export default function AssessmentPlanDialog({ subject, onClose, onSaved }: {
  subject: SemesterSubject; onClose: () => void; onSaved: () => void;
}) {
  const endpoint = "/v1/workflow/assessment-plan/" + subject.id;
  const load = useCallback(() => read<Plan>(endpoint), [endpoint]);
  const plan = useRemote(load, "Không tải được kế hoạch cột điểm");
  const [form] = Form.useForm<FormValues>();
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string>();
  const types = new Map(plan.value?.types.map(type => [type.id, type]) ?? []);
  for (const item of plan.value?.requirements ?? []) {
    types.set(item.scoreTypeId, { id: item.scoreTypeId, name: item.name, weight: item.weight });
  }

  async function save(values: FormValues) {
    setSaving(true);
    setError(undefined);
    try {
      const requirements = Object.entries(values.counts ?? {})
        .filter(([, count]) => count != null && count > 0)
        .map(([id, count]) => ({ scoreTypeId: Number(id), count }));
      await update(endpoint, { requirements });
      onSaved();
    } catch (failure) {
      setError(problem(failure, "Không lưu được kế hoạch cột điểm."));
    } finally {
      setSaving(false);
    }
  }

  return <Modal title={`Kế hoạch cột điểm · ${subject.name}`} open onCancel={onClose} okText="Lưu kế hoạch"
    cancelText="Đóng" confirmLoading={saving} okButtonProps={{ disabled: !plan.value }} onOk={() => form.submit()}>
    {(error || plan.error) && <Alert showIcon type="error" title={error || plan.error} />}
    <p>Nhập số cột tối thiểu theo từng loại kiểm tra. Ví dụ, 2 cột Thường xuyên tương ứng lần 1 và lần 2. Để trống hoặc nhập 0 nếu loại đó không bắt buộc.</p>
    {plan.value && <Form form={form} layout="vertical" onFinish={save} initialValues={{
      counts: Object.fromEntries(plan.value.requirements.map(item => [item.scoreTypeId, item.count])),
    }}>
      {[...types.values()].map(type => <Form.Item key={type.id} name={["counts", String(type.id)]}
        label={`${type.name} · Hệ số ${type.weight}`} rules={[{ type: "integer", min: 0, max: 30 }]}>
        <InputNumber min={0} max={30} precision={0} style={{ width: "100%" }} />
      </Form.Item>)}
    </Form>}
  </Modal>;
}
