import { Alert, DatePicker, Form, Input, InputNumber, Modal, Radio, Select } from "antd";
import dayjs, { type Dayjs } from "dayjs";
import { useState } from "react";
import { saveGradeRule, type Gradebook, type GradeScope, type ScoreTypeOption } from "../api/workflow";
import { problem } from "../api/requests";

type Values = { type: number; name?: string; attempts: number; weight: number; best: boolean; count: number; date: Dayjs };

export default function GradeRuleDialog({ scope, types, book, onClose, onSaved }: {
  scope: GradeScope; types: ScoreTypeOption[]; book: Gradebook; onClose: () => void; onSaved: () => void;
}) {
  const [form] = Form.useForm<Values>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const choices = new Map(types.map(t => [t.id,t]));
  for (const rule of book.rules) choices.set(rule.scoreTypeId, { ...rule, id: rule.scoreTypeId });
  const first = types.find(t => t.name === "Thường xuyên")?.id ?? types[0]?.id ?? 0;
  const type = Form.useWatch("type",form) ?? first;
  const best = Form.useWatch("best",form);
  const attempts = Form.useWatch("attempts",form);
  const minimum = (id: number) => book.requirements.find(r => r.scoreTypeId === id)?.count ?? 1;
  const actual = (id: number) => book.columns.filter(c => c.scoreTypeId === id).length;
  const last = (id: number) => Math.max(0,...book.columns.filter(c => c.scoreTypeId === id).map(c => c.columnNo));
  function defaults(id: number) {
    const rule = book.rules.find(r => r.scoreTypeId === id);
    return { type: id, name: "", weight: choices.get(id)?.weight ?? 1,
      attempts: Math.max(last(id),minimum(id)), best: !!rule?.bestCount, count: rule?.bestCount ?? minimum(id), date: dayjs() };
  }
  async function save(values: Values) {
    setBusy(true);
    try {
      await saveGradeRule({ ...scope, scoreTypeId: values.type || undefined, name: values.name?.trim(),
        attempts: values.attempts, weight: values.weight, bestCount: values.best ? values.count : undefined,
        assessedOn: values.date.format("YYYY-MM-DD") });
      onSaved();
    } catch (e) { setError(problem(e,"Không lưu được cách tính điểm")); }
    finally { setBusy(false); }
  }
  return <Modal open title="Cách tính điểm của lớp và môn đang chọn" onCancel={onClose} confirmLoading={busy}
    onOk={() => form.submit()} okText="Áp dụng cho cả lớp" cancelText="Hủy">
    <Form form={form} layout="vertical" initialValues={defaults(first)} onFinish={save}>
      <Form.Item name="type" label="Loại kiểm tra">
        <Select onChange={id => { form.setFieldsValue(defaults(id)); setError(""); }} options={[
          ...[...choices.values()].map(t => ({value:t.id,label:t.name})), {value:0,label:"+ Loại kiểm tra riêng"}
        ]} />
      </Form.Item>
      {type === 0 && <Form.Item name="name" label="Tên loại kiểm tra" rules={[{ required:true, whitespace:true }]}>
        <Input placeholder="Ví dụ Một tiết" maxLength={100} />
      </Form.Item>}
      <Form.Item name="weight" label="Hệ số mỗi điểm" rules={[{required:true}]}><InputNumber precision={3} min={0.001} max={99999.999} /></Form.Item>
      <Form.Item name="attempts" label="Tổng số lần kiểm tra" rules={[{required:true}]}
        extra={`Đã có ${actual(type)} cột. Hệ thống chỉ tạo thêm cột còn thiếu và giữ nguyên điểm cũ.`}>
        <InputNumber precision={0} min={Math.max(last(type),minimum(type))} max={30} />
      </Form.Item>
      <Form.Item name="date" label="Ngày kiểm tra cho cột mới" hidden={attempts <= actual(type)} rules={[{required:true}]}>
        <DatePicker format="DD/MM/YYYY" />
      </Form.Item>
      <Form.Item name="best" label="Điểm dùng để tính trung bình">
        <Radio.Group options={[{value:false,label:"Tất cả các lần"},{value:true,label:"Chọn điểm cao nhất từng học sinh"}]} />
      </Form.Item>
      {best && <Form.Item name="count" label="Số điểm cao nhất cần lấy" dependencies={["attempts"]}
        rules={[{ required:true, type:"number", min:minimum(type), max:attempts, message:`Chọn từ ${minimum(type)} đến ${attempts} điểm` }]}
        extra={`Tối thiểu ${minimum(type)} điểm. Nếu chưa đủ, điểm trung bình sẽ để trống.`}>
        <InputNumber precision={0} min={minimum(type)} max={attempts} />
      </Form.Item>}
      <p>Thay đổi sẽ tính lại trung bình của cả lớp, kể cả điểm đã công bố.</p>
      {error && <Alert type="error" title={error} />}
    </Form>
  </Modal>;
}
