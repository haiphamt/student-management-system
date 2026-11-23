import { Card } from "antd";
import type { ReactNode } from "react";

export default function PageCard({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section>
      <h2 style={{ textAlign: "center" }}>{title}</h2>
      <Card style={{ maxWidth: 1160, margin: "0 auto" }}>{children}</Card>
    </section>
  );
}
