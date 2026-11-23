import {
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Space,
  Table,
  message,
} from "antd";
import type { ColumnsType } from "antd/es/table";
import { DeleteOutlined, EditOutlined, PlusOutlined } from "@ant-design/icons";
import { useEffect, useState } from "react";
import {
  addSubject,
  deleteSubject,
  getSubjects,
  updateSubject,
} from "../../api/config";
import { problem as extractError } from "../../api/requests";
import type { Subject } from "../../types";

export default function SubjectRulesPage() {
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [modal, setModal] = useState<{ open: boolean; editing?: Subject }>({ open: false });
  const [form] = Form.useForm();
  const [messageApi, contextHolder] = message.useMessage();

  useEffect(() => {
    let active = true;
    void getSubjects().then((list) => { if (active) setSubjects(list); })
      .catch(() => { if (active) messageApi.error("Không tải được danh sách môn học"); });
    return () => { active = false; };
  }, [messageApi]);

  const submit = async () => {
    const v = await form.validateFields();
    try {
      const list = modal.editing
        ? await updateSubject(modal.editing.id, { subject: v.subject, efficient: v.efficient })
        : await addSubject({ id: v.id, subject: v.subject, efficient: v.efficient });
      setSubjects(list);
      setModal({ open: false });
      form.resetFields();
      messageApi.success("Đã lưu môn học");
    } catch (err) {
      messageApi.error(extractError(err, "Lưu môn học thất bại"));
    }
  };

  const columns: ColumnsType<Subject> = [
    { title: "STT", key: "stt", width: 60, render: (_v, _r, i) => i + 1 },
    { title: "Mã môn", dataIndex: "id", key: "id" },
    { title: "Môn", dataIndex: "subject", key: "subject" },
    { title: "Hệ số", dataIndex: "efficient", key: "efficient" },
    {
      title: "",
      key: "action",
      width: 90,
      render: (_v, r) => (
        <Space>
          <EditOutlined
            style={{ color: "#1677ff", cursor: "pointer" }}
            onClick={() => {
              form.setFieldsValue({ id: r.id, subject: r.subject, efficient: r.efficient });
              setModal({ open: true, editing: r });
            }}
          />
          <Popconfirm
            title="Xoá môn học?"
            onConfirm={async () => {
              try {
                setSubjects(await deleteSubject(r.id));
                messageApi.success("Đã xoá");
              } catch (err) {
                messageApi.error(extractError(err, "Xoá thất bại"));
              }
            }}
          >
            <DeleteOutlined style={{ color: "#ff4d4f", cursor: "pointer" }} />
          </Popconfirm>
        </Space>
      ),
    },
  ];

  return (
    <div>
      {contextHolder}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Chỉnh sửa môn học
      </h2>
      <Card style={{ maxWidth: 900, margin: "0 auto" }}>
        <Table rowKey="id" size="small" pagination={false} columns={columns} dataSource={subjects} />
        <div style={{ textAlign: "center", marginTop: 16 }}>
          <Button
            type="primary"
            icon={<PlusOutlined />}
            onClick={() => {
              form.resetFields();
              setModal({ open: true });
            }}
          >
            Thêm môn học
          </Button>
        </div>
      </Card>

      <Modal
        title={modal.editing ? "Chỉnh sửa môn học" : "Thêm môn học"}
        open={modal.open}
        onOk={submit}
        onCancel={() => setModal({ open: false })}
        okText="Lưu"
        cancelText="Hủy"
      >
        <Form form={form} layout="vertical">
          <Form.Item label="Mã môn" name="id" rules={[{ required: true, message: "Nhập mã môn" }]}>
            <Input placeholder="Nhập mã môn" disabled={!!modal.editing} />
          </Form.Item>
          <Form.Item label="Môn học" name="subject" rules={[{ required: true, message: "Nhập tên môn học" }]}>
            <Input placeholder="Nhập tên môn học" />
          </Form.Item>
          <Form.Item label="Hệ số" name="efficient" rules={[{ required: true, message: "Nhập hệ số" }]}>
            <InputNumber min={0} step={0.5} style={{ width: "100%" }} placeholder="Nhập hệ số" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
