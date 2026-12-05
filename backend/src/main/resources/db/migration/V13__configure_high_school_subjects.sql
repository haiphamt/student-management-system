ALTER TABLE semester_subject ADD COLUMN is_active BOOLEAN NOT NULL DEFAULT TRUE;

UPDATE subject SET is_active=FALSE WHERE id='DD' AND name='Đạo Đức';
UPDATE subject SET is_active=FALSE WHERE id='TD' AND name='Thể Dục';
INSERT INTO subject(id,name,weight,is_active)
SELECT 'GDKTPL','Giáo dục kinh tế và pháp luật',1,TRUE
WHERE NOT EXISTS (SELECT 1 FROM subject WHERE id='GDKTPL');
INSERT INTO subject(id,name,weight,is_active)
SELECT 'GDTC','Giáo dục thể chất',1,TRUE
WHERE NOT EXISTS (SELECT 1 FROM subject WHERE id='GDTC');

UPDATE semester_subject ss JOIN semester s ON ss.semester_id=s.id JOIN school_year y ON s.school_year_id=y.id
SET ss.is_active=FALSE
WHERE y.is_current=TRUE AND s.status<>'CLOSED' AND ss.subject_id='DD' AND ss.subject_name='Đạo Đức';

UPDATE semester_subject ss JOIN semester s ON ss.semester_id=s.id JOIN school_year y ON s.school_year_id=y.id
SET ss.is_active=FALSE
WHERE y.is_current=TRUE AND s.status<>'CLOSED' AND ss.subject_id='TD' AND ss.subject_name='Thể Dục';

INSERT INTO semester_subject(semester_id,subject_id,subject_name,weight)
SELECT s.id, subject.id, subject.name, subject.weight
FROM semester s JOIN school_year y ON s.school_year_id=y.id
JOIN subject ON subject.id IN ('GDKTPL','GDTC')
WHERE y.is_current=TRUE AND s.status<>'CLOSED'
  AND EXISTS (SELECT 1 FROM semester_subject ss WHERE ss.semester_id=s.id
    AND ss.subject_id=IF(subject.id='GDKTPL','DD','TD') AND ss.is_active=FALSE)
  AND NOT EXISTS (SELECT 1 FROM semester_subject ss WHERE ss.semester_id=s.id AND ss.subject_id=subject.id);
