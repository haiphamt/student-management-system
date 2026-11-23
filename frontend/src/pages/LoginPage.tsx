import { Button, Form, Input, message } from "antd";
import { LockOutlined, UserOutlined } from "@ant-design/icons";
import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { login, type LoginRequest } from "../api/auth";
import { useSession } from "../auth/context";

export default function LoginPage() {
  const navigate = useNavigate();
  const { start } = useSession();
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  const onFinish = async (values: LoginRequest) => {
    setLoading(true);
    try {
      const { token, user } = await login(values);
      start(token, user);
      messageApi.success("Đăng nhập thành công");
      navigate("/", { replace: true });
    } catch (err: unknown) {
      const fallback = "Tên đăng nhập hoặc mật khẩu không đúng";
      let text = fallback;
      if (
        typeof err === "object" &&
        err !== null &&
        "response" in err &&
        typeof (err as { response?: unknown }).response === "object"
      ) {
        const data = (err as { response?: { data?: { message?: string } } })
          .response?.data;
        if (data?.message) text = data.message;
      }
      messageApi.error(text);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div style={styles.page}>
      {contextHolder}
      <div style={styles.card}>
        <h1 style={styles.title}>Quản lý học sinh</h1>
        <Form
          name="login"
          size="large"
          layout="vertical"
          requiredMark={false}
          onFinish={onFinish}
          autoComplete="off"
        >
          <Form.Item
            name="username"
            rules={[{ required: true, message: "Vui lòng nhập tên đăng nhập" }]}
          >
            <Input
              aria-label="Tên đăng nhập"
              autoComplete="username"
              prefix={<UserOutlined style={{ color: "rgba(0,0,0,0.45)" }} />}
              placeholder="Tên đăng nhập"
            />
          </Form.Item>

          <Form.Item
            name="password"
            rules={[{ required: true, message: "Vui lòng nhập mật khẩu" }]}
          >
            <Input.Password
              aria-label="Mật khẩu"
              autoComplete="current-password"
              prefix={<LockOutlined style={{ color: "rgba(0,0,0,0.45)" }} />}
              placeholder="Mật khẩu"
            />
          </Form.Item>

          <Form.Item style={{ marginBottom: 0 }}>
            <Button type="primary" htmlType="submit" block loading={loading}>
              Đăng nhập
            </Button>
          </Form.Item>
        </Form>
      </div>
    </div>
  );
}

const styles: Record<string, React.CSSProperties> = {
  page: {
    minHeight: "100vh",
    width: "100%",
    display: "flex",
    alignItems: "center",
    justifyContent: "center",
    background: "#f0f2f5",
  },
  card: {
    width: 380,
    maxWidth: "calc(100% - 32px)",
    background: "#ffffff",
    borderRadius: 12,
    padding: "36px 32px",
    boxShadow:
      "0 6px 16px 0 rgba(0,0,0,0.08), 0 3px 6px -4px rgba(0,0,0,0.12)",
  },
  title: {
    textAlign: "center",
    fontSize: 28,
    fontWeight: 700,
    color: "#1f1f1f",
    margin: "0 0 28px",
  },
};
