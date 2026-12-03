-- Keep legacy grade columns linked to their original types and saved coefficients.
UPDATE score_type
SET is_active = FALSE
WHERE (id = 1 AND name = '15 phút' AND weight = 1)
   OR (id = 2 AND name = 'Một tiết' AND weight = 2);

INSERT INTO score_type (name, weight)
SELECT seed.name, seed.weight
FROM (
    SELECT 'Thường xuyên' AS name, 1 AS weight
    UNION ALL SELECT 'Giữa kỳ', 2
    UNION ALL SELECT 'Cuối kỳ', 3
) AS seed
LEFT JOIN score_type AS existing ON existing.name = seed.name
WHERE existing.id IS NULL;

INSERT INTO app_role (code, name)
SELECT 'SCHOOL_LEADERSHIP', 'Ban giám hiệu'
WHERE NOT EXISTS (SELECT 1 FROM app_role WHERE code = 'SCHOOL_LEADERSHIP');

INSERT INTO role_permission (role_id, permission_id)
SELECT r.id, p.id
FROM app_role r
JOIN permission p ON p.code = 'REPORT_VIEW'
WHERE r.code = 'SCHOOL_LEADERSHIP' AND ROW_COUNT() = 1;
