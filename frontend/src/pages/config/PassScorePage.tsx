import { Button, Card, Input, InputNumber, message } from "antd";
import { useEffect, useState } from "react";
import { getMinScorePass, updateMinScorePass } from "../../api/config";
import { problem as extractError } from "../../api/requests";

export default function PassScorePage() {
  const [current, setCurrent] = useState<number | null>(null);
  const [value, setValue] = useState<number | null>(null);
  const [loading, setLoading] = useState(false);
  const [messageApi, contextHolder] = message.useMessage();

  useEffect(() => {
    getMinScorePass().then(setCurrent).catch(() => undefined);
  }, []);

  const save = async () => {
    if (value == null) return;
    setLoading(true);
    try {
      const updated = await updateMinScorePass(value);
      setCurrent(updated);
      setValue(null);
      messageApi.success("Đã lưu điểm đạt");
    } catch (err) {
      messageApi.error(extractError(err, "Lưu thất bại"));
    } finally {
      setLoading(false);
    }
  };

  return (
    <div>
      {contextHolder}
      <h2 style={{ textAlign: "center", fontWeight: 700, marginBottom: 24 }}>
        Thay đổi quy định về điểm đạt
      </h2>
      <div style={{ maxWidth: 480, margin: "0 auto" }}>
        <Card style={{ marginBottom: 16 }}>
          <div style={{ marginBottom: 6 }}>Điểm đạt hiện tại:</div>
          <Input disabled value={current != null ? String(current) : ""} />
        </Card>
        <Card>
          <div style={{ marginBottom: 6 }}>Chỉnh sửa điểm đạt</div>
          <InputNumber
            style={{ width: "100%", marginBottom: 16 }}
            min={0}
            max={10}
            step={0.5}
            value={value ?? undefined}
            onChange={(v) => setValue(v as number)}
          />
          <Button type="primary" block loading={loading} onClick={save}>
            Lưu
          </Button>
        </Card>
      </div>
    </div>
  );
}
