import { read } from "./requests";

export interface Classroom {
  id: number;
  yearId: number;
  year: string;
  term: number;
  name: string;
  teacherId: number | null;
  teacherName: string | null;
  startDate: string;
  endDate: string;
  homeroom: boolean;
}

export interface HomeroomCatalog {
  classes: Classroom[];
  teachers: { id: number; name: string }[];
  qualitativeClassIds: number[];
}

export const getHomeroomCatalog = () => read<HomeroomCatalog>("/v1/homeroom");

export type HomeroomCatalogState = {
  value: HomeroomCatalog | undefined;
  loading: boolean;
  error: string | undefined;
};
