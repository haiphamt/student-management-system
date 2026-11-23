import { Alert, Button, Descriptions, Form, Input, Modal, Select, Space, Table, Tag, message } from "antd";
import { useState } from "react";
import dayjs from "dayjs";
import { getRequests, reviewRequest, type GradeChangeRequest } from "../api/workflow";
import { problem } from "../api/requests";
import { can } from "../auth/access";
import { useSession } from "../auth/context";
import PageCard from "../components/PageCard";
import { useRemote } from "../components/useRemote";

const status = {
  PENDING: { label: "Đang chờ", color: "gold" },
  APPROVED: { label: "Đã duyệt", color: "green" },
  REJECTED: { label: "Đã từ chối", color: "red" },
};

export default function GradeRequestsPage() {
  const { actor } = useSession();
  const canApprove = can(actor, "GRADE_APPROVE");
  const [revision, setRevision] = useState(0);
  const [filter, setFilter] = useState<GradeChangeRequest["status"]>();
  const [selected, setSelected] = useState<GradeChangeRequest>();
  const [working, setWorking] = useState(false);
  const [form] = Form.useForm<{ reviewNote?: string }>();
  const [messages, holder] = message.useMessage();
  const requests = useRemote(getRequests, "Không tải được danh sách đề nghị sửa điểm", revision);
  const reviewable = selected?.status === "PENDING" && canApprove;

  async function review(approve: boolean) {
    if (!selected || !reviewable) return;
    const { reviewNote } = await form.validateFields();
    setWorking(true);
    try {
      await reviewRequest(selected.id, { approve, reviewNote: reviewNote?.trim() || undefined });
      messages.success(approve ? "Đã duyệt và cập nhật điểm" : "Đã từ chối đề nghị");
      setSelected(undefined);
      setRevision((old) => old + 1);
    } catch (error) {
      messages.error(problem(error, "Không xử lý được đề nghị"));
    } finally {
      setWorking(false);
    }
  }

  return <PageCard title={canApprove ? "Xét duyệt đề nghị sửa điểm" : "Đề nghị sửa điểm của tôi"}>
    {holder}
    {requests.error && <Alert title={requests.error} type="error" showIcon style={{ marginBottom: 12 }} />}
    <Space wrap style={{ marginBottom: 12 }}>
      <label htmlFor="request-status">Trạng thái</label>
      <Select id="request-status" allowClear listHeight={180} style={{ minWidth: 168 }} value={filter} onChange={setFilter} placeholder="Tất cả" options={Object.entries(status).map(([value, entry]) => ({ value, label: entry.label }))} />
      <Button onClick={() => setRevision((old) => old + 1)}>Làm mới</Button>
    </Space>
    <Table<GradeChangeRequest> rowKey="id" size="small" loading={requests.loading} dataSource={(requests.value ?? []).filter((r) => !filter || r.status === filter)} scroll={{ x: "max-content" }} locale={{ emptyText: "Chưa có đề nghị phù hợp" }} columns={[
      { title: "Mã đơn", dataIndex: "id" },
      { title: "Học sinh", dataIndex: "studentName" },
      { title: "Lớp", dataIndex: "className" },
      { title: "Môn", dataIndex: "subjectName" },
      { title: "Người gửi", dataIndex: "requestedBy" },
      { title: "Điểm đề nghị", dataIndex: "proposedScore" },
      { title: "Trạng thái", render: (_, item) => <Tag color={status[item.status].color}>{status[item.status].label}</Tag> },
      { title: "Hành động", render: (_, item) => <Button type="link" onClick={() => { form.resetFields(); setSelected(item); }}>{item.status === "PENDING" && canApprove ? "Xét duyệt" : "Xem chi tiết"}</Button> },
    ]} />
    <Modal title={selected ? `Đề nghị sửa điểm #${selected.id}` : "Đề nghị sửa điểm"} open={Boolean(selected)} onCancel={() => setSelected(undefined)} width={640} footer={reviewable ? [
      <Button key="close" disabled={working} onClick={() => setSelected(undefined)}>Đóng</Button>,
      <Button key="deny" danger disabled={working} onClick={() => void review(false)}>Từ chối</Button>,
      <Button key="approve" type="primary" loading={working} onClick={() => void review(true)}>Duyệt điểm</Button>,
    ] : <Button onClick={() => setSelected(undefined)}>Đóng</Button>}>
      {selected && <Descriptions size="small" column={1} items={[
        { key: "student", label: "Học sinh", children: selected.studentName },
        { key: "subject", label: "Lớp và môn", children: `${selected.className} · ${selected.subjectName}` },
        { key: "scores", label: "Điểm khi gửi / Điểm đề nghị", children: `${selected.currentScore ?? "–"} / ${selected.proposedScore}` },
        { key: "reason", label: "Lý do", children: selected.reason },
        { key: "by", label: "Người gửi", children: selected.requestedBy },
        { key: "time", label: "Thời điểm gửi", children: dayjs(selected.requestedAt).format("DD/MM/YYYY HH:mm") },
        { key: "status", label: "Trạng thái", children: status[selected.status].label },
        ...(selected.reviewedBy ? [{ key: "reviewed", label: "Người duyệt", children: `${selected.reviewedBy}${selected.reviewedAt ? ` · ${dayjs(selected.reviewedAt).format("DD/MM/YYYY HH:mm")}` : ""}` }] : []),
        ...(selected.reviewNote ? [{ key: "note", label: "Ghi chú duyệt", children: selected.reviewNote }] : []),
      ]} />}
      {reviewable && <Form form={form} layout="vertical" style={{ marginTop: 12 }}><Form.Item name="reviewNote" label="Ghi chú xét duyệt"><Input.TextArea rows={3} maxLength={500} showCount /></Form.Item></Form>}
    </Modal>
  </PageCard>;
}
