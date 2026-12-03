import { Col, Row, Select } from "antd";
import type { ReactNode } from "react";
import type { useSchoolClasses } from "./useSchoolClasses";

interface Properties {
  prefix: string;
  catalog: ReturnType<typeof useSchoolClasses>;
  onYear: (year: number) => void;
  onSemester: (semester: number) => void;
  children?: ReactNode;
}

export default function SchoolClassFilters({ prefix, catalog, onYear, onSemester, children }: Properties) {
  return (
    <Row gutter={[12, 12]} style={{ marginBottom: 16 }}>
      <Col xs={24} sm={12} lg={8}>
        <label htmlFor={`${prefix}-year`}>Năm học</label>
        <Select<number>
          id={`${prefix}-year`}
          style={{ width: "100%" }}
          placeholder="Chọn năm học"
          loading={catalog.years.loading}
          options={catalog.years.value?.map((year) => ({ value: year.id, label: year.year }))}
          value={catalog.year?.id}
          onChange={onYear}
        />
      </Col>
      <Col xs={24} sm={12} lg={8}>
        <label htmlFor={`${prefix}-semester`}>Học kỳ</label>
        <Select<number>
          id={`${prefix}-semester`}
          style={{ width: "100%" }}
          placeholder="Chọn học kỳ"
          disabled={!catalog.year}
          loading={catalog.semesters.loading}
          options={catalog.semesters.value?.map((semester) => ({ value: semester.id, label: `Học kỳ ${semester.term}` }))}
          value={catalog.semester?.id}
          onChange={onSemester}
        />
      </Col>
      {children}
    </Row>
  );
}
