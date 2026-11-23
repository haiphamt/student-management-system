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
    <main style={styles.page}>
      {contextHolder}
      <div style={styles.card}>
        <h1 style={styles.title}>Quản lý học sinh</h1>
        <Form
          name="login"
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
              inputMode="email"
              prefix={<UserOutlined />}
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
              prefix={<LockOutlined />}
              placeholder="Mật khẩu"
            />
          </Form.Item>

          <Form.Item>
            <Button type="primary" htmlType="submit" block loading={loading}>
              Đăng nhập
            </Button>
          </Form.Item>
        </Form>
      </div>
    </main>
  );
}

const styles: Record<string, React.CSSProperties> = {
  page: {
    minHeight: "100dvh",
    padding: "24px 16px",
    display: "flex",
    alignItems: "center",
    justifyContent: "center",
    background: "#f7f7f7",
  },
  card: {
    width: "100%",
    maxWidth: 400,
    background: "#ffffff",
    borderRadius: 8,
    padding: 24,
    boxShadow: "0 2px 8px rgba(0,0,0,0.10)",
  },
  title: {
    textAlign: "center",
    fontSize: 30,
    lineHeight: "38px",
    fontWeight: 600,
    color: "#1f1f1f",
    margin: "0 0 15px",
  },
};
