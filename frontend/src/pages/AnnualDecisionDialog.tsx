import { Alert, Button, Descriptions, Form, Input, List, Modal, Popconfirm, Select, Typography } from "antd";
import { useCallback, useState } from "react";
import { problem, read, remove, update } from "../api/requests";
import { useRemote } from "../components/useRemote";
import { awards, levels, results, schoolDateTime } from "./school/annualDecisionLabels";

type Judgment = {
  conduct: keyof typeof levels; learning: keyof typeof levels;
  result: keyof typeof results; award?: keyof typeof awards;
};
export type IndividualReview = { subjectIds: string[]; reference: string; judgment: Judgment };
export type AnnualSubject = { subjectId: string; subjectName: string };
type FormValues = { subjectIds?: string[]; note: string; judgment: Judgment };
type Change = { revision: number; at: string; by: string; reason: string; before: Judgment; after: Judgment };
type Context = {
  endpoint: string; pupil: { code: string; name: string; conduct: string | null; learning: string | null; result: string; award: string | null };
  onClose: () => void; onSave: (message: string) => void;
} & ({ mode: "individual"; subjects: AnnualSubject[]; marked: string[]; plan?: IndividualReview }
    | { mode: "correction"; revision: number });

const options = (values: Record<string, string>) => Object.entries(values).map(([value, label]) => ({ value, label }));
const required = [{ required: true, message: "Chọn một giá trị." }];
const changedFields = [
  { name: "conduct", label: "Rèn luyện", values: levels },
  { name: "learning", label: "Học tập", values: levels },
  { name: "result", label: "Kết quả xét", values: results },
  { name: "award", label: "Danh hiệu", values: awards },
] as const;

function describe(value: string | undefined, values: Record<string, string>) {
  return value == null ? "–" : values[value] ?? value;
}

export default function AnnualDecisionDialog(props: Context) {
  const [form] = Form.useForm<FormValues>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const correction = props.mode === "correction";
  const load = useCallback(() => read<Change[]>(`${props.endpoint}/history`), [props.endpoint]);
  const history = useRemote(correction && props.revision > 0 ? load : null, "Không tải được lịch sử điều chỉnh");
  const plan = props.mode === "individual" ? props.plan : undefined;
  const { pupil } = props;
  const judgment = {
    conduct: pupil.conduct ?? undefined, learning: pupil.learning ?? undefined, award: pupil.award ?? undefined,
    result: pupil.result in results ? pupil.result : undefined,
  };

  async function perform(work: () => Promise<unknown>, success: string) {
    setBusy(true);
    setError(undefined);
    try { await work(); props.onSave(success); }
    catch (failure) { setError(problem(failure, "Không lưu được kết quả xét.")); }
    finally { setBusy(false); }
  }

  return <Modal open title={correction ? "Điều chỉnh kết quả đã chốt" : "Xét theo kế hoạch giáo dục cá nhân"}
    width={680} okText={correction ? "Lưu điều chỉnh" : "Lưu kết quả xét"} cancelText="Đóng"
    confirmLoading={busy} onCancel={props.onClose} closable={!busy} keyboard={!busy} mask={{ closable: !busy }}
    cancelButtonProps={{ disabled: busy }} onOk={() => form.submit()}>
    <Typography.Paragraph><strong>{pupil.code} · {pupil.name}</strong></Typography.Paragraph>
    {error && <Alert type="error" title={error} style={{ marginBottom: 12 }} />}
    <Form form={form} layout="vertical" disabled={busy}
      initialValues={{
        subjectIds: props.mode === "individual" ? plan?.subjectIds ?? props.marked : undefined,
        judgment: plan?.judgment ?? judgment, note: plan?.reference,
      }}
      onFinish={(values) => correction
        ? void perform(() => update(`${props.endpoint}/correction`, {
          revision: props.revision, reason: values.note, judgment: values.judgment,
        }), "Đã lưu điều chỉnh kết quả")
        : void perform(() => update(`${props.endpoint}/individual`, {
          subjectIds: values.subjectIds, reference: values.note, judgment: values.judgment,
        }), "Đã lưu kết quả xét theo kế hoạch cá nhân")}>
      {props.mode === "individual" && <>
        <Typography.Paragraph type="secondary">Chọn môn được miễn đánh giá theo kế hoạch giáo dục cá nhân. Trường hợp miễn phần thực hành vẫn ghi kết quả đánh giá thay thế ở môn học.</Typography.Paragraph>
        <Form.Item name="subjectIds" label="Môn được miễn đánh giá" rules={[{ type: "array", required: true, min: 1, message: "Chọn ít nhất một môn." }]}>
          <Select mode="multiple" optionFilterProp="label" placeholder="Chọn môn" options={props.subjects.map((item) =>
            ({ value: item.subjectId, label: item.subjectName }))} />
        </Form.Item>
      </>}
      {changedFields.map((field) => <Form.Item key={field.name} name={["judgment", field.name]} label={field.label}
        rules={field.name === "award" ? undefined : required}>
        <Select allowClear={field.name === "award"} placeholder={field.name === "award" ? "Không có danh hiệu" : "Chọn kết quả"}
          options={options(field.values)} />
      </Form.Item>)}
      <Form.Item name="note" label={correction ? "Lý do điều chỉnh" : "Số hiệu hoặc căn cứ của kế hoạch giáo dục cá nhân"}
        rules={[{ required: true, whitespace: true, message: "Nhập thông tin này để lưu kết quả." }]}>
        <Input.TextArea rows={2} maxLength={1000} />
      </Form.Item>
    </Form>
    {plan && <Popconfirm title="Hủy kết quả xét theo kế hoạch cá nhân?" onConfirm={() => perform(
      () => remove(`${props.endpoint}/individual`), "Đã hủy kết quả xét theo kế hoạch cá nhân")}>
      <Button danger disabled={busy}>Hủy kết quả xét riêng</Button>
    </Popconfirm>}
    {correction && props.revision > 0 && <>
      <Typography.Title level={5}>Lịch sử điều chỉnh</Typography.Title>
      {history.error && <Alert type="error" title={history.error} />}
      <List<Change> size="small" loading={history.loading} dataSource={history.value ?? []} renderItem={(change) =>
        <List.Item key={change.revision} style={{ paddingInline: 0 }}>
          <div style={{ width: "100%" }}>
            <Typography.Text strong>{change.by} · {schoolDateTime.format(new Date(change.at))}</Typography.Text>
            <Typography.Paragraph style={{ marginBottom: 6 }}>{change.reason}</Typography.Paragraph>
            <Descriptions column={1} size="small" items={changedFields
              .filter((field) => change.before[field.name] !== change.after[field.name])
              .map((field) => ({ key: field.name, label: field.label, children:
                `${describe(change.before[field.name], field.values)} → ${describe(change.after[field.name], field.values)}` }))} />
          </div>
        </List.Item>} />
    </>}
  </Modal>;
}
