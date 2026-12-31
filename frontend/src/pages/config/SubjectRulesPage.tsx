import {
  Button,
  Card,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Select,
  Space,
  Table,
  Typography,
  message,
} from "antd";
import type { ColumnsType } from "antd/es/table";
import { StopOutlined, EditOutlined, PlusOutlined } from "@ant-design/icons";
import { useEffect, useState } from "react";
import {
  addSubject,
  deleteSubject,
  getSubjects,
  getInactiveSubjects,
  restoreSubject,
  updateSubject,
} from "../../api/config";
import { problem as extractError } from "../../api/requests";
import { can } from "../../auth/access";
import { useSession } from "../../auth/context";
import type { Subject } from "../../types";

export default function SubjectRulesPage() {
  const { actor } = useSession();
  const writable = can(actor, "CONFIG_WRITE");
  const [subjects, setSubjects] = useState<Subject[]>([]);
  const [inactive, setInactive] = useState<Subject[]>([]);
  const [modal, setModal] = useState<{ open: boolean; editing?: Subject }>({ open: false });
  const [form] = Form.useForm();
  const [messageApi, contextHolder] = message.useMessage();

  useEffect(() => {
    let active = true;
    void Promise.all([getSubjects(), getInactiveSubjects()]).then(([list, stopped]) => {
      if (active) { setSubjects(list); setInactive(stopped); }
    })
      .catch(() => { if (active) messageApi.error("Không tải được danh sách môn học"); });
    return () => { active = false; };
  }, [messageApi]);

  const submit = async () => {
    if (!writable) return;
    const v = await form.validateFields().catch(() => undefined);
    if (!v) return;
    try {
      const list = modal.editing
        ? await updateSubject(modal.editing.id, { subject: v.subject, efficient: v.efficient, qualitative: v.qualitative })
        : await addSubject({ id: v.id, subject: v.subject, efficient: v.efficient, qualitative: v.qualitative });
      setSubjects(list);
      setModal({ open: false });
      form.resetFields();
      messageApi.success("Đã lưu môn học");
    } catch (err) {
      const reason = extractError(err, "Lưu môn học thất bại");
      const field = reason.startsWith("Mã môn") ? "id" : reason.startsWith("Tên môn") ? "subject"
        : reason.startsWith("Hệ số") ? "efficient" : undefined;
      if (field) form.setFields([{ name: field, errors: [reason] }]);
      else messageApi.error(reason);
    }
  };

  const columns: ColumnsType<Subject> = [
    { title: "STT", key: "stt", width: 60, render: (_v, _r, i) => i + 1 },
    { title: "Mã môn", dataIndex: "id", key: "id" },
    { title: "Môn", dataIndex: "subject", key: "subject" },
    { title: "Hệ số môn mặc định", dataIndex: "efficient", key: "efficient", align: "center" },
    { title: "Hình thức đánh giá", render: (_, row) => row.qualitative ? "Nhận xét" : "Điểm số" },
  ];
  const stoppedColumns = [...columns];
  if (writable) {
    stoppedColumns.push({
      title: "Thao tác", key: "restore",
      render: (_, row) => <Button type="link" size="small" aria-label={"Khôi phục môn " + row.subject} onClick={async () => {
        try {
          setSubjects(await restoreSubject(row.id));
          setInactive(list => list.filter(item => item.id !== row.id));
          messageApi.success("Đã khôi phục môn học");
        } catch (error) {
          messageApi.error(extractError(error, "Không khôi phục được môn học"));
        }
      }}>Khôi phục</Button>,
    });
    columns.push({
      title: "Thao tác",
      key: "action",
      width: 90,
      render: (_v, r) => (
        <Space>
          <Button
            type="text"
            size="small"
            icon={<EditOutlined />}
            aria-label={`Sửa môn ${r.subject}`}
            onClick={() => {
              form.setFieldsValue({ id: r.id, subject: r.subject, efficient: r.efficient, qualitative: r.qualitative });
              setModal({ open: true, editing: r });
            }}
          />
          <Popconfirm
            title={"Ngừng sử dụng môn " + r.subject + "?"}
            description="Các học kỳ đã tạo và điểm đã nhập được giữ nguyên."
            okText="Ngừng sử dụng" cancelText="Hủy"
            onConfirm={async () => {
              if (!writable) return;
              try {
                setSubjects(await deleteSubject(r.id));
                setInactive(list => [...list, r]);
                messageApi.success("Đã ngừng sử dụng môn học");
              } catch (err) {
                messageApi.error(extractError(err, "Không ngừng được môn học"));
              }
            }}
          >
            <Button type="text" danger size="small" icon={<StopOutlined />} title="Ngừng sử dụng" aria-label={`Ngừng sử dụng môn ${r.subject}`} />
          </Popconfirm>
        </Space>
      ),
    });
  }

  return (
    <div>
      {contextHolder}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Quy định về môn học
      </h2>
      <Card style={{ maxWidth: 900, margin: "0 auto" }}>
        <Typography.Paragraph type="secondary">
          Hệ số môn dùng khi tính điểm trung bình học kỳ. Các môn cùng hệ số 1 có trọng số bằng nhau.
          Có thể áp dụng hệ số riêng trong từng học kỳ. Hình thức đánh giá được lưu khi đưa môn vào học kỳ.
        </Typography.Paragraph>
        <Table rowKey="id" size="small" pagination={false} scroll={{ x: "max-content" }} columns={columns} dataSource={subjects} />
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
              Thêm môn học
            </Button>
          </div>
        )}
        {inactive.length > 0 && <>
          <h3>Đã ngừng sử dụng</h3>
          <Table rowKey="id" size="small" pagination={false} scroll={{ x: "max-content" }} columns={stoppedColumns} dataSource={inactive} />
        </>}
      </Card>

      <Modal
        className="sms-form-dialog"
        title={modal.editing ? "Chỉnh sửa môn học" : "Thêm môn học"}
        forceRender
        open={writable && modal.open}
        onOk={submit}
        onCancel={() => setModal({ open: false })}
        okText="Lưu"
        cancelText="Hủy"
      >
        <Form form={form} layout="vertical" size="large" initialValues={{ qualitative: false }}>
          <Form.Item label="Mã môn" name="id" rules={[{ required: true, message: "Nhập mã môn" }]}>
            <Input placeholder="Nhập mã môn" disabled={!!modal.editing} />
          </Form.Item>
          <Form.Item label="Môn học" name="subject" rules={[{ required: true, message: "Nhập tên môn học" }]}>
            <Input placeholder="Nhập tên môn học" />
          </Form.Item>
          <Form.Item label="Hình thức đánh giá" name="qualitative" rules={[{ required: true }]}>
            <Select options={[{ value: false, label: "Điểm số" }, { value: true, label: "Nhận xét" }]} />
          </Form.Item>
          <Form.Item label="Hệ số môn mặc định" name="efficient" rules={[
            { required: true, message: "Nhập hệ số" },
            { type: "number", min: 0.001, message: "Hệ số phải từ 0,001 trở lên" },
          ]}>
            <InputNumber min={0.001} step={0.001} style={{ width: "100%" }} placeholder="Nhập hệ số" />
          </Form.Item>
        </Form>
      </Modal>
    </div>
  );
}
