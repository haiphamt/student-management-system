import { Alert, Button, Form, Input, message } from "antd";
import { LockOutlined, UserOutlined } from "@ant-design/icons";
import axios from "axios";
import { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { changeInitialPassword, login, warmUpLogin, type LoginRequest, type TokenResponse } from "../api/auth";
import { problem } from "../api/requests";
import { useSession } from "../auth/context";

interface InitialPasswordFields {
  password: string;
  newPassword: string;
  confirmation: string;
}

function loginError(error: unknown) {
  if (axios.isAxiosError(error)) {
    if (error.code === "ECONNABORTED" || error.code === "ETIMEDOUT") {
      return "Máy chủ chưa phản hồi sau 15 giây. Bạn có thể đăng nhập lại.";
    }
    if (!error.response) return "Không kết nối được với máy chủ. Kiểm tra mạng rồi thử lại.";
    if (error.response.status === 401) return "Tên đăng nhập hoặc mật khẩu không đúng.";
    if (error.response.status >= 500) return "Máy chủ đang gặp sự cố. Vui lòng thử lại sau.";
  }
  return problem(error, "Chưa đăng nhập được. Vui lòng thử lại.");
}

export default function LoginPage({ prepareApp }: { prepareApp: () => Promise<unknown> }) {
  const navigate = useNavigate();
  const { start, end } = useSession();
  const [loading, setLoading] = useState(false);
  const [slow, setSlow] = useState(false);
  const [error, setError] = useState<string>();
  const [pendingUsername, setPendingUsername] = useState<string>();
  const [messageApi, contextHolder] = message.useMessage();

  useEffect(() => {
    const timer = window.setTimeout(warmUpLogin, 0);
    return () => window.clearTimeout(timer);
  }, []);

  const preload = () => { void prepareApp().catch(() => {}); };

  const openSession = ({ token, user }: TokenResponse, success: string) => {
    start(token, user);
    messageApi.success(success);
    navigate("/", { replace: true });
  };

  const onFinish = async (values: LoginRequest) => {
    if (loading) return;
    setError(undefined);
    setLoading(true);
    const timer = window.setTimeout(() => setSlow(true), 3000);
    preload();
    try {
      const session = await login(values);
      if (session.mustChangePassword) {
        end();
        setPendingUsername(values.username.trim());
      } else {
        openSession(session, "Đăng nhập thành công");
      }
    } catch (err: unknown) {
      setError(loginError(err));
    } finally {
      window.clearTimeout(timer);
      setSlow(false);
      setLoading(false);
    }
  };

  const onPasswordChange = async ({ password, newPassword }: InitialPasswordFields) => {
    if (!pendingUsername) return;
    setLoading(true);
    try {
      const session = await changeInitialPassword({ username: pendingUsername, password, newPassword });
      openSession(session, "Đã đổi mật khẩu");
    } catch (err: unknown) {
      messageApi.error(axios.isAxiosError(err) && !err.response
        ? "Chưa xác nhận được kết quả. Hãy quay lại đăng nhập bằng mật khẩu mới."
        : problem(err, "Không đổi được mật khẩu"));
    } finally {
      setLoading(false);
    }
  };

  return (
    <main style={styles.page}>
      {contextHolder}
      <div style={styles.card}>
        <h1 style={styles.title}>{pendingUsername ? "Đổi mật khẩu" : "Quản lý học sinh"}</h1>
        {pendingUsername ? (
          <Form<InitialPasswordFields>
            key="initial-password"
            name="initial-password"
            layout="vertical"
            onFinish={onPasswordChange}
            disabled={loading}
          >
            <Alert type="info" showIcon title="Đổi mật khẩu lần đầu để vào hệ thống." style={{ marginBottom: 16 }} />
            <Form.Item
              name="password"
              label="Mật khẩu ban đầu"
              rules={[{ required: true, message: "Nhập mật khẩu ban đầu" }]}
            >
              <Input.Password autoComplete="current-password" />
            </Form.Item>
            <Form.Item
              name="newPassword"
              label="Mật khẩu mới"
              rules={[
                { required: true, message: "Nhập mật khẩu mới" },
                {
                  validator: (_, value) => {
                    if (!value || (value.trim() && value.length >= 8 && new TextEncoder().encode(value).length <= 72)) {
                      return Promise.resolve();
                    }
                    return Promise.reject(new Error("Mật khẩu mới phải có ít nhất 8 ký tự và tối đa 72 byte."));
                  },
                },
              ]}
            >
              <Input.Password autoComplete="new-password" />
            </Form.Item>
            <Form.Item
              name="confirmation"
              label="Nhập lại mật khẩu mới"
              dependencies={["newPassword"]}
              rules={[
                { required: true, message: "Nhập lại mật khẩu mới" },
                ({ getFieldValue }) => ({
                  validator: (_, value) => !value || value === getFieldValue("newPassword")
                    ? Promise.resolve()
                    : Promise.reject(new Error("Hai mật khẩu mới chưa khớp.")),
                }),
              ]}
            >
              <Input.Password autoComplete="new-password" />
            </Form.Item>
            <Button type="primary" htmlType="submit" block loading={loading}>Đổi mật khẩu</Button>
            <Button type="link" block onClick={() => setPendingUsername(undefined)}>Quay lại đăng nhập</Button>
          </Form>
        ) : <Form
          key="login"
          name="login"
          layout="vertical"
          requiredMark={false}
          onFinish={onFinish}
          onFocus={preload}
          disabled={loading}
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
          {slow && <div role="status">Đang chờ máy chủ phản hồi…</div>}
          {error && <Alert role="alert" type="error" showIcon title={error} />}
        </Form>}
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
