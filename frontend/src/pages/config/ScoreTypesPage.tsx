import { Alert, Button, Form, Input, InputNumber, Modal, Popconfirm, Space, Table, Tooltip, message } from "antd";
import { Link } from "react-router-dom";
import { useState } from "react";
import { addScoreType, deleteScoreType, getScoreTypes, updateScoreType } from "../../api/config";
import { problem } from "../../api/requests";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import PageCard from "../../components/PageCard";
import { useRemote } from "../../components/useRemote";
import type { ScoreType } from "../../types";

type ScoreTypeInput = Pick<ScoreType, "type" | "weight">;
const referencedReason = "Loại kiểm tra đã được dùng trong bảng điểm nên không thể xóa.";

export default function ScoreTypesPage() {
  const { actor } = useSession();
  const writable = can(actor, "CONFIG_WRITE");
  const [revision, setRevision] = useState(0);
  const data = useRemote(getScoreTypes, "Không tải được danh mục loại kiểm tra", revision);
  const [editing, setEditing] = useState<ScoreType | null>();
  const [form] = Form.useForm<ScoreTypeInput>();
  const [busy, setBusy] = useState(false);
  const [notice, holder] = message.useMessage();

  const open = (row: ScoreType | null) => {
    form.setFieldsValue({ type: row?.type ?? "", weight: row?.weight ?? 1 });
    setEditing(row);
  };

  const save = async (values: ScoreTypeInput) => {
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
      {data.error && <Alert title={data.error} type="error" showIcon
        action={<Button onClick={() => setRevision((value) => value + 1)}>Thử lại</Button>} />}
      {actor?.role === "TEACHER" && can(actor,"GRADE_WRITE") && <p>
        Đây là hệ số mặc định của trường. Vào <Link to="/transcript">Bảng điểm môn học</Link>, chọn lớp và môn,
        rồi chọn <strong>Cách tính và chọn điểm cao nhất</strong> để đặt hệ số, loại kiểm tra và số lần riêng của lớp.
      </p>}
      <p>Điểm trung bình môn = Tổng (điểm × hệ số) / Tổng hệ số. Với loại tính theo nhóm, lấy trung bình các điểm được chọn rồi áp dụng hệ số một lần.</p>
      {writable && <Button type="primary" disabled={!data.value} onClick={() => open(null)}>Thêm loại kiểm tra</Button>}
      {!data.error && <Table<ScoreType> rowKey="id" loading={data.loading} dataSource={data.value}
        locale={{ emptyText: data.loading ? "Đang tải…" : "Chưa có loại kiểm tra" }}
        bordered size="small" pagination={false} scroll={{ x: "max-content" }} columns={[
        { title: "Loại kiểm tra", dataIndex: "type" },
        { title: "Hệ số mặc định", dataIndex: "weight", width: 150 },
        ...(writable ? [{ title: "Hành động", key: "action", render: (_: unknown, row: ScoreType) => <Space>
          <Button type="link" onClick={() => open(row)}>Chỉnh sửa</Button>
          {row.referenced ? (
            <Tooltip title={referencedReason}>
              <span tabIndex={0} aria-label={referencedReason}><Button type="link" danger disabled>Xóa</Button></span>
            </Tooltip>
          ) : (
            <Popconfirm title="Xóa loại kiểm tra này?" okText="Xóa" cancelText="Hủy" onConfirm={async () => {
              try {
                await deleteScoreType(row.id);
                notice.success("Đã xóa loại kiểm tra");
              } catch (error) {
                notice.error(problem(error, "Không thể xóa loại kiểm tra"));
              } finally {
                setRevision((value) => value + 1);
              }
            }}><Button type="link" danger>Xóa</Button></Popconfirm>
          )}
        </Space> }] : []),
      ]} />}
    </Space>
    <Modal className="sms-form-dialog" title={editing ? "Chỉnh sửa loại kiểm tra" : "Thêm loại kiểm tra"} open={editing !== undefined} forceRender onCancel={() => setEditing(undefined)} okText="Lưu" cancelText="Hủy" confirmLoading={busy} onOk={() => form.submit()}>
      <Form form={form} layout="vertical" size="large" onFinish={save}>
        <Form.Item name="type" label="Tên loại kiểm tra" rules={[{ required: true, whitespace: true, message: "Nhập tên loại kiểm tra" }]}><Input maxLength={100} /></Form.Item>
        <Form.Item name="weight" label="Hệ số mặc định" rules={[{ required: true, message: "Nhập hệ số" }]}><InputNumber min={0.01} max={100} step={0.01} /></Form.Item>
      </Form>
    </Modal>
  </PageCard>;
}
