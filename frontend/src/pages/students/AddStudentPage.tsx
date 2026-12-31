import { Button, Card, Col, DatePicker, Form, Input, Modal, Row, Select, message } from "antd";
import { useState } from "react";
import { Link } from "react-router-dom";
import { canOpen } from "../../auth/access";
import { useSession } from "../../auth/context";
import dayjs from "dayjs";
import { addStudent } from "../../api/students";
import { problem } from "../../api/requests";
import { displayStudentCode, type Gender } from "../../types";

interface FormValues {
  name: string;
  dob: dayjs.Dayjs;
  gender: Gender;
  email: string;
  address: string;
  admittedOn: dayjs.Dayjs;
}

export default function AddStudentPage() {
  const { actor } = useSession();
  const [lookup, setLookup] = useState<string>();
  const [form] = Form.useForm<FormValues>();
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  const [modal, dialog] = Modal.useModal();
  const onFinish = async (values: FormValues, confirmDuplicate = false) => {
    setLookup(undefined);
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
      }, confirmDuplicate);
      messageApi.success(`Đã tiếp nhận học sinh mã ${displayStudentCode(added)}`);
      form.resetFields();
    } catch (err) {
      const reason = problem(err, "Thêm học sinh thất bại");
      if (!confirmDuplicate && reason.startsWith("Trùng họ tên và ngày sinh")) {
        modal.confirm({
          title: "Kiểm tra hồ sơ trùng",
          content: reason + " Bạn đã kiểm tra và xác nhận đây là hai học sinh khác nhau?",
          cancelText: "Kiểm tra lại",
          okText: "Vẫn lưu",
          onOk: () => onFinish(values, true),
        });
        return;
      }
      const field = reason.startsWith("Email") ? "email" : reason.startsWith("Ngày sinh") ? "dob"
        : reason.includes("tiếp nhận") ? "admittedOn" : undefined;
      if (field) form.setFields([{ name: field, errors: [reason] }]);
      else messageApi.error(reason);
      if (reason.startsWith("Email đã được sử dụng") && canOpen(actor, "/students")) setLookup(values.email.trim());
    } finally {
      setLoading(false);
    }
  };

  return (
    <div>
      {contextHolder}
      {dialog}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Tiếp nhận học sinh
      </h2>
      <Card className="sms-student-form-card">
        <div className="sms-student-form-import">
          <Link to="/students/import">Nhập hồ sơ học sinh từ Excel</Link>
        </div>
        {lookup && <p><Link to="/students" state={{ email: lookup }}>Tra cứu hồ sơ đã dùng email {lookup}</Link></p>}
        <Form onValuesChange={changed => { if ("email" in changed) setLookup(undefined); }} form={form} layout="vertical" size="large" className="sms-student-form" onFinish={(values) => onFinish(values)} initialValues={{ admittedOn: dayjs() }} requiredMark>
          <Form.Item
            label="Họ và tên"
            name="name"
            rules={[{ required: true, message: "Vui lòng nhập họ và tên" }]}
          >
            <Input placeholder="Nhập họ và tên" />
          </Form.Item>

          <Row gutter={16}>
            <Col xs={24} sm={12}>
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
            <Col xs={24} sm={12}>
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

          <Form.Item className="sms-student-form-short" label="Ngày tiếp nhận" name="admittedOn" rules={[{ required: true, message: "Chọn ngày tiếp nhận" }]} extra="Ngày tiếp nhận phải thuộc một học kỳ đang mở.">
            <DatePicker format="DD/MM/YYYY" placeholder="dd/mm/yyyy" disabledDate={(date) => date.isAfter(dayjs(), "day")} />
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

          <Form.Item className="sms-student-form-actions">
            <div>
              <Button onClick={() => form.resetFields()}>Hủy bỏ</Button>
              <Button type="primary" htmlType="submit" loading={loading}>Lưu</Button>
            </div>
          </Form.Item>
        </Form>
      </Card>
    </div>
  );
}
