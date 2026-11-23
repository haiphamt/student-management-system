import { Button, Card, Col, DatePicker, Form, Input, Row, Select, message } from "antd";
import { useState } from "react";
import dayjs from "dayjs";
import { addStudent } from "../../api/students";
import { problem } from "../../api/requests";
import type { Gender } from "../../types";

interface FormValues {
  name: string;
  dob: dayjs.Dayjs;
  gender: Gender;
  email: string;
  address: string;
  admittedOn: dayjs.Dayjs;
}

export default function AddStudentPage() {
  const [form] = Form.useForm<FormValues>();
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  const onFinish = async (values: FormValues) => {
    setLoading(true);
    try {
      const added = await addStudent({
        name: values.name,
        gender: values.gender,
        dob: values.dob.format("YYYY-MM-DD"),
        email: values.email,
        address: values.address,
        admittedOn: values.admittedOn.format("YYYY-MM-DD"),
        status: "ACTIVE",
      });
      messageApi.success(`Đã tiếp nhận học sinh mã ${added.id}`);
      form.resetFields();
    } catch (err) {
      messageApi.error(problem(err, "Thêm học sinh thất bại"));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div>
      {contextHolder}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Tiếp nhận học sinh
      </h2>
      <Card style={{ maxWidth: 820, margin: "0 auto" }}>
        <Form form={form} layout="vertical" size="small" onFinish={onFinish} initialValues={{ admittedOn: dayjs() }} requiredMark>
          <Form.Item
            label="Họ và tên"
            name="name"
            rules={[{ required: true, message: "Vui lòng nhập họ và tên" }]}
          >
            <Input placeholder="Nhập họ và tên" />
          </Form.Item>

          <Row gutter={16}>
            <Col span={12}>
              <Form.Item
                label="Ngày sinh"
                name="dob"
                rules={[{ required: true, message: "Vui lòng chọn ngày sinh" }]}
              >
                <DatePicker
                  style={{ width: "100%" }}
                  format="DD/MM/YYYY"
                  placeholder="dd/mm/yyyy"
                />
              </Form.Item>
            </Col>
            <Col span={12}>
              <Form.Item
                label="Giới tính"
                name="gender"
                rules={[{ required: true, message: "Vui lòng chọn giới tính" }]}
              >
                <Select
                  placeholder="Chọn giới tính"
                  options={[
                    { value: "M", label: "Nam" },
                    { value: "F", label: "Nữ" },
                  ]}
                />
              </Form.Item>
            </Col>
          </Row>

          <Form.Item label="Ngày tiếp nhận" name="admittedOn" rules={[{ required: true, message: "Chọn ngày tiếp nhận" }]} extra="Học kỳ tiếp nhận được xác định theo ngày này.">
            <DatePicker format="DD/MM/YYYY" disabledDate={(date) => date.isAfter(dayjs(), "day")} />
          </Form.Item>

          <Form.Item
            label="Email"
            name="email"
            rules={[
              { required: true, message: "Vui lòng nhập email" },
              { type: "email", message: "Email không hợp lệ" },
            ]}
          >
            <Input placeholder="Nhập email" />
          </Form.Item>

          <Form.Item
            label="Địa chỉ"
            name="address"
            rules={[{ required: true, message: "Vui lòng nhập địa chỉ" }]}
          >
            <Input placeholder="Nhập địa chỉ" />
          </Form.Item>

          <Form.Item style={{ marginBottom: 0, textAlign: "center" }}>
            <Button type="primary" htmlType="submit" loading={loading}>
              Lưu
            </Button>
            <Button style={{ marginLeft: 12 }} onClick={() => form.resetFields()}>
              Huỷ bỏ
            </Button>
          </Form.Item>
        </Form>
      </Card>
    </div>
  );
}
