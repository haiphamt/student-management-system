import { CheckCircleOutlined, ClockCircleOutlined, ExclamationCircleOutlined, LockOutlined } from "@ant-design/icons";
import type { ReactNode } from "react";
import "./StatusNotice.css";

const icons = {
  info: ClockCircleOutlined,
  locked: LockOutlined,
  expired: LockOutlined,
  error: ExclamationCircleOutlined,
  success: CheckCircleOutlined,
};

type StatusNoticeProps = {
  kind: keyof typeof icons;
  title: string;
  children?: ReactNode;
  detail?: ReactNode;
  stats?: { label: string; value: number }[];
  banner?: boolean;
};

export default function StatusNotice({ kind, title, children, detail, stats, banner = false }: StatusNoticeProps) {
  const Icon = icons[kind];
  return (
    <div className={`sms-notice sms-notice--${kind}`} data-banner={banner || undefined} role={kind === "error" || kind === "expired" ? "alert" : "status"}>
      {!banner && <span className="sms-notice-icon" aria-hidden="true"><Icon /></span>}
      <div className="sms-notice-content">
        <div className="sms-notice-copy">
          <p className="sms-notice-title">{title}</p>
          {children && <p className="sms-notice-description">{children}</p>}
        </div>
        {detail && <div className="sms-notice-detail">{detail}</div>}
      </div>
      {stats && <dl className="sms-notice-stats">
        {stats.map(({ label, value }) => <div key={label}>
          <dt>{label}</dt><dd>{value.toLocaleString("vi-VN")}</dd>
        </div>)}
      </dl>}
    </div>
  );
}
