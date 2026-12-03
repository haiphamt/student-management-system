import { Card } from "antd";
import type { ReactNode } from "react";

export default function PageCard({ title, children, stickyTitle = false }: {
  title: string;
  children: ReactNode;
  stickyTitle?: boolean;
}) {
  return (
    <section>
      <h2 className={stickyTitle ? "sms-sticky-page-title" : undefined} style={{ textAlign: "center" }}>{title}</h2>
      <Card style={{ maxWidth: 1160, margin: "0 auto" }}>{children}</Card>
    </section>
  );
}
