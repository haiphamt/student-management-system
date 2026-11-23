import {
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Table,
  message,
} from "antd";
import type { ColumnsType } from "antd/es/table";
import { DeleteOutlined, EditOutlined, PlusOutlined } from "@ant-design/icons";
import { useEffect, useState } from "react";
import {
  addGrade,
  deleteGrade,
  getGrades,
  getMaxTotal,
  updateGrade,
  updateMaxTotal,
} from "../../api/config";
import { problem as extractError } from "../../api/requests";
import type { Grade } from "../../types";

export default function ClassRulesPage() {
  const [maxTotal, setMaxTotal] = useState<number | null>(null);
  const [newMax, setNewMax] = useState<number | null>(null);
  const [grades, setGrades] = useState<Grade[]>([]);
  const [modal, setModal] = useState<{ open: boolean; editing?: Grade }>({ open: false });
  const [form] = Form.useForm();
  const [messageApi, contextHolder] = message.useMessage();

  useEffect(() => {
    let active = true;
    void Promise.all([getMaxTotal(), getGrades()]).then(([max, list]) => {
      if (active) {
        setMaxTotal(max);
        setGrades(list);
      }
    }).catch(() => { if (active) messageApi.error("Không tải được quy định lớp"); });
    return () => { active = false; };
  }, [messageApi]);

  const saveMax = async () => {
    if (newMax == null) return;
    try {
      setMaxTotal(await updateMaxTotal(newMax));
      setNewMax(null);
      messageApi.success("Đã lưu sĩ số tối đa");
    } catch (err) {
      messageApi.error(extractError(err, "Lưu thất bại"));
    }
  };

  const submitGrade = async () => {
    const v = await form.validateFields();
    try {
      const list = modal.editing
        ? await updateGrade(modal.editing.id, v.grade)
        : await addGrade(v.grade);
      setGrades(list);
      setModal({ open: false });
      form.resetFields();
      messageApi.success("Đã lưu khối");
    } catch (err) {
      messageApi.error(extractError(err, "Lưu khối thất bại"));
    }
  };

  const remove = async (id: number) => {
    try {
      setGrades(await deleteGrade(id));
      messageApi.success("Đã xoá khối");
    } catch (err) {
      messageApi.error(extractError(err, "Xoá khối thất bại"));
    }
  };

  const columns: ColumnsType<Grade> = [
    { title: "Tên Khối", dataIndex: "grade", key: "grade" },
    {
      title: "",
      key: "action",
      width: 100,
      render: (_v, record) => (
        <span style={{ display: "inline-flex", gap: 16 }}>
          <Popconfirm title="Xoá khối này?" onConfirm={() => remove(record.id)}>
            <DeleteOutlined style={{ color: "#ff4d4f", cursor: "pointer" }} />
          </Popconfirm>
          <EditOutlined
            style={{ color: "#1677ff", cursor: "pointer" }}
            onClick={() => {
              form.setFieldsValue({ grade: record.grade });
              setModal({ open: true, editing: record });
            }}
          />
        </span>
      ),
    },
  ];

  return (
    <div>
      {contextHolder}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Thay đổi qui định về khối lớp
      </h2>
      <Card style={{ maxWidth: 520, margin: "0 auto" }}>
        <div style={{ display: "flex", alignItems: "center", justifyContent: "center", gap: 12, marginBottom: 16 }}>
          <span>SL :</span>
          <Input disabled value={maxTotal != null ? String(maxTotal) : ""} style={{ width: 70 }} />
          <span>
            <span style={{ color: "#ff4d4f" }}>*</span> Sĩ Số Tối Đa:
          </span>
          <InputNumber min={0} value={newMax ?? undefined} onChange={(v) => setNewMax(v as number)} style={{ width: 120 }} />
          <Button type="primary" onClick={saveMax}>
            Lưu
          </Button>
        </div>

        <Table
          rowKey="id"
          size="small"
          bordered
          pagination={false}
          columns={columns}
          dataSource={grades}
        />
        <div style={{ textAlign: "center", marginTop: 16 }}>
          <Button
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => {
              form.resetFields();
              setModal({ open: true });
            }}
          >
            Thêm khối
          </Button>
        </div>
      </Card>

      <Modal
        title={modal.editing ? "Sửa Khối" : "Thêm Khối"}
        open={modal.open}
        onOk={submitGrade}
        onCancel={() => setModal({ open: false })}
        okText="OK"
        cancelText="Cancel"
      >
        <Form form={form} layout="vertical">
          <Form.Item label="Tên Khối" name="grade" rules={[{ required: true, message: "Nhập tên khối" }]}>
            <InputNumber min={1} style={{ width: "100%" }} placeholder="Nhập tên khối" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
