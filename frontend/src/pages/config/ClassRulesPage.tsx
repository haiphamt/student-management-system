import RuleScope from "./RuleScope";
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
  addGrade,
  deleteGrade,
  getGrades,
  getMaxTotal,
  updateGrade,
  updateMaxTotal,
} from "../../api/config";
import { problem as extractError } from "../../api/requests";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import type { Grade } from "../../types";

export default function ClassRulesPage() {
  const { actor } = useSession();
  const writable = can(actor, "CONFIG_WRITE");
  const [maxTotal, setMaxTotal] = useState<number | null>(null);
  const [newMax, setNewMax] = useState<number | null>(null);
  const [sizeError, setSizeError] = useState<string>();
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
    if (!writable || newMax == null) return;
    try {
      setMaxTotal(await updateMaxTotal(newMax));
      setNewMax(null);
      messageApi.success("Đã lưu sĩ số tối đa");
    } catch (err) {
      setSizeError(extractError(err, "Không lưu được sĩ số."));
    }
  };

  const submitGrade = async () => {
    if (!writable) return;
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
    if (!writable) return;
    try {
      setGrades(await deleteGrade(id));
      messageApi.success("Đã xoá khối");
    } catch (err) {
      messageApi.error(extractError(err, "Xoá khối thất bại"));
    }
  };

  const columns: ColumnsType<Grade> = [
    { title: "Tên khối", dataIndex: "grade", key: "grade" },
  ];
  if (writable) {
    columns.push({
      title: "Thao tác",
      key: "action",
      width: 100,
      render: (_v, record) => (
        <span style={{ display: "inline-flex", gap: 16 }}>
          <Popconfirm title="Xoá khối này?" onConfirm={() => remove(record.id)}>
            <Button type="text" danger size="small" icon={<DeleteOutlined />} aria-label={`Xoá khối ${record.grade}`} />
          </Popconfirm>
          <Button
            type="text"
            size="small"
            icon={<EditOutlined />}
            aria-label={`Sửa khối ${record.grade}`}
            onClick={() => {
              form.setFieldsValue({ grade: record.grade });
              setModal({ open: true, editing: record });
            }}
          />
        </span>
      ),
    });
  }

  return (
    <div>
      {contextHolder}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Quy định về khối lớp
      </h2>
      <RuleScope kind="size" />
      <Card style={{ maxWidth: 520, margin: "0 auto" }}>
        <Space wrap size={12} style={{ display: "flex", justifyContent: "center", marginBottom: 16 }}>
          <Space>
            <label htmlFor="class-rules-current-max">Sĩ số tối đa mặc định</label>
            <Input id="class-rules-current-max" disabled value={maxTotal != null ? String(maxTotal) : ""} style={{ width: 70 }} />
          </Space>
          {writable && (
            <Space>
              <label htmlFor="class-rules-max">Sĩ số mới</label>
              <InputNumber id="class-rules-max" min={1} max={2000} precision={0} value={newMax} status={sizeError ? "error" : undefined}
                onChange={next => { setNewMax(next); setSizeError(undefined); }} style={{ width: 100 }} />
              <Button type="primary" onClick={saveMax}>
                Lưu
              </Button>
            </Space>
          )}
        </Space>

        {sizeError && <div role="alert" style={{ color: "var(--ant-color-error, #cf1322)" }}>{sizeError}</div>}
        <Table
          rowKey="id"
          size="small"
          bordered
          pagination={false}
          scroll={{ x: "max-content" }}
          columns={columns}
          dataSource={grades}
        />
        {writable && (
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
        )}
      </Card>

      <Modal className="sms-form-dialog"
        title={modal.editing ? "Sửa Khối" : "Thêm Khối"}
        open={writable && modal.open}
        onOk={submitGrade}
        onCancel={() => setModal({ open: false })}
        okText="Lưu"
        cancelText="Hủy"
      >
        <Form form={form} layout="vertical" size="large">
          <Form.Item label="Tên Khối" name="grade" rules={[{ required: true, message: "Nhập tên khối" }]}>
            <InputNumber min={1} style={{ width: "100%" }} placeholder="Nhập tên khối" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
