import { Alert, Button, Card, Col, DatePicker, Form, Input, Modal, Popconfirm, Row, Select, message } from "antd";
import { useCallback, useEffect, useState } from "react";
import dayjs from "dayjs";
import { useSearchParams } from "react-router-dom";
import { deleteStudent, getStudentById, getStudents, updateStudent } from "../../api/students";
import { problem as extractError } from "../../api/requests";
import { useRemote } from "../../components/useRemote";
import { displayStudentCode, type Gender, type Status } from "../../types";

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
  const [query, setQuery] = useSearchParams();
  const id = Number(query.get("studentId"));
  const selectedId = Number.isSafeInteger(id) && id > 0 ? id : undefined;
  const [keyword, setKeyword] = useState("");
  const [revision, setRevision] = useState(0);
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  const load = useCallback(() => getStudents({ size: 30, keyword }), [keyword]);
  const students = useRemote(load, "Không tải được danh sách học sinh", revision);
  const loadSelected = useCallback(() => getStudentById(selectedId!), [selectedId]);
  const selected = useRemote(selectedId == null ? null : loadSelected, "Không tải được hồ sơ học sinh", revision);
  const editable = selected.value && !loading;
  const studentOptions = students.value?.content ?? [];
  const choices = selected.value && !studentOptions.some((student) => student.id === selectedId)
    ? [selected.value, ...studentOptions] : studentOptions;

  useEffect(() => {
    form.resetFields();
    if (selected.value) {
      const student = selected.value;
      form.setFieldsValue({ ...student, dob: dayjs(student.dob), admittedOn: dayjs(student.admittedOn) });
    }
  }, [form, selected.value]);

  const [modal, dialog] = Modal.useModal();
  const onFinish = async (values: FormValues, confirmDuplicate = false) => {
    if (!selectedId || !editable) return;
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
      }, confirmDuplicate);
      messageApi.success("Cập nhật học sinh thành công");
      setRevision((current) => current + 1);
    } catch (err) {
      const reason = extractError(err, "Cập nhật thất bại");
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
    } finally {
      setLoading(false);
    }
  };

  const removeStudent = async () => {
    if (!selectedId || !editable) return;
    setLoading(true);
    try {
      await deleteStudent(selectedId);
      form.resetFields();
      setQuery({});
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
      {dialog}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Sửa thông tin học sinh
      </h2>
      <Card className="sms-student-form-card">
        {(students.error || selected.error) && <Alert showIcon type="error" title={students.error || selected.error} />}
        <Form form={form} layout="vertical" size="large" className="sms-student-form" onFinish={(values) => onFinish(values)} requiredMark>
          <Form.Item label="Mã học sinh" htmlFor="edit-student-picker">
            <Select
              id="edit-student-picker"
              showSearch
              placeholder="Tìm theo mã, tên hoặc email"
              filterOption={false}
              loading={students.loading || selected.loading}
              disabled={loading}
              onSearch={setKeyword}
              value={selectedId ?? undefined}
              onChange={(studentId) => setQuery({ studentId: String(studentId) })}
              options={choices.map((s) => ({
                value: s.id,
                label: `${displayStudentCode(s)} - ${s.name}`,
              }))}
            />
          </Form.Item>

          <Form.Item label="Họ và tên" name="name" rules={[{ required: true, message: "Vui lòng nhập họ và tên" }]}>
            <Input placeholder="Nhập họ và tên" disabled={!editable} />
          </Form.Item>

          <Row gutter={16}>
            <Col xs={24} sm={12}>
              <Form.Item label="Ngày sinh" name="dob" rules={[{ required: true, message: "Vui lòng chọn ngày sinh" }]}>
                <DatePicker style={{ width: "100%" }} format="DD/MM/YYYY" placeholder="dd/mm/yyyy" disabled={!editable} />
              </Form.Item>
            </Col>
            <Col xs={24} sm={12}>
              <Form.Item label="Giới tính" name="gender" rules={[{ required: true, message: "Vui lòng chọn giới tính" }]}>
                <Select
                  placeholder="Chọn giới tính"
                  disabled={!editable}
                  options={[
                    { value: "M", label: "Nam" },
                    { value: "F", label: "Nữ" },
                  ]}
                />
              </Form.Item>
            </Col>
          </Row>

          <Form.Item className="sms-student-form-short" label="Ngày tiếp nhận" name="admittedOn" rules={[{ required: true }]}>
            <DatePicker format="DD/MM/YYYY" placeholder="dd/mm/yyyy" disabled={!editable} disabledDate={(date) => date.isAfter(dayjs(), "day")} />
          </Form.Item>

          <Form.Item label="Email" name="email" rules={[{ required: true, message: "Vui lòng nhập email" }, { type: "email", message: "Email không hợp lệ" }]}>
            <Input placeholder="Nhập email" disabled={!editable} />
          </Form.Item>

          <Form.Item label="Địa chỉ" name="address" rules={[{ required: true, message: "Vui lòng nhập địa chỉ" }]}>
            <Input placeholder="Nhập địa chỉ" disabled={!editable} />
          </Form.Item>

          <Form.Item className="sms-student-form-short" label="Trạng thái" name="status" rules={[{ required: true, message: "Vui lòng chọn trạng thái" }]}>
            <Select
              placeholder="Chọn trạng thái"
              disabled={!editable}
              options={[
                { value: "ACTIVE", label: "Đang hoạt động" },
                { value: "INACTIVE", label: "Đã nghỉ" },
              ]}
            />
          </Form.Item>

          <Form.Item className="sms-student-form-actions">
            <div>
              <Popconfirm title="Xóa hồ sơ đã chọn?" description="Chỉ có thể xóa khi học sinh chưa phân lớp và chưa có điểm." onConfirm={removeStudent} disabled={!editable}>
                <Button danger disabled={!editable}>Xóa hồ sơ</Button>
              </Popconfirm>
              <Button type="primary" htmlType="submit" loading={loading} disabled={!editable}>Lưu</Button>
            </div>
          </Form.Item>
        </Form>
      </Card>
    </div>
  );
}
