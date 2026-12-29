import { Alert, Button, Checkbox, Form, Input, message, type InputRef } from "antd";
import { CloseOutlined, LockOutlined, UserOutlined } from "@ant-design/icons";
import { useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import { changeInitialPassword, login, type LoginRequest, type TokenResponse } from "../api/auth";
import { problem } from "../api/requests";
import { useSession } from "../auth/context";
import { offerPasswordSave, recentLogins, updateRecentLogins } from "../auth/recentLogins";

interface InitialPasswordFields {
  password: string;
  newPassword: string;
  confirmation: string;
}

export default function LoginPage() {
  const navigate = useNavigate();
  const { start, end } = useSession();
  const [form] = Form.useForm<LoginRequest>();
  const passwordRef = useRef<InputRef>(null);
  const [recent, setRecent] = useState(recentLogins);
  const [remember, setRemember] = useState(true);
  const [loading, setLoading] = useState(false);
  const [pendingUsername, setPendingUsername] = useState<string>();
  const [messageApi, contextHolder] = message.useMessage();

  const openSession = ({ token, user }: TokenResponse, password: string, success: string) => {
    start(token, user);
    updateRecentLogins(user.username, remember);
    if (remember) void offerPasswordSave(user.username, password);
    messageApi.success(success);
    navigate("/", { replace: true });
  };

  const onFinish = async (values: LoginRequest) => {
    setLoading(true);
    try {
      const session = await login(values);
      if (session.mustChangePassword) {
        end();
        setPendingUsername(values.username.trim());
      } else {
        openSession(session, values.password, "Đăng nhập thành công");
      }
    } catch (err: unknown) {
      messageApi.error(problem(err, "Tên đăng nhập hoặc mật khẩu không đúng"));
    } finally {
      setLoading(false);
    }
  };

  const onPasswordChange = async ({ password, newPassword }: InitialPasswordFields) => {
    if (!pendingUsername) return;
    setLoading(true);
    try {
      const session = await changeInitialPassword({ username: pendingUsername, password, newPassword });
      openSession(session, newPassword, "Đã đổi mật khẩu");
    } catch (err: unknown) {
      messageApi.error(problem(err, "Không đổi được mật khẩu"));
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
            <input type="hidden" name="username" autoComplete="username" value={pendingUsername} />
            <Alert type="info" showIcon title="Đổi mật khẩu lần đầu để vào hệ thống." style={{ marginBottom: 16 }} />
            <Form.Item
              name="password"
              label="Mật khẩu ban đầu"
              rules={[{ required: true, message: "Nhập mật khẩu ban đầu" }]}
            >
              <Input.Password name="password" autoComplete="current-password" />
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
              <Input.Password name="new-password" autoComplete="new-password" />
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
              <Input.Password name="confirmation" autoComplete="new-password" />
            </Form.Item>
            <Button type="primary" htmlType="submit" block loading={loading}>Đổi mật khẩu</Button>
            <Button type="link" block onClick={() => setPendingUsername(undefined)}>Quay lại đăng nhập</Button>
          </Form>
        ) : <Form
          key="login"
          form={form}
          name="login"
          layout="vertical"
          requiredMark={false}
          onFinish={onFinish}
          autoComplete="on"
        >
          <Form.Item
            name="username"
            rules={[{ required: true, message: "Vui lòng nhập tên đăng nhập" }]}
          >
            <Input
              name="username"
              aria-label="Tên đăng nhập"
              autoComplete="username"
              autoCapitalize="none"
              spellCheck={false}
              prefix={<UserOutlined />}
              placeholder="Tên đăng nhập"
            />
          </Form.Item>

          <Form.Item
            name="password"
            style={{ marginBottom: 12 }}
            rules={[{ required: true, message: "Vui lòng nhập mật khẩu" }]}
          >
            <Input.Password
              ref={passwordRef}
              name="password"
              aria-label="Mật khẩu"
              autoComplete="current-password"
              prefix={<LockOutlined />}
              placeholder="Mật khẩu"
            />
          </Form.Item>

          <Checkbox checked={remember} disabled={loading} onChange={(e) => setRemember(e.target.checked)}
            style={{ marginBottom: 16 }}>Nhớ tên đăng nhập trên máy này</Checkbox>
          <Button type="primary" htmlType="submit" block loading={loading}>
            Đăng nhập
          </Button>
        </Form>}
        {!pendingUsername && recent.length > 0 && (
          <section aria-label="Tài khoản gần đây" style={styles.recent}>
            <div style={{ fontSize: 13, color: "#525b66", marginBottom: 4 }}>Tài khoản gần đây</div>
            {recent.map((username) => (
              <div style={{ display: "flex", gap: 4 }} key={username}>
                <Button type="text" disabled={loading} style={styles.account} icon={<UserOutlined />} aria-label={username}
                  onClick={() => {
                    if (form.getFieldValue("username") !== username) form.setFieldsValue({ username, password: "" });
                    passwordRef.current?.focus();
                  }}>
                  <span style={{ overflow: "hidden", textOverflow: "ellipsis" }}>{username}</span>
                </Button>
                <Button type="text" disabled={loading} icon={<CloseOutlined />} aria-label={`Quên tên đăng nhập ${username}`}
                  title="Quên tên đăng nhập trên máy này" onClick={() => setRecent(updateRecentLogins(username, false))} />
              </div>
            ))}
          </section>
        )}
      </div>
    </main>
  );
}

const styles: Record<string, React.CSSProperties> = {
  recent: {
    marginTop: 20,
    paddingTop: 12,
    borderTop: "1px solid #e5e7eb",
  },
  account: {
    flex: 1,
    minWidth: 0,
    justifyContent: "flex-start",
    paddingInline: 4,
  },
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
    minWidth: 0,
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
