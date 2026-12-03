import { Alert, Button, Form, Modal, Select, Space, Table, Tag, message } from "antd";
import { useState } from "react";
import { addAssignment, listAssignments, listTeachers, updateAssignment, type TeachingAssignment } from "../api/administration";
import { getWorkflow, semesterLabel } from "../api/workflow";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

type AssignmentForm = Pick<TeachingAssignment, "teacherUserId" | "classTermId" | "semesterSubjectId"> & { semesterId: number };

export default function TeachingPage() {
  const { actor } = useSession();
  const write = can(actor, "TEACHING_WRITE");
  const [open, setOpen] = useState(false);
  const [saving, setSaving] = useState(false);
  const [revision, setRevision] = useState(0);
  const [form] = Form.useForm<AssignmentForm>();
  const term = Form.useWatch("semesterId", form);
  const [messages, holder] = message.useMessage();
  const assignments = useRemote(listAssignments, "Không tải được phân công", revision);
  const teachers = useRemote(open ? listTeachers : null, "Không tải được danh sách giáo viên");
  const catalog = useRemote(open ? getWorkflow : null, "Không tải được danh mục học kỳ, lớp và môn");

  async function save(action: () => Promise<unknown>, close?: boolean) {
    setSaving(true);
    try {
      await action();
      setRevision((old) => old + 1);
      if (close) setOpen(false);
      messages.success("Đã cập nhật phân công");
    } catch (error) {
      messages.error(problem(error, "Không lưu được phân công"));
    } finally {
      setSaving(false);
    }
  }

  return <PageCard title="Phân công giảng dạy">
    {holder}
    {assignments.error && <Alert type="error" title={assignments.error} showIcon />}
    {write && <Space style={{ marginBottom: 12 }}><Button type="primary" onClick={() => { form.resetFields(); setOpen(true); }}>Thêm phân công</Button></Space>}
    <Table<TeachingAssignment> rowKey="id" size="small" loading={assignments.loading} dataSource={assignments.value ?? []} scroll={{ x: "max-content" }} columns={[
      { title: "Giáo viên", dataIndex: "teacherName" }, { title: "Lớp", dataIndex: "className" }, { title: "Môn", dataIndex: "subjectName" },
      { title: "Trạng thái", render: (_, row) => <Tag color={row.active ? "green" : "default"}>{row.active ? "Có hiệu lực" : "Đã dừng"}</Tag> },
      ...(write ? [{ title: "Hành động", render: (_: unknown, row: TeachingAssignment) => <Button type="link" disabled={saving} onClick={() => void save(() => updateAssignment(row.id, !row.active))}>{row.active ? "Dừng" : "Kích hoạt"}</Button> }] : []),
    ]} />
    <Modal className="sms-form-dialog" title="Thêm phân công giảng dạy" open={open} onCancel={() => setOpen(false)} okText="Lưu" cancelText="Hủy" confirmLoading={saving} onOk={() => form.submit()}>
      {(catalog.error || teachers.error) && <Alert type="error" title={catalog.error || teachers.error} showIcon />}
      <Form<AssignmentForm> form={form} layout="vertical" size="large" onFinish={({ teacherUserId, classTermId, semesterSubjectId }) => void save(() => addAssignment({ teacherUserId, classTermId, semesterSubjectId }), true)}>
        <Form.Item name="teacherUserId" label="Giáo viên" rules={[{ required: true }]}><Select showSearch optionFilterProp="label" loading={teachers.loading} options={teachers.value?.map((t) => ({ value: t.id, label: `${t.displayName} · ${t.username}` }))} /></Form.Item>
        <Form.Item name="semesterId" label="Học kỳ" rules={[{ required: true }]}><Select loading={catalog.loading} options={catalog.value?.semesters.map((s) => ({ value: s.id, label: semesterLabel(s) }))} onChange={() => form.setFieldsValue({ classTermId: undefined, semesterSubjectId: undefined })} /></Form.Item>
        <Form.Item name="classTermId" label="Lớp" rules={[{ required: true }]}><Select disabled={term == null} options={catalog.value?.classes.filter((c) => c.semesterId === term).map((c) => ({ value: c.id, label: c.name }))} /></Form.Item>
        <Form.Item name="semesterSubjectId" label="Môn học" rules={[{ required: true }]}><Select disabled={term == null} options={catalog.value?.subjects.filter((s) => s.semesterId === term).map((s) => ({ value: s.id, label: s.name }))} /></Form.Item>
      </Form>
    </Modal>
  </PageCard>;
}
