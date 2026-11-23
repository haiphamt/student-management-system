import { Alert, Button, Card, Col, DatePicker, Form, Input, Popconfirm, Row, Select, Space, message } from "antd";
import { useCallback, useState } from "react";
import dayjs from "dayjs";
import { deleteStudent, getStudentById, getStudents, updateStudent } from "../../api/students";
import { problem as extractError } from "../../api/requests";
import { useRemote } from "../../components/useRemote";
import type { Gender, Status } from "../../types";

interface FormValues {
  name: string;
  dob: dayjs.Dayjs;
  admittedOn: dayjs.Dayjs;
  gender: Gender;
  email: string;
  address: string;
  status: Status;
}

export default function EditStudentPage() {
  const [form] = Form.useForm<FormValues>();
  const [keyword, setKeyword] = useState("");
  const [revision, setRevision] = useState(0);
  const [selectedId, setSelectedId] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  const load = useCallback(() => getStudents({ size: 30, keyword }), [keyword]);
  const students = useRemote(load, "Không tải được danh sách học sinh", revision);

  const onSelectStudent = async (id: number) => {
    setSelectedId(id);
    try {
      const s = await getStudentById(id);
      form.setFieldsValue({
        name: s.name,
        dob: s.dob ? dayjs(s.dob) : undefined,
        admittedOn: dayjs(s.admittedOn),
        gender: s.gender,
        email: s.email,
        address: s.address,
        status: s.status,
      });
    } catch {
      setSelectedId(null);
      form.resetFields();
      messageApi.error("Không tải được thông tin học sinh");
    }
  };

  const onFinish = async (values: FormValues) => {
    if (!selectedId) return;
    setLoading(true);
    try {
      await updateStudent(selectedId, {
        name: values.name,
        gender: values.gender,
        dob: values.dob.format("YYYY-MM-DD"),
        admittedOn: values.admittedOn.format("YYYY-MM-DD"),
        email: values.email,
        address: values.address,
        status: values.status,
      });
      messageApi.success("Cập nhật học sinh thành công");
      setRevision((current) => current + 1);
    } catch (err) {
      messageApi.error(extractError(err, "Cập nhật thất bại"));
    } finally {
      setLoading(false);
    }
  };

  const removeStudent = async () => {
    if (!selectedId) return;
    setLoading(true);
    try {
      await deleteStudent(selectedId);
      form.resetFields();
      setSelectedId(null);
      setRevision((current) => current + 1);
      messageApi.success("Đã xóa hồ sơ học sinh");
    } catch (error) {
      messageApi.error(extractError(error, "Không xóa được hồ sơ"));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div>
      {contextHolder}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Sửa thông tin học sinh
      </h2>
      <Card style={{ maxWidth: 820, margin: "0 auto" }}>
        {students.error && <Alert showIcon type="error" title={students.error} />}
        <Form form={form} layout="vertical" size="small" onFinish={onFinish} requiredMark>
          <Form.Item label="MSHS">
            <Select
              showSearch
              placeholder="Hãy chọn hoặc nhập tên học sinh"
              filterOption={false}
              loading={students.loading}
              onSearch={setKeyword}
              value={selectedId ?? undefined}
              onChange={onSelectStudent}
              options={students.value?.content.map((s) => ({
                value: s.id,
                label: `${s.id} - ${s.name}`,
              }))}
            />
          </Form.Item>

          <Form.Item label="Họ và tên" name="name" rules={[{ required: true, message: "Vui lòng nhập họ và tên" }]}>
            <Input placeholder="Nhập họ và tên" disabled={!selectedId} />
          </Form.Item>

          <Row gutter={16}>
            <Col span={12}>
              <Form.Item label="Ngày sinh" name="dob" rules={[{ required: true, message: "Vui lòng chọn ngày sinh" }]}>
                <DatePicker style={{ width: "100%" }} format="DD/MM/YYYY" placeholder="dd/mm/yyyy" disabled={!selectedId} />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item label="Giới tính" name="gender" rules={[{ required: true, message: "Vui lòng chọn giới tính" }]}>
                <Select
                  placeholder="Chọn giới tính"
                  disabled={!selectedId}
                  options={[
                    { value: "M", label: "Nam" },
                    { value: "F", label: "Nữ" },
                  ]}
                />
              </Form.Item>
            </Col>
          </Row>

          <Form.Item label="Ngày tiếp nhận" name="admittedOn" rules={[{ required: true }]}>
            <DatePicker format="DD/MM/YYYY" disabled={!selectedId} disabledDate={(date) => date.isAfter(dayjs(), "day")} />
          </Form.Item>

          <Form.Item label="Email" name="email" rules={[{ required: true, message: "Vui lòng nhập email" }, { type: "email", message: "Email không hợp lệ" }]}>
            <Input placeholder="Nhập email" disabled={!selectedId} />
          </Form.Item>

          <Form.Item label="Địa chỉ" name="address" rules={[{ required: true, message: "Vui lòng nhập địa chỉ" }]}>
            <Input placeholder="Nhập địa chỉ" disabled={!selectedId} />
          </Form.Item>

          <Form.Item label="Trạng thái" name="status" rules={[{ required: true, message: "Vui lòng chọn trạng thái" }]}>
            <Select
              placeholder="Chọn trạng thái"
              disabled={!selectedId}
              options={[
                { value: "ACTIVE", label: "Đang hoạt động" },
                { value: "INACTIVE", label: "Đã nghỉ" },
              ]}
            />
          </Form.Item>

          <Form.Item style={{ marginBottom: 0, textAlign: "center" }}>
            <Space>
              <Button type="primary" htmlType="submit" loading={loading} disabled={!selectedId}>Lưu</Button>
              <Popconfirm title="Xóa hồ sơ đã chọn?" description="Chỉ có thể xóa khi học sinh chưa phân lớp và chưa có điểm." onConfirm={removeStudent} disabled={!selectedId || loading}>
                <Button danger disabled={!selectedId || loading}>Xóa hồ sơ</Button>
              </Popconfirm>
            </Space>
          </Form.Item>
        </Form>
      </Card>
    </div>
  );
}
