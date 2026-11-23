import { Alert, Button, Form, Input, InputNumber, Modal, Popconfirm, Space, Table, message } from "antd";
import { useState } from "react";
import { addScoreType, deleteScoreType, getScoreTypes, updateScoreType } from "../../api/config";
import { problem } from "../../api/requests";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import PageCard from "../../components/PageCard";
import { useRemote } from "../../components/useRemote";
import type { ScoreType } from "../../types";

export default function ScoreTypesPage() {
  const { actor } = useSession();
  const writable = can(actor, "CONFIG_WRITE");
  const [revision, setRevision] = useState(0);
  const data = useRemote(getScoreTypes, "Không tải được danh mục loại kiểm tra", revision);
  const [editing, setEditing] = useState<ScoreType | null>();
  const [form] = Form.useForm<Omit<ScoreType, "id">>();
  const [busy, setBusy] = useState(false);
  const [notice, holder] = message.useMessage();

  const open = (row: ScoreType | null) => {
    form.setFieldsValue(row ?? { type: "", weight: 1 });
    setEditing(row);
  };

  const save = async (values: Omit<ScoreType, "id">) => {
    setBusy(true);
    try {
      if (editing) await updateScoreType(editing.id, values);
      else await addScoreType(values);
      setEditing(undefined);
      setRevision((value) => value + 1);
      notice.success("Đã lưu loại kiểm tra");
    } catch (error) {
      notice.error(problem(error, "Không lưu được loại kiểm tra"));
    } finally {
      setBusy(false);
    }
  };

  return <PageCard title="Quy định loại kiểm tra">
    {holder}
    <Space orientation="vertical" size="middle" style={{ width: "100%" }}>
      {data.error && <Alert title={data.error} type="error" showIcon />}
      <p>Hệ số mặc định được ghi lại trên mỗi cột điểm khi tạo cột.</p>
      {writable && <Button type="primary" onClick={() => open(null)}>Thêm loại kiểm tra</Button>}
      <Table<ScoreType> rowKey="id" loading={data.loading} dataSource={data.value} bordered size="small" pagination={false} columns={[
        { title: "Loại kiểm tra", dataIndex: "type" },
        { title: "Hệ số mặc định", dataIndex: "weight", width: 150 },
        ...(writable ? [{ title: "Hành động", key: "action", render: (_: unknown, row: ScoreType) => <Space>
          <Button type="link" onClick={() => open(row)}>Chỉnh sửa</Button>
          <Popconfirm title="Ngừng sử dụng loại kiểm tra này?" onConfirm={async () => {
            try {
              await deleteScoreType(row.id);
              setRevision((value) => value + 1);
              notice.success("Đã ngừng sử dụng");
            } catch (error) {
              notice.error(problem(error, "Không thể ngừng sử dụng"));
            }
          }}><Button type="link" danger>Ngừng sử dụng</Button></Popconfirm>
        </Space> }] : []),
      ]} />
    </Space>
    <Modal title={editing ? "Chỉnh sửa loại kiểm tra" : "Thêm loại kiểm tra"} open={editing !== undefined} forceRender onCancel={() => setEditing(undefined)} okText="Lưu" cancelText="Hủy" confirmLoading={busy} onOk={() => form.submit()}>
      <Form form={form} layout="vertical" onFinish={save}>
        <Form.Item name="type" label="Tên loại kiểm tra" rules={[{ required: true, whitespace: true, message: "Nhập tên loại kiểm tra" }]}><Input maxLength={120} /></Form.Item>
        <Form.Item name="weight" label="Hệ số mặc định" rules={[{ required: true, message: "Nhập hệ số" }]}><InputNumber min={0.01} max={100} step={0.01} /></Form.Item>
      </Form>
    </Modal>
  </PageCard>;
}
